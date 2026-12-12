import Foundation

public actor SubmissionService {
    private let api: APIClient
    private let store: DraftStore
    private let pause: @Sendable () async throws -> Void
    public init(api: APIClient, store: DraftStore, pause: @escaping @Sendable () async throws -> Void = { try await Task.sleep(nanoseconds: 2_000_000_000) }) {
        self.api = api; self.store = store; self.pause = pause
    }
    private static func submissionTitle(_ draft: UploadDraft) -> String {
        let supplied = draft.title.trimmingCharacters(in: .whitespacesAndNewlines)
        if !supplied.isEmpty { return supplied }
        // Android quick-submit uses the assignment's label. Repair existing empty-title drafts too.
        let names = ["work_plan":"工作计划", "steps":"一万步", "scripture_copy":"练字", "video_diary":"视频日记", "chant_audio":"诵读录音", "written_assignment":"笔头作业", "company_philosophy":"企业哲学迭代"]
        return names[draft.type] ?? String((draft.files.first?.name ?? "作业附件").prefix(180))
    }
    /// Returns only after all expected attachments are re-read with matching source metadata.
    /// Group sync is deliberately a separate, explicit operation.
    public func submit(_ original: UploadDraft, onAllFilesReceived: @Sendable () async -> Void = {}, stage: @escaping @Sendable (String) async -> Void = { _ in }) async throws -> UploadDraft {
        let context = try await api.context(for: original.owner)
        guard !original.files.isEmpty, original.files.count <= 20, Set(original.files.map(\.id)).count == original.files.count else { throw ClientError.notReady("请选择1至20份附件") }
        let caps = try await api.request("/mobile/capabilities", session: context)
        guard caps["upload"].flag == true else { throw ClientError.notReady("上传尚未启用，草稿保留在本机") }
        var draft = original
        if let proof = draft.stepProofID {
            guard draft.type == "steps", draft.files.count <= 5, draft.files.allSatisfy({ $0.assetKind == "photo" }),
                  proof.isEmpty || draft.files.contains(where: { $0.id == proof }) else {
                throw ClientError.notReady("请选择一张步数凭证，每次最多上传5张照片")
            }
        }
        for file in draft.files {
            try Task.checkCancellation()
            let url = try store.fileURL(file, draft: draft)
            guard try DraftStore.hash(url) == file.sha256,
                  try url.resourceValues(forKeys: [.fileSizeKey]).fileSize == Int(file.byteSize) else { throw ClientError.notReady("本机附件已变化，停止提交") }
        }
        await stage("正在创建提交记录…")
        let created = try await api.request("/mobile/submissions", method: "POST", body: .body(["clientSubmissionId": draft.id, "assignmentDate": draft.date, "assignmentType": draft.type, "title": Self.submissionTitle(draft)]), session: context)
        guard let rawID = created["submissionId"].text else { throw ClientError.invalidResponse }
        let id = try safeID(rawID)
        if let prior = draft.submissionId, prior != id { throw ClientError.archiveUnverified }
        draft.submissionId = id; try store.save(draft)
        var expected: [(DraftFile, String)] = []
        let orderedFiles = draft.stepProofID.flatMap { proof in draft.files.first { $0.id == proof } }
            .map { proof in [proof] + draft.files.filter { $0.id != proof.id } } ?? draft.files
        for (index, file) in orderedFiles.enumerated() {
            try Task.checkCancellation(); try await api.requireContext(context)
            #if os(iOS)
            let legacyKind = draft.type == "steps" && file.assetKind == "photo" ? "ios_step_screenshot" : file.assetKind
            #else
            let legacyKind = file.assetKind
            #endif
            let kind = draft.stepProofID.map { $0 == file.id ? "step_proof" : "step_workout" } ?? legacyKind
            let meta: JSON = .object(["clientAttachmentId": .string(file.id), "originalName": .string(file.name), "byteSize": .number(Double(file.byteSize)), "sha256": .string(file.sha256), "assetKind": .string(kind)])
            let initValue = try await api.request("/mobile/submissions/\(id)/attachments/init", method: "POST", body: meta, session: context)
            guard let raw = initValue["attachmentId"].text else { throw ClientError.invalidResponse }
            let aid = try safeID(raw); expected.append((file, aid))
            let path = "/mobile/attachments/\(aid)"
            var state = try await api.request(path + "/status", session: context).decode(AttachmentState.self)
            if state.status != "archived" {
                await stage("上传附件：\(file.name)")
                do {
                    if caps.yes("resumableUpload") {
                        let isLast = index == draft.files.count - 1
                        try await ResumableTransfer.upload(api: api, path: path + "/transfer",
                            file: store.fileURL(file, draft: draft), context: context,
                            onReceived: { if isLast { await onAllFilesReceived() } }, stage: stage)
                    } else {
                        _ = try await api.request(path + "/content", method: "PUT", file: store.fileURL(file, draft: draft), session: context)
                    }
                }
                catch {
                    if error is CancellationError { throw error }
                    if let e = error as? URLError, e.code == .cancelled { throw CancellationError() }
                    if let e = error as? APIError, e.status < 500 { throw error }
                    guard error is URLError || error is ClientError || error is APIError else { throw error }
                    try await api.requireContext(context)
                    // A timed-out PUT can already be archived; query before any retry.
                    state = try await api.request(path + "/status", session: context).decode(AttachmentState.self)
                    if state.status != "archived" && state.status != "processing" && state.status != "uploading" { throw error }
                }
                await stage("正在确认服务器归档…")
                for attempt in 0..<30 {
                    try Task.checkCancellation(); try await api.requireContext(context)
                    state = try await api.request(path + "/status", session: context).decode(AttachmentState.self)
                    if state.status == "archived" { break }
                    if ["failed", "rejected"].contains(state.status) { throw ClientError.archiveUnverified }
                    if attempt < 29 { try await pause() }
                }
            }
            try state.verify(file)
        }
        guard Set(expected.map { $0.1 }).count == draft.files.count else { throw ClientError.archiveUnverified }
        try await api.requireContext(context)
        let result = try await api.request("/mobile/submissions/\(id)", session: context)
        guard let attachments = result["attachments"].rows else { throw ClientError.archiveUnverified }
        for (file, aid) in expected {
            guard let actual = attachments.first(where: { $0["attachmentId"].text == aid }) else { throw ClientError.archiveUnverified }
            try actual.decode(AttachmentState.self).verify(file)
        }
        try await api.requireContext(context)
        draft.archived = true; try store.save(draft); await stage("服务器已确认全部附件归档")
        return draft
    }
}
