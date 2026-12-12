import Foundation
import ZzdCore

struct ProbeError: Error, CustomStringConvertible { let description: String }
func expect(_ value: Bool, _ message: String) throws { if !value { throw ProbeError(description: message) } }
final class MemoryVault: SessionVault, @unchecked Sendable {
    private let lock = NSLock(); private var value: Data?
    func read() throws -> Data? { lock.lock(); defer { lock.unlock() }; return value }
    func write(_ data: Data?) throws { lock.lock(); defer { lock.unlock() }; value = data }
}
struct Step: @unchecked Sendable {
    let path: String
    let method: String
    var body: JSON = .object([:])
    var status = 200
    var headers: [String: String] = [:]
    var check: ((URLRequest, URL?) throws -> Void)?
    var timeout = false
    var delay: UInt64 = 0
}
actor ScriptedTransport: HTTPTransport {
    private var steps: [Step]
    init(_ steps: [Step]) { self.steps = steps }
    func send(_ request: URLRequest, file: URL?) async throws -> (Data, HTTPURLResponse) {
        guard !steps.isEmpty else { throw ProbeError(description: "unexpected request") }
        let s = steps.removeFirst()
        try expect(request.url?.path == "/api/v1" + s.path, "wrong route \(request.url?.path ?? "")")
        try expect(request.httpMethod == s.method, "wrong HTTP method")
        try s.check?(request, file)
        if s.delay > 0 { try await Task.sleep(nanoseconds: s.delay) }
        if s.timeout { throw URLError(.timedOut) }
        let response = HTTPURLResponse(url: request.url!, statusCode: s.status, httpVersion: "HTTP/1.1", headerFields: s.headers)!
        return (try JSONEncoder().encode(s.body), response)
    }
    func remaining() -> Int { steps.count }
}
let identity: JSON = .object(["memberId": .string("member-a"), "studentNo": .string("test-01"), "name": .string("合成测试成员"), "isTest": .bool(true), "csrfToken": .string("csrf-test")])
func authSteps() -> [Step] {
    [Step(path: "/auth/login", method: "POST", headers: ["Set-Cookie": "zzd_session=synthetic-cookie; Max-Age=3600; Secure; HttpOnly; SameSite=Strict; Path=/"]),
     Step(path: "/auth/me", method: "GET", body: identity, check: { req, _ in try expect(req.value(forHTTPHeaderField: "Cookie") == "zzd_session=synthetic-cookie", "cookie lost") })]
}
func signed(_ api: APIClient) async throws { _ = try await api.login(name: "synthetic", password: "synthetic-only") }
func checkWrite(_ req: URLRequest, _ file: URL?) throws {
    try expect(req.url?.host == "zzd.goodsilk.cn", "origin leaked")
    try expect(req.value(forHTTPHeaderField: "Origin") == "https://zzd.goodsilk.cn", "origin absent")
    try expect(req.value(forHTTPHeaderField: "X-CSRF-Token") == "csrf-test", "CSRF absent")
    try expect(req.value(forHTTPHeaderField: "Cookie") == "zzd_session=synthetic-cookie", "cookie absent")
}
var checks = 0
@MainActor func run(_ name: String, _ body: () async throws -> Void) async throws { try await body(); checks += 1; print("PASS \(name)") }

