import Foundation

/// Camera photos are a separate message, never combined with the composer's unsent text/files.
/// Keep the photo and request identity until the server acknowledges the message.
public actor ChatCameraSender {
    private let api: APIClient
    private let store: DraftStore
    private let assets: AssetTransfer
    private var sending: Set<String> = []
    public init(api: APIClient, store: DraftStore, assets: AssetTransfer) {
        self.api = api; self.store = store; self.assets = assets
    }
    public func capture(source: URL, name: String, owner: String, conversation: String,
                        stage: @Sendable (String) -> Void = { _ in }) async throws {
        let id = try safeID(conversation)
        let key = owner + ":" + id
        guard sending.insert(key).inserted else { throw ClientError.notReady("照片正在发送") }
        defer { sending.remove(key) }
        let context = try await api.context(for:owner)
        try Task.checkCancellation()
        let draft = try store.loadOrCreate(owner:owner, date:"chat", type:"camera-" + id)
        guard draft.files.isEmpty else { throw ClientError.notReady("上张照片尚未确认发送，请先重试") }
        let pending = try store.add(source:source, name:name, contentType:"image/jpeg", to:draft)
        try await send(pending, conversation:id, context:context, stage:stage)
    }
    public func retry(owner: String, conversation: String,
                      stage: @Sendable (String) -> Void = { _ in }) async throws {
        let id = try safeID(conversation)
        let key = owner + ":" + id
        guard sending.insert(key).inserted else { throw ClientError.notReady("照片正在发送") }
        defer { sending.remove(key) }
        let context = try await api.context(for:owner)
        let pending = try store.loadOrCreate(owner:owner, date:"chat", type:"camera-" + id)
        guard pending.files.count == 1 else { throw ClientError.notReady("没有待重试的照片") }
        try await send(pending, conversation:id, context:context, stage:stage)
    }
    private func send(_ pending: UploadDraft, conversation: String, context: SessionContext,
                      stage: @Sendable (String) -> Void) async throws {
        try Task.checkCancellation()
        let file = pending.files[0]
        let attachment = try await assets.upload(
            file:file, url:store.fileURL(file,draft:pending),
            scope:"/social/conversations/" + conversation + "/attachments", owner:pending.owner, stage:stage)
        try await api.requireContext(context)
        let intent = try ParityContract.message(text:"", attachments:[attachment.s("attachmentId")], reply:nil, requestID:"")
        let saved = try store.bindAction(intent,to:pending)
        guard let action = saved.actionID else { throw ClientError.invalidResponse }
        stage("正在发送照片…")
        let result = try await api.request("/social/conversations/" + conversation + "/messages", method:"POST",
                                          body:intent.adding(["clientRequestId":.string(action)]), session:context)
        _ = try safeID(result.s("messageId"))
        try await api.requireContext(context)
        _ = try store.clear(saved)
    }
}
