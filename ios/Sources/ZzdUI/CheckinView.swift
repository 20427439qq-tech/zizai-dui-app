import SwiftUI
import ZzdCore

struct CheckinView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.scenePhase) private var phase
    @State private var value: Checkins?
    @State private var error = ""
    @State private var loadRevision = 0
    var body: some View {
        List {
            if let value {
                Section {
                    Text(value.date).font(.system(size: 16))
                    Text("已交 \(value.items.filter(\.isSubmitted).count) / \(value.items.count)").font(.system(size: 28, design: .serif)).foregroundStyle(Palette.green)
                    Text("合格 \(value.items.filter(\.isQualified).count) / \(value.items.count)").font(.system(size: 14))
                    Text("截止：" + displayTime(value.deadline, zoneID: value.assignmentClock?.zoneId ?? "Asia/Shanghai")).font(.system(size: 14))
                    if let zone = value.assignmentClock?.zoneId { Text("作业时区：" + zone).font(.system(size: 14)) }
                    SourceLine(time: value.serverTime)
                    if !error.isEmpty { Text("下方保留上次读取结果，当前状态待确认").foregroundStyle(.orange).font(.system(size: 14)) }
                }
                Section("今日作业") {
                    ForEach(value.items) { item in
                        if let member = model.member {
                            if item.isSubmitted, let id = item.submissionId {
                                NavigationLink { AssignmentView(id: id) } label: { row(item) }
                            } else {
                                NavigationLink { SubmissionEditor(owner: member.memberId, date: value.date, item: item) } label: { row(item) }
                            }
                        }
                    }
                }
                Section { Text("请假、出国申请与乐捐页面正在迁移。当前日期、项目和状态由服务器返回。").font(.system(size: 14)).foregroundStyle(.secondary) }
            } else if error.isEmpty { ProgressView("正在读取今日打卡…") }
            if !error.isEmpty { Failure(message: error); Button("重新读取") { Task { await load() } } }
        }.scrollContentBackground(.hidden).background(Palette.cream).navigationTitle("打卡")
            .refreshable { await load() }
            .task(id: phase) { guard phase == .active else { return }; while !Task.isCancelled { await load(); do { try await Task.sleep(nanoseconds: 15_000_000_000) } catch { return } } }
    }
    private func row(_ item: CheckinItem) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 6) { Text(item.typeName).font(.system(size: 17)); Text(item.statusLabel).font(.system(size: 14)).foregroundStyle(.secondary) }
            Spacer(); Text(item.isSubmitted ? "查看" : "提交").font(.system(size: 14)).foregroundStyle(Palette.green)
            if let v = item.verification { Text(v.symbol).foregroundStyle(v.qualified ? .green : v.pending ? .yellow : .red).font(.system(size: 24)) }
        }.padding(.vertical, 7)
    }
    private func load() async {
        loadRevision += 1; let attempt = loadRevision
        do { let fresh = try await model.read("/checkins", query: ["steps": "apple_health"]).decode(Checkins.self); guard attempt == loadRevision else { return }; value = fresh; error = "" }
        catch is CancellationError {} catch { if attempt == loadRevision { self.error = error.localizedDescription } }
    }
}