do {
    try await run("JSON preserves int64 and rejects unsafe count conversion") {
        let value = try JSONDecoder().decode(JSON.self, from: Data("9007199254740993".utf8))
        try expect(try value.decode(Int64.self) == 9_007_199_254_740_993, "integer precision lost")
        try expect(JSON.number(1e30).int == nil, "unsafe integer conversion accepted")
        do { _ = try JSON.array([.object([:])]).requiredRows(idKey: "messageId"); throw ProbeError(description: "missing identity accepted") } catch ClientError.invalidResponse {}
    }
    try await run("0.9.38 own profile completeness and optimistic edit contract") {
        let p = try JSONDecoder().decode(ContactProfile.self, from: Data(#"{"memberId":"a","studentNo":"01","name":"合成成员","phone":"123","address":"  ","updatedAt":"2026-10-19T00:00:00Z","active":true}"#.utf8))
        try expect(p.incomplete, "partial profile must remain incomplete")
        let edit = ContactEdit(requestID: "stable-edit", profile: p, phone: "456", address: "合成地址")
        try expect(edit.body["expectedUpdatedAt"].text == p.updatedAt, "edit lost concurrency version")
        try expect(edit.body["clientRequestId"].text == "stable-edit" && edit.body["memberId"] == .null && edit.body["name"] == .null, "edit identity or idempotency wrong")
        let empty = try JSONDecoder().decode(ContactProfile.self, from: Data(#"{"memberId":"a","studentNo":"01","name":"合成成员","active":true}"#.utf8))
        try expect(empty.incomplete && ContactEdit(profile: empty, phone: "", address: "").body["expectedUpdatedAt"] == .null, "unknown timestamp fabricated")
        let complete = try JSONDecoder().decode(ContactProfile.self, from: Data(#"{"memberId":"a","studentNo":"01","name":"合成成员","phone":"123","address":"合成地址","active":true}"#.utf8))
        try expect(!complete.incomplete, "complete profile stays red")
        try ContactEdit(profile: complete, phone: "+86 00000000", address: "合成地址").validate()
        for edit in [ContactEdit(profile: complete, phone: "abc", address: "合成地址"), ContactEdit(profile: complete, phone: "00000000", address: "bad\u{0001}")] {
            do { try edit.validate(); throw ProbeError(description: "invalid contact accepted") } catch ClientError.notReady {}
        }
    }
    try await run("timestamps display in server-assigned zone and Shanghai by default") {
        try expect(displayTime("2026-10-18T14:00:00.000Z") == "2026-10-18 22:00:00", "Shanghai display wrong")
        try expect(displayTime("2026-10-18T20:00:00Z", zoneID: "Europe/Paris") == "2026-10-18 22:00:00", "overseas display wrong")
        try expect(displayTime(nil) == "待确认", "missing time invented")
    }
    try await run("server schedule and overseas day are authoritative") {
        let json = Data(#"{"date":"2026-10-18","deadline":"2026-10-18T20:00:00Z","source":"服务器归档提交时间","serverTime":"2026-10-18T08:00:00Z","assignmentClock":{"zoneId":"Europe/Paris"},"items":[{"type":"company_philosophy","typeName":"企业哲学迭代","status":"missing"}]}"#.utf8)
        let c = try JSONDecoder().decode(Checkins.self, from: json)
        try expect(c.items.map(\.type) == ["company_philosophy"] && c.assignmentClock?.zoneId == "Europe/Paris", "client changed schedule")
        try expect(!c.items[0].isSubmitted && c.items[0].statusLabel == "待提交", "missing became submitted")
    }
    try await run("missing status is rejected and unknown status remains uncertain") {
        let item = try JSONDecoder().decode(CheckinItem.self, from: Data(#"{"type":"steps","typeName":"一万步","status":"unknown"}"#.utf8))
        try expect(item.statusLabel == "待确认" && !item.isSubmitted, "unknown became zero")
        do { _ = try JSONDecoder().decode(CheckinItem.self, from: Data(#"{"type":"steps"}"#.utf8)); throw ProbeError(description: "missing accepted") } catch is DecodingError {}
    }
    try await run("draft idempotency and member isolation survive reload") {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = DraftStore(root: root)
        var a = try store.loadOrCreate(owner: "a", date: "2026-10-18", type: "steps")
        a.submissionId = "s1"; try store.save(a)
        let again = try DraftStore(root: root).loadOrCreate(owner: "a", date: a.date, type: a.type)
        let other = try store.loadOrCreate(owner: "b", date: a.date, type: a.type)
        try expect(a.id == again.id && again.submissionId == "s1" && a.id != other.id, "draft identity lost")
    }
    try await run("archive requires matching source hash and byte count") {
        let f = DraftFile(id: "a", name: "a.jpg", contentType: "image/jpeg", byteSize: 3, sha256: String(repeating: "a", count: 64), relativePath: "a.bin")
        for s in [AttachmentState(status: "processing", byteSize: 3, sha256: f.sha256), AttachmentState(status: "archived", byteSize: 4, sha256: f.sha256), AttachmentState(status: "archived", byteSize: 3, sha256: "bad")] {
            do { try s.verify(f); throw ProbeError(description: "unverified archive accepted") } catch ClientError.archiveUnverified {}
        }
        try AttachmentState(status: "archived", byteSize: 2, sha256: "compressed", sourceByteSize: 3, sourceSha256: f.sha256).verify(f)
    }
    try await run("stale editor cannot overwrite a newer saved attachment") {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        let source = root.appendingPathComponent("test.jpg"); try Data([1, 2, 3]).write(to: source)
        let store = DraftStore(root: root.appendingPathComponent("drafts"))
        let old = try store.loadOrCreate(owner: "a", date: "2026-10-19", type: "steps")
        _ = try store.add(source: source, name: "one.jpg", contentType: "image/jpeg", to: old)
        do { _ = try store.add(source: source, name: "two.jpg", contentType: "image/jpeg", to: old); throw ProbeError(description: "stale draft overwrote current file list") } catch ClientError.notReady {}
        let saved = try store.loadOrCreate(owner: old.owner, date: old.date, type: old.type)
        try expect(saved.files.count == 1 && saved.files[0].name == "one.jpg", "newer draft lost")
    }
    try await run("login cookie, CSRF, and no client-owned business fields") {
        let t = ScriptedTransport(authSteps() + [Step(path: "/mobile/submissions", method: "POST", check: { req, file in
            try checkWrite(req, file); let b = try JSONDecoder().decode(JSON.self, from: req.httpBody!)
            try expect(b["memberId"] == .null && b["submittedAt"] == .null, "server-owned fields supplied")
        })])
        let api = APIClient(transport: t, vault: MemoryVault()); try await signed(api)
        _ = try await api.request("/mobile/submissions", method: "POST", body: .body(["clientSubmissionId": "stable"]))
        try expect(await t.remaining() == 0, "steps remain")
    }
    try await run("mutation without authenticated CSRF never reaches network") {
        let t = ScriptedTransport([]), api = APIClient(transport: ScriptedTransport([]), vault: MemoryVault())
        do { _ = try await api.request("/mobile/submissions", method: "POST"); throw ProbeError(description: "mutation accepted") } catch let e as APIError { try expect(e.status == 401, "wrong error") }
        try expect(await t.remaining() == 0, "unexpected network")
    }
    try await run("redirects rejected and 401 clears stored session") {
        let vault = MemoryVault()
        let t = ScriptedTransport(authSteps() + [Step(path: "/redirect", method: "GET", status: 302, headers: ["Location": "https://example.com"]), Step(path: "/expired", method: "GET", status: 401)])
        let api = APIClient(transport: t, vault: vault); try await signed(api)
        do { _ = try await api.request("/redirect"); throw ProbeError(description: "redirect accepted") } catch ClientError.invalidResponse {}
        do { _ = try await api.request("/expired"); throw ProbeError(description: "expired accepted") } catch let e as APIError { try expect(e.status == 401, "wrong error") }
        try expect(try vault.read() == nil, "session not cleared")
        try expect(await api.member == nil, "member retained")
    }
    try await run("unsafe paths rejected before transmission") {
        let api = APIClient(transport: ScriptedTransport([]), vault: MemoryVault())
        for p in ["//example.com", "/../auth", "/%2e%2e/auth", "/auth?x=1"] {
            do { _ = try await api.request(p); throw ProbeError(description: "unsafe path accepted") } catch ClientError.invalidPath {}
        }
    }
    try await run("logout invalidates an already in-flight response") {
        let t = ScriptedTransport(authSteps() + [Step(path: "/slow", method: "GET", delay: 200_000_000), Step(path: "/auth/logout", method: "POST")])
        let api = APIClient(transport: t, vault: MemoryVault()); try await signed(api)
        let work = Task { try await api.request("/slow") }; try await Task.sleep(nanoseconds: 40_000_000)
        try await api.logout()
        do { _ = try await work.value; throw ProbeError(description: "stale response accepted") } catch ClientError.sessionChanged {}
    }
    try await run("same-member relogin invalidates the old submission context") {
        let t = ScriptedTransport(authSteps() + authSteps())
        let api = APIClient(transport: t, vault: MemoryVault()); try await signed(api)
        let old = try await api.context(for: "member-a"); try await signed(api)
        do { _ = try await api.request("/mobile/submissions", method: "POST", session: old); throw ProbeError(description: "old context transmitted") } catch ClientError.sessionChanged {}
        try expect(await t.remaining() == 0, "stale upload reached network")
    }
    try await run("missing collection is an error instead of an empty list") {
        do { _ = try JSON.null.requiredRows(); throw ProbeError(description: "missing list became empty") } catch ClientError.invalidResponse {}
        try expect(try JSON.array([]).requiredRows().isEmpty, "empty list rejected")
    }
    try await run("timed-out PUT is queried then verified without duplicate upload") {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = DraftStore(root: root.appendingPathComponent("drafts")), source = root.appendingPathComponent("sample.jpg")
        try Data([1, 2, 3]).write(to: source)
        let d = try store.add(source: source, name: "sample.jpg", contentType: "image/jpeg", to: store.loadOrCreate(owner: "member-a", date: "2026-10-19", type: "steps"))
        let f = d.files[0], metadata: JSON = .object(["attachmentId": .string("a1"), "status": .string("archived"), "byteSize": .number(3), "sha256": .string(f.sha256)])
        let t = ScriptedTransport(authSteps() + [
            Step(path: "/mobile/capabilities", method: "GET", body: .object(["upload": .bool(true)])),
            Step(path: "/mobile/submissions", method: "POST", body: .body(["submissionId": "s1"]), check: { req, _ in let b = try JSONDecoder().decode(JSON.self, from: req.httpBody!); try expect(b["clientSubmissionId"].text == d.id, "unstable submission key") }),
            Step(path: "/mobile/submissions/s1/attachments/init", method: "POST", body: .body(["attachmentId": "a1"]), check: { req, _ in let b = try JSONDecoder().decode(JSON.self, from: req.httpBody!); try expect(b["clientAttachmentId"].text == f.id, "unstable attachment key") }),
            Step(path: "/mobile/attachments/a1/status", method: "GET", body: .body(["status": "pending"])),
            Step(path: "/mobile/attachments/a1/content", method: "PUT", check: { req, url in try checkWrite(req, url); try expect(url != nil && req.httpBody == nil, "upload should stream file") }, timeout: true),
            Step(path: "/mobile/attachments/a1/status", method: "GET", body: .body(["status": "processing"])),
            Step(path: "/mobile/attachments/a1/status", method: "GET", body: metadata),
            Step(path: "/mobile/submissions/s1", method: "GET", body: .object(["attachments": .array([metadata])]))
        ])
        let api = APIClient(transport: t, vault: MemoryVault()); try await signed(api)
        let result = try await SubmissionService(api: api, store: store, pause: {}).submit(d)
        try expect(result.archived && result.submissionId == "s1", "not verified")
        let persisted = try store.loadOrCreate(owner: d.owner, date: d.date, type: d.type)
        try expect(persisted.archived && persisted.files[0].id == f.id, "retry identity lost")
        try expect(await t.remaining() == 0, "unexpected duplicate or missing request")
    }
    print("\(checks) contract checks passed. Synthetic responses only; no production writes.")
} catch { fputs("FAIL: \(error)\n", stderr); exit(1) }
