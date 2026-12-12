import XCTest
@testable import ZzdCore

private final class LoginMediaVault: SessionVault, @unchecked Sendable {
    var data: Data?
    init(_ data: Data? = nil) { self.data = data }
    func read() throws -> Data? { data }
    func write(_ data: Data?) throws { self.data = data }
}
private actor LoginMediaTransport: HTTPTransport {
    var attachment: JSON = .null
    var submissionID = "submission-1"
    func send(_ r: URLRequest, file: URL?) async throws -> (Data, HTTPURLResponse) {
        let path = r.url!.path
        var value: JSON = .object([:]); var status = 200
        if path.hasSuffix("/auth/login") {
            let body = try JSONDecoder().decode(JSON.self, from:r.httpBody!)
            guard body["rememberDevice"].flag == true else { throw ClientError.invalidResponse }
            return (try JSONEncoder().encode(JSON.body(["sessionPolicy":"until_logout"])), HTTPURLResponse(url:r.url!,statusCode:200,httpVersion:nil,headerFields:["Set-Cookie":"zzd_session=remembered; Max-Age=3600; Secure; HttpOnly; Path=/"])!)
        } else if path.hasSuffix("/auth/remember") {
            guard r.value(forHTTPHeaderField:"X-CSRF-Token") == "csrf" else { throw ClientError.invalidResponse }
            value = .body(["sessionPolicy":"until_logout"])
        } else if path.hasSuffix("/auth/me") {
            guard r.value(forHTTPHeaderField: "Cookie") == "zzd_session=remembered" else {
                return (Data("{}".utf8), HTTPURLResponse(url:r.url!,statusCode:401,httpVersion:nil,headerFields:nil)!)
            }
            value = JSON.body(["memberId":"owner","studentNo":"01","name":"Synthetic","csrfToken":"csrf"]).adding(["isTest":.bool(true)])
        } else if path.hasSuffix("/mobile/capabilities") { value = .object(["upload":.bool(true)]) }
        else if path.hasSuffix("/mobile/submissions") {
            let body = try JSONDecoder().decode(JSON.self, from:r.httpBody!)
            if body.s("title").trimmingCharacters(in:.whitespacesAndNewlines).isEmpty {
                status = 400; value = .body(["code":"INVALID_FIELD","message":"作业主题格式不正确"])
            } else { value = .body(["submissionId":submissionID]) }
        } else if path.hasSuffix("/attachments/init") {
            let body = try JSONDecoder().decode(JSON.self, from:r.httpBody!)
            attachment = body.adding(["attachmentId":.string("attachment-1"),"status":.string("archived")])
            value = attachment
        } else if path.hasSuffix("/status") { value = attachment }
        else if path.hasSuffix("/"+submissionID) { value = .object(["attachments":.array([attachment])]) }
        return (try JSONEncoder().encode(value),HTTPURLResponse(url:r.url!,statusCode:status,httpVersion:nil,headerFields:nil)!)
    }
}
final class LoginMediaTests: XCTestCase {
    private func credential() throws -> Data {
        // A remembered credential survives the old cookie expiry after a process restart.
        try JSONSerialization.data(withJSONObject:["value":"remembered","expires":0,"persistent":true])
    }
    func testRememberedSessionRestoresAfterOldCookieExpiryAndLogoutClearsVault() async throws {
        let vault = LoginMediaVault(try credential())
        let api = APIClient(transport:LoginMediaTransport(),vault:vault)
        let member = try await api.me()
        XCTAssertEqual(member.memberId,"owner")
        try await api.logout()
        XCTAssertNil(vault.data)
    }
    func testLoginAndExistingSessionPersistOnlyAfterServerAcknowledgesPolicy() async throws {
        let vault = LoginMediaVault()
        let api = APIClient(transport:LoginMediaTransport(),vault:vault)
        _ = try await api.login(name:"Synthetic",password:"test-only")
        var saved = try JSONSerialization.jsonObject(with:vault.data!) as! [String:Any]
        XCTAssertEqual(saved["persistent"] as? Bool,true)
        saved["persistent"] = nil
        saved["expires"] = Date().addingTimeInterval(3600).timeIntervalSinceReferenceDate
        vault.data = try JSONSerialization.data(withJSONObject:saved)
        let restored = APIClient(transport:LoginMediaTransport(),vault:vault)
        _ = try await restored.me()
        try await restored.rememberDevice()
        saved = try JSONSerialization.jsonObject(with:vault.data!) as! [String:Any]
        XCTAssertEqual(saved["persistent"] as? Bool,true)
    }
    func testPhotoDraftWithNoTypedTitleCanSubmitAndVerifyArchive() async throws {
        // Current drafts are created with an empty title and must be repaired on retry as well.
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at:root) }
        try FileManager.default.createDirectory(at:root,withIntermediateDirectories:true)
        let photo = root.appendingPathComponent("camera.jpg")
        try Data([0xff,0xd8,0xff,0xd9]).write(to:photo)
        let store = DraftStore(root:root.appendingPathComponent("drafts"))
        var draft = try store.loadOrCreate(owner:"owner",date:"2026-10-20",type:"work_plan")
        draft = try store.add(source:photo,name:"camera.jpg",contentType:"image/jpeg",to:draft)
        let vault = LoginMediaVault(try JSONSerialization.data(withJSONObject:["value":"remembered","expires":Date().addingTimeInterval(3600).timeIntervalSinceReferenceDate]))
        let api = APIClient(transport:LoginMediaTransport(),vault:vault)
        _ = try await api.me()
        let submitted = try await SubmissionService(api:api,store:store,pause:{}).submit(draft)
        XCTAssertTrue(submitted.archived)
        XCTAssertEqual(submitted.files,draft.files)
        XCTAssertEqual(submitted.id,draft.id)
    }
}
extension LoginMediaTests {
 func testDurableSubmissionRestoresManifestOnlyForItsOwner()async throws {
  let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString);defer{try? FileManager.default.removeItem(at:root)};try FileManager.default.createDirectory(at:root,withIntermediateDirectories:true)
  let file=root.appendingPathComponent("synthetic.jpg");try Data([1,2,3]).write(to:file)
  let store=DraftStore(root:root.appendingPathComponent("drafts"));var draft=try store.loadOrCreate(owner:"owner",date:"2026-10-21",type:"work_plan");draft=try store.add(source:file,name:"synthetic.jpg",contentType:"image/jpeg",to:draft)
  let folder=store.root.appendingPathComponent("_pending");try FileManager.default.createDirectory(at:folder,withIntermediateDirectories:true)
  let value=try JSONSerialization.jsonObject(with:JSONEncoder().encode(draft))
  try JSONSerialization.data(withJSONObject:["draft":value,"status":"running","stage":"中断前上传中"]).write(to:folder.appendingPathComponent(draft.id+".json"))
  let api=APIClient(transport:LoginMediaTransport(),vault:LoginMediaVault(try credential()));_ = try await api.me();let queue=DurableSubmissions(api:api,store:store)
  await queue.resume(owner:"someone-else");let inactive=await queue.isActive(draft.id);XCTAssertFalse(inactive);XCTAssertFalse(try store.loadOrCreate(owner:"owner",date:draft.date,type:draft.type).archived)
  await queue.resume(owner:"owner");await queue.waitForCompletion(draft.id)
  XCTAssertTrue(try store.loadOrCreate(owner:"owner",date:draft.date,type:draft.type).archived)
  let saved=try JSONDecoder().decode(JSON.self,from:Data(contentsOf:folder.appendingPathComponent(draft.id+".json")));XCTAssertEqual(saved.s("status"),"done")
 }
}
