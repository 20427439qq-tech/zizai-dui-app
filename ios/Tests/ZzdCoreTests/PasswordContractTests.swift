import XCTest
@testable import ZzdCore

private struct PasswordVault: SessionVault {
  func read() throws -> Data? { nil }
  func write(_ data: Data?) throws {}
}
private actor PasswordTransport: HTTPTransport {
  var restricted = true
  var paths: [String] = []
  func history() -> [String] { paths }
  func send(_ request: URLRequest, file: URL?) async throws -> (Data, HTTPURLResponse) {
    let path = request.url!.path
    paths.append(path)
    var status = 200
    let value: JSON
    if path.hasSuffix("/auth/login") {
      value = .object(["ok": .bool(true)])
    } else if path.hasSuffix("/auth/me") {
      value = .object([
        "memberId": .string("fixture"), "studentNo": .string("01"), "name": .string("合成账号"),
        "isTest": .bool(true), "isSuperadmin": .bool(true), "canManagePasswords": .bool(false),
        "passwordChangeRequired": .bool(restricted), "csrfToken": .string("fixture-csrf"),
      ])
    } else if path.hasSuffix("/auth/change-password") {
      XCTAssertEqual(request.value(forHTTPHeaderField: "X-CSRF-Token"), "fixture-csrf")
      let body = try JSONDecoder().decode(JSON.self, from: request.httpBody!)
      XCTAssertEqual(body.s("newPassword"), body.s("confirmPassword"))
      restricted = false
      value = .object(["ok": .bool(true)])
    } else {
      status = 403
      value = .body(["code": "PASSWORD_CHANGE_REQUIRED", "message": "请先修改默认密码"])
    }
    return (try JSONEncoder().encode(value), HTTPURLResponse(url: request.url!, statusCode: status, httpVersion: nil, headerFields: nil)!)
  }
}
final class PasswordContractTests: XCTestCase {
  func testLegacyMemberOmitsPasswordFlagsAndSuperadminDoesNotGrantAuthority() throws {
    let old = try JSON.body(["memberId": "fixture", "studentNo": "01", "name": "合成账号"])
      .adding(["isTest": .bool(true), "isSuperadmin": .bool(true)]).decode(Member.self)
    XCTAssertNil(old.canManagePasswords)
    XCTAssertNil(old.passwordChangeRequired)
    XCTAssertTrue(old.isSuperadmin == true)
  }
  func testRestrictedLoginRetainsCurrentSessionAndRefreshesFlagsAfterChange() async throws {
    let transport = PasswordTransport()
    let api = APIClient(transport: transport, vault: PasswordVault())
    let identity = try await api.login(name: "合成账号", password: "2026")
    XCTAssertTrue(identity.passwordChangeRequired == true)
    XCTAssertFalse(identity.canManagePasswords == true)
    let context = try await api.context(for: identity.memberId)
    do {
      _ = try await api.request("/catalog")
      XCTFail("Restricted request should fail")
    } catch let error as APIError {
      XCTAssertEqual(error.status, 403)
      XCTAssertEqual(error.code, "PASSWORD_CHANGE_REQUIRED")
    }
    try await api.requireContext(context)
    let generated = UUID().uuidString
    _ = try await api.request("/auth/change-password", method: "POST", body: .body([
      "newPassword": generated, "confirmPassword": generated,
    ]), session: context)
    let refreshed = try await api.me()
    XCTAssertFalse(refreshed.passwordChangeRequired == true)
    try await api.requireContext(context)
    let paths = await transport.history()
    XCTAssertEqual(paths.prefix(2), ["/api/v1/auth/login", "/api/v1/auth/me"])
  }
}
