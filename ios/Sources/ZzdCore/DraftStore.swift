import Foundation
import CryptoKit

public final class DraftStore: @unchecked Sendable {
    public let root: URL
    private let lock = NSRecursiveLock()
    public init(root: URL? = nil) {
        let support = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first ?? URL(fileURLWithPath: NSHomeDirectory()).appendingPathComponent("Library/Application Support")
        self.root = root ?? support.appendingPathComponent("ZizaiDui/Drafts")
    }
    private func key(_ s: String) -> String { SHA256.hash(data: Data(s.utf8)).map { String(format: "%02x", $0) }.joined() }
    public func folder(owner: String, date: String, type: String) -> URL {
        root.appendingPathComponent(key(owner)).appendingPathComponent(key(date + ":" + type))
    }
    public func loadOrCreate(owner: String, date: String, type: String) throws -> UploadDraft {
        lock.lock(); defer { lock.unlock() }
        let url = folder(owner: owner, date: date, type: type).appendingPathComponent("draft.json")
        if FileManager.default.fileExists(atPath: url.path) {
            let value = try JSONDecoder().decode(UploadDraft.self, from: Data(contentsOf: url))
            guard value.owner == owner, value.date == date, value.type == type else { throw ClientError.sessionChanged }
            return value
        }
        let value = UploadDraft(id: UUID().uuidString.lowercased(), owner: owner, date: date, type: type, title: "", files: [], submissionId: nil, archived: false)
        try save(value); return value
    }
    public func save(_ draft: UploadDraft) throws {
        lock.lock(); defer { lock.unlock() }
        if let current = try existing(draft) {
            guard current.id == draft.id, current.files == draft.files,
                  !current.archived || draft.archived,
                  current.submissionId == nil || current.submissionId == draft.submissionId else {
                throw ClientError.notReady("草稿已在另一页面更新，请重新打开后重试")
            }
        }
        try persist(draft)
    }
    private func existing(_ draft: UploadDraft) throws -> UploadDraft? {
        let path = folder(owner: draft.owner, date: draft.date, type: draft.type).appendingPathComponent("draft.json")
        guard FileManager.default.fileExists(atPath: path.path) else { return nil }
        return try JSONDecoder().decode(UploadDraft.self, from: Data(contentsOf: path))
    }
    private func persist(_ draft: UploadDraft) throws {
        let dir = folder(owner: draft.owner, date: draft.date, type: draft.type)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700])
        var values = URLResourceValues(); values.isExcludedFromBackup = true
        var target = dir; try target.setResourceValues(values)
        #if os(iOS)
        let options: Data.WritingOptions = [.atomic, .completeFileProtection]
        #else
        let options: Data.WritingOptions = [.atomic]
        #endif
        let targetFile = dir.appendingPathComponent("draft.json")
        try JSONEncoder().encode(draft).write(to: targetFile, options: options)
        try FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: targetFile.path)
    }
    public func fileURL(_ file: DraftFile, draft: UploadDraft) throws -> URL {
        guard !file.relativePath.contains("/"), !file.relativePath.contains("\\"), file.relativePath != ".", file.relativePath != ".." else { throw ClientError.invalidPath }
        return folder(owner: draft.owner, date: draft.date, type: draft.type).appendingPathComponent(file.relativePath)
    }
    public func add(source: URL, name: String, contentType: String, to draft: UploadDraft, identifier: UUID? = nil, homeworkPrepared: Bool? = nil, replacingID: String? = nil) throws -> UploadDraft {
        lock.lock(); defer { lock.unlock() }
        guard let current = try existing(draft), current.id == draft.id, current.files == draft.files,
              current.submissionId == draft.submissionId, current.archived == draft.archived else {
            throw ClientError.notReady("草稿已在另一页面更新，请重新打开后重试")
        }
        let id = (identifier ?? UUID()).uuidString.lowercased(), relative = id + ".bin"
        if identifier != nil && current.files.contains(where: { $0.id == id }) { return current }
        let replacement = replacingID.flatMap { id in current.files.firstIndex(where: { $0.id == id }) }
        if replacingID != nil && (replacement == nil || draft.submissionId != nil) {
            throw ClientError.notReady("草稿已提交或有变化，请重新打开")
        }
        guard !draft.archived, replacement != nil || draft.files.count < 20 else { throw ClientError.notReady("每项最多20份，已归档草稿不能追加") }
        let size = try source.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
        guard size > 0, size <= 536_870_912 else { throw ClientError.notReady("单份文件须为1字节至512 MiB") }
        let dir = folder(owner: draft.owner, date: draft.date, type: draft.type)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700])
        let target = dir.appendingPathComponent(relative)
        do {
            try FileManager.default.copyItem(at: source, to: target)
            #if os(iOS)
            try FileManager.default.setAttributes([.protectionKey: FileProtectionType.complete], ofItemAtPath: target.path)
            #endif
            let copiedSize = try target.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
            guard copiedSize > 0, copiedSize <= 536_870_912 else { throw ClientError.notReady("复制后的文件大小无效") }
            let f = DraftFile(id: id, name: String(name.split(whereSeparator: { $0 == "/" || $0 == "\\" }).last ?? "附件").prefix(180).description, contentType: contentType, byteSize: Int64(copiedSize), sha256: try Self.hash(target), relativePath: relative, homeworkPrepared: homeworkPrepared)
            var next = draft
            if let replacement { next.files[replacement] = f } else { next.files.append(f) }
            try persist(next)
            if let replacement, let previous = try? fileURL(current.files[replacement], draft: current) {
                try? FileManager.default.removeItem(at: previous)
            }
            return next
        } catch { try? FileManager.default.removeItem(at: target); throw error }
    }
    public static func hash(_ url: URL) throws -> String {
        let handle = try FileHandle(forReadingFrom: url); defer { try? handle.close() }
        var hash = SHA256()
        while true { try Task.checkCancellation(); guard let data = try handle.read(upToCount: 65_536), !data.isEmpty else { break }; hash.update(data: data) }
        return hash.finalize().map { String(format: "%02x", $0) }.joined()
    }
    public func remove(fileID: String, from draft: UploadDraft) throws -> UploadDraft {
        lock.lock(); defer { lock.unlock() }
        guard let current = try existing(draft), current.id == draft.id, current.files == draft.files, !current.archived,
              let file = current.files.first(where: { $0.id == fileID }) else { throw ClientError.notReady("草稿已变化，请重新读取") }
        var next = current; next.files.removeAll { $0.id == fileID }; next.actionID = nil; next.actionFingerprint = nil
        try persist(next)
        try? FileManager.default.removeItem(at: fileURL(file, draft: current))
        return next
    }
    public func clear(_ draft: UploadDraft) throws -> UploadDraft {
        lock.lock(); defer { lock.unlock() }
        guard let current = try existing(draft), current.id == draft.id, current.files == draft.files else { throw ClientError.notReady("草稿已变化，请重新读取") }
        let next = UploadDraft(id: UUID().uuidString.lowercased(), owner: current.owner, date: current.date, type: current.type, title: "", files: [], submissionId: nil, archived: false)
        try persist(next)
        for file in current.files { try? FileManager.default.removeItem(at: fileURL(file, draft: current)) }
        return next
    }
    /// Install a complete generated snapshot atomically without mixing another homework draft.
    public func dailySnapshot(owner:String,date:String,text:String,pages:[URL]) throws ->UploadDraft {
        lock.lock();defer{lock.unlock()}
        guard !owner.isEmpty,ParityContract.validDate(date),!pages.isEmpty,pages.count<=20 else{throw ClientError.invalidPath}
        func uuid(_ value:String)->String {
            let h=SHA256.hash(data:Data(value.utf8)).map{String(format:"%02x",$0)}.joined()
            return "\(h.prefix(8))-\(h.dropFirst(8).prefix(4))-4\(h.dropFirst(13).prefix(3))-a\(h.dropFirst(17).prefix(3))-\(h.dropFirst(20).prefix(12))"
        }
        let fingerprint=uuid(owner+"|"+date+"|"+text)
        let old=try loadOrCreate(owner:owner,date:date,type:"work_plan")
        if old.dailyNoteFingerprint==fingerprint,!old.files.isEmpty{return old}
        let id=uuid(old.id+"|"+fingerprint)
        guard old.archived || old.files.isEmpty else{throw ClientError.notReady("「上传」中已有另一份工作计划素材，请先处理后再提交日日新")}
        let dir=folder(owner:owner,date:date,type:"work_plan")
        var copied:[URL]=[],files:[DraftFile]=[]
        do {
            for (i,page) in pages.enumerated() {
                let fid=uuid(id+"|\(i)"),relative=fid+".bin",target=dir.appendingPathComponent(relative)
                try FileManager.default.copyItem(at:page,to:target);copied.append(target)
                #if os(iOS)
                try FileManager.default.setAttributes([.protectionKey:FileProtectionType.complete],ofItemAtPath:target.path)
                #endif
                let size=try target.resourceValues(forKeys:[.fileSizeKey]).fileSize ?? 0
                guard size>0,size<=536_870_912 else{throw ClientError.notReady("生成的图片大小无效")}
                files.append(DraftFile(id:fid,name:"日日新-\(date)-\(i+1).jpg",contentType:"image/jpeg",byteSize:Int64(size),sha256:try Self.hash(target),relativePath:relative,homeworkPrepared:true))
            }
            var next=UploadDraft(id:id,owner:owner,date:date,type:"work_plan",title:"日日新 · 工作计划",files:files,submissionId:nil,archived:false)
            next.dailyNoteFingerprint=fingerprint
            try persist(next)
            for file in old.files{if let oldURL=try? fileURL(file,draft:old){try? FileManager.default.removeItem(at:oldURL)}}
            return next
        }catch{for file in copied{try? FileManager.default.removeItem(at:file)};throw error}
    }
    public func bindAction(_ intent: JSON, to draft: UploadDraft) throws -> UploadDraft {
        lock.lock(); defer { lock.unlock() }
        guard var current = try existing(draft), current.id == draft.id, current.files == draft.files else { throw ClientError.notReady("草稿已变化，请重新读取") }
        if current.actionFingerprint != intent.fingerprint || current.actionID == nil { current.actionID = UUID().uuidString.lowercased(); current.actionFingerprint = intent.fingerprint; try persist(current) }
        return current
    }
}