struct SubmissionEditor: View {
    @EnvironmentObject private var model: AppModel
    let owner: String
    let date: String
    let item: CheckinItem
    @State private var draft: UploadDraft?
    @State private var error = ""
    @State private var stage = ""
    @State private var busy = false
    @State private var importing = false
    @State private var selectingPhotos = false
    @State private var task: Task<Void, Never>?
    var body: some View {
        List {
            Section {
                Text(item.typeName).font(.system(size: 24, design: .serif))
                Text("作业日期：" + date)
                Text("上传人：" + (model.member?.name ?? "待确认"))
                Text("草稿、传输完成和服务器归档分别确认。未归档时可保留草稿后重试。").font(.system(size: 14)).foregroundStyle(.secondary)
            }
            Section("本地草稿") {
                if let draft {
                    if draft.files.isEmpty { Text("尚未选择附件") }
                    ForEach(draft.files) { file in VStack(alignment: .leading, spacing: 6) { Text(file.name); Text(ByteCountFormatter.string(fromByteCount: file.byteSize, countStyle: .file) + " · " + (draft.archived ? "已核对归档" : "仅本机草稿")).font(.system(size: 14)).foregroundStyle(.secondary) } }
                    if !draft.archived {
                        Button("选择照片或视频") { selectingPhotos = true }.disabled(busy || draft.files.count >= 20)
                        Button("从文件选择录音、文档或媒体") { importing = true }.disabled(busy || draft.files.count >= 20)
                    }
                } else if error.isEmpty { ProgressView("正在读取草稿…") }
            }
            if !stage.isEmpty { Text(stage).font(.system(size: 15)).accessibilityIdentifier("submissionStage") }
            if busy { ProgressView("处理中，请保持 App 在前台") }
            if !error.isEmpty { Failure(message: error) }
            Section {
                Button(draft?.archived == true ? "已核对归档" : "检查并提交") { submit() }.disabled(busy || draft?.archived == true || draft?.files.isEmpty != false)
                Text("本批只提交作业归档；自动同步群聊将在下一批接通。").font(.system(size: 13)).foregroundStyle(.secondary)
            }
        }.navigationTitle(item.typeName).compactTitle()
            .task { do { draft = try model.drafts.loadOrCreate(owner: owner, date: date, type: item.type) } catch { self.error = error.localizedDescription } }
            .fileImporter(isPresented: $importing, allowedContentTypes: [.data], allowsMultipleSelection: true) { result in
                switch result {
                case .success(let urls): prepare(urls)
                case .failure(let e): error = e.localizedDescription
                }
            }
            .sheet(isPresented: $selectingPhotos) { NativePhotoPicker(limit: max(1, 20 - (draft?.files.count ?? 0))) { urls in selectingPhotos = false; prepare(urls, removeSources: true) } }
            .onDisappear { task?.cancel() }
    }
    private func prepare(_ urls: [URL], removeSources: Bool = false) {
        guard !busy, let original = draft, !original.archived else { return }
        guard urls.count <= 20 - original.files.count else { error = "本项最多还能添加\(20 - original.files.count)份"; if removeSources { urls.forEach(cleanPickedFile) }; return }
        busy = true; error = ""
        task = Task { @MainActor in
            defer { busy = false; if removeSources { urls.forEach(cleanPickedFile) } }
            do {
                var current = original
                for url in urls {
                    try Task.checkCancellation(); try await model.api.requireOwner(owner)
                    stage = "正在准备和压缩素材…"
                    let access = url.startAccessingSecurityScopedResource(); defer { if access { url.stopAccessingSecurityScopedResource() } }
                    let prepared = try await MediaPreparation.prepare(url)
                    defer { if prepared.temporary { try? FileManager.default.removeItem(at: prepared.url) } }
                    try Task.checkCancellation()
                    let store = model.drafts, snapshot = current
                    current = try await Task.detached { try store.add(source: prepared.url, name: prepared.name, contentType: prepared.mime, to: snapshot) }.value
                    draft = current
                }
                stage = "草稿已保存，尚未上传"
            } catch is CancellationError { stage = "操作已暂停，已保存草稿仍保留" }
            catch { self.error = error.localizedDescription; stage = "已保存的草稿仍保留" }
        }
    }
    private func submit() {
        guard let original = draft, !busy else { return }
        busy = true; error = ""
        let service = SubmissionService(api: model.api, store: model.drafts)
        task = Task { @MainActor in
            defer {
                busy = false
                do { draft = try model.drafts.loadOrCreate(owner: owner, date: date, type: item.type) }
                catch { self.error = error.localizedDescription }
            }
            do {
                draft = try await service.submit(original, stage: { text in
                    await MainActor.run { stage = text }
                })
                stage = "服务器已确认全部附件归档"
            }
            catch is CancellationError { stage = "已暂停。下次提交将先查询归档状态" }
            catch { self.error = error.localizedDescription; stage = "未确认归档，草稿保留" }
        }
    }
}
