import XCTest
@testable import ZzdCore

private struct CameraTestVault: SessionVault {
    func read() throws -> Data? { nil }
    func write(_ data: Data?) throws {}
}
private actor CameraTestTransport: HTTPTransport {
    var attachments: [String: JSON] = [:]
    var posts: [JSON] = []
    var failFirstAck: Bool
    init(failFirstAck: Bool = false) { self.failFirstAck = failFirstAck }
    func send(_ request: URLRequest, file: URL?) async throws -> (Data, HTTPURLResponse) {
        let path = request.url!.path
        let body = try request.httpBody.map { try JSONDecoder().decode(JSON.self, from: $0) } ?? .null
        let value: JSON
        if path.hasSuffix("/auth/me") {
            value = JSON.body(["memberId":"owner", "name":"Synthetic", "studentNo":"01", "csrfToken":"csrf"]).adding(["isTest":.bool(true)])
        } else if path.hasSuffix("/attachments") {
            let id = "asset-" + body.s("clientRequestId")
            let meta = body.adding(["attachmentId":.string(id), "status":.string("archived")])
            attachments[id] = meta
            value = meta
        } else if path.hasSuffix("/status") {
            value = attachments[String(path.split(separator:"/").dropLast().last!)] ?? .null
        } else if path.hasSuffix("/messages") {
            posts.append(body)
            if failFirstAck { failFirstAck = false; throw URLError(.timedOut) }
            value = .body(["messageId":"sent-photo"])
        } else { throw ClientError.invalidPath }
        return (try JSONEncoder().encode(value), HTTPURLResponse(url:request.url!, statusCode:200, httpVersion:nil, headerFields:nil)!)
    }
    func sent() -> [JSON] { posts }
}

final class ChatCameraTests: XCTestCase {
    private func fixture() throws -> (URL, URL, DraftStore) {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at:root, withIntermediateDirectories:true)
        let photo = root.appendingPathComponent("camera.jpg")
        try Data([0xff,0xd8,0xff,0xd9]).write(to:photo)
        return (root, photo, DraftStore(root:root.appendingPathComponent("drafts")))
    }
    func testCaptureSendsImmediatelyAndLeavesManualDraftUntouched() async throws {
        let (root, photo, store) = try fixture()
        defer { try? FileManager.default.removeItem(at:root) }
        var manual = try store.loadOrCreate(owner:"owner", date:"chat", type:"chat-all")
        manual.title = "unsent text"; try store.save(manual)
        manual = try store.add(source:photo, name:"other.jpg", contentType:"image/jpeg", to:manual)
        let transport = CameraTestTransport()
        let api = APIClient(transport:transport, vault:CameraTestVault()); _ = try await api.me()
        let sender = ChatCameraSender(api:api, store:store, assets:AssetTransfer(api:api))
        try await sender.capture(source:photo, name:"camera.jpg", owner:"owner", conversation:"all")
        let posts = await transport.sent()
        XCTAssertEqual(posts.count,1)
        XCTAssertEqual(posts[0].s("text"),"")
        XCTAssertEqual(posts[0]["attachmentIds"].rows?.count,1)
        let unchanged = try store.loadOrCreate(owner:"owner", date:"chat", type:"chat-all")
        XCTAssertEqual(unchanged.title,manual.title)
        XCTAssertEqual(unchanged.files,manual.files)
        XCTAssertTrue(try store.loadOrCreate(owner:"owner", date:"chat", type:"camera-all").files.isEmpty)
    }
    func testLostAcknowledgementKeepsPhotoAndRetryUsesSameRequestAfterRestart() async throws {
        let (root, photo, store) = try fixture()
        defer { try? FileManager.default.removeItem(at:root) }
        let transport = CameraTestTransport(failFirstAck:true)
        let api = APIClient(transport:transport, vault:CameraTestVault()); _ = try await api.me()
        let sender = ChatCameraSender(api:api, store:store, assets:AssetTransfer(api:api))
        do {
            try await sender.capture(source:photo, name:"camera.jpg", owner:"owner", conversation:"all")
            XCTFail("Expected lost acknowledgement")
        } catch let error as URLError { XCTAssertEqual(error.code,.timedOut) }
        let pending = try store.loadOrCreate(owner:"owner", date:"chat", type:"camera-all")
        XCTAssertEqual(pending.files.count,1)
        XCTAssertEqual(try Data(contentsOf:store.fileURL(pending.files[0],draft:pending)),try Data(contentsOf:photo))
        // A second capture must never overwrite an uncertain send.
        do {
            try await sender.capture(source:photo, name:"new.jpg", owner:"owner", conversation:"all")
            XCTFail("Overwrote pending photo")
        } catch ClientError.notReady {}
        let restarted = ChatCameraSender(api:api, store:DraftStore(root:store.root), assets:AssetTransfer(api:api))
        try await restarted.retry(owner:"owner", conversation:"all")
        let posts = await transport.sent()
        XCTAssertEqual(posts.count,2)
        XCTAssertEqual(posts[0],posts[1])
        XCTAssertFalse(posts[0].s("clientRequestId").isEmpty)
        XCTAssertTrue(try store.loadOrCreate(owner:"owner", date:"chat", type:"camera-all").files.isEmpty)
    }
    func testDifferentOwnerCannotSendPendingPhoto() async throws {
        let (root, photo, store) = try fixture()
        defer { try? FileManager.default.removeItem(at:root) }
        let transport = CameraTestTransport()
        let api = APIClient(transport:transport, vault:CameraTestVault()); _ = try await api.me()
        let sender = ChatCameraSender(api:api, store:store, assets:AssetTransfer(api:api))
        do {
            try await sender.capture(source:photo, name:"camera.jpg", owner:"other", conversation:"all")
            XCTFail("Cross-account send")
        } catch ClientError.sessionChanged {}
        let posts = await transport.sent()
        XCTAssertTrue(posts.isEmpty)
    }
}
