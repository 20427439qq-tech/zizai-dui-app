import XCTest

@testable import ZzdCore

private final class ReviewVault: SessionVault, @unchecked Sendable {
  var data: Data?
  func read() throws -> Data? { data }
  func write(_ data: Data?) throws { self.data = data }
}
private actor ReviewTransport: HTTPTransport {
  var paths: [String] = []
  func send(_ r: URLRequest, file: URL?) async throws -> (Data, HTTPURLResponse) {
    paths.append(r.url!.path)
    let login = r.url!.path.hasSuffix("/auth/login")
    let body =
      login
      ? JSON.body(["sessionPolicy": "until_logout"])
      : JSON.body([
        "memberId": "review-user", "name": "Synthetic", "studentNo": "REVIEW",
        "csrfToken": "synthetic-csrf",
      ]).adding(["isTest": .bool(true)])
    return (
      try JSONEncoder().encode(body),
      HTTPURLResponse(
        url: r.url!, statusCode: 200, httpVersion: nil,
        headerFields: login
          ? ["Set-Cookie": "zzd_session=review-only; Max-Age=3600; Secure; HttpOnly; Path=/"] : nil)!
    )
  }
  func allPaths() -> [String] { paths }
}
final class ReviewEnvironmentTests: XCTestCase {
  func testExplicitReviewEnvironmentPersistsWithSessionAndNormalLoginReturnsToProduction()
    async throws
  {
    let vault = ReviewVault()
    let transport = ReviewTransport()
    let api = APIClient(transport: transport, vault: vault)
    _ = try await api.login(
      name: "Synthetic", password: "synthetic-test-password", reviewEnvironment: true)
    let paths = await transport.allPaths()
    XCTAssertTrue(paths.allSatisfy { $0.hasPrefix("/app-review/api/v1/") })
    let restoredTransport = ReviewTransport()
    let restored = APIClient(transport: restoredTransport, vault: vault)
    _ = try await restored.me()
    let restoredPaths = await restoredTransport.allPaths()
    XCTAssertEqual(restoredPaths, ["/app-review/api/v1/auth/me"])
    _ = try await restored.login(name: "Normal", password: "synthetic-test-password")
    let normalPaths = await restoredTransport.allPaths()
    XCTAssertEqual(Array(normalPaths.suffix(2)), ["/api/v1/auth/login", "/api/v1/auth/me"])
  }
}
