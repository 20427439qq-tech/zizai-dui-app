import Foundation
import XCTest
@testable import ZzdCore

private actor VoiceTestTransport {
  struct Call {
    let path: String
    let method: String
    let body: Data?
  }
  var calls: [Call] = []
  var archived = false
  var sent: UUID?
  let privateTarget = UUID().uuidString.lowercased()
  func transmit(_ request: URLRequest, file: URL?) throws -> (Data, HTTPURLResponse) {
    let url = try XCTUnwrap(request.url)
    let method = try XCTUnwrap(request.httpMethod)
    XCTAssertEqual(request.value(forHTTPHeaderField: "Authorization"), "Bearer scoped")
    XCTAssertNil(request.value(forHTTPHeaderField: "Cookie"))
    calls.append(Call(path: url.path, method: method, body: request.httpBody))
    var fields: [String: Any] = [:]
    if url.path.hasSuffix("/targets") {
      fields["items"] = [["conversationId": privateTarget, "name": "自在作业", "homeworkIntake": true]]
    } else if method == "PUT" {
      XCTAssertEqual(try Data(contentsOf: XCTUnwrap(file)), Data([1, 2, 3]))
      archived = true
    } else if url.path.hasSuffix("/send") {
      XCTAssertTrue(archived)
      XCTAssertNil(sent)
      sent = UUID()
      // The server saved the message before the reply was lost.
      throw URLError(.timedOut)
    } else if method == "GET" {
      fields["status"] = archived ? "archived" : "pending"
      if let sent { fields["messageId"] = sent.uuidString }
    }
    return (try JSONSerialization.data(withJSONObject: fields),
      try XCTUnwrap(HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: nil)))
  }
}

final class VoiceShareDeliveryTests: XCTestCase {
  func testNativeIntakeSelectsPrivateTargetAndDoesNotOpenGroupReceipt() async throws {
    let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
    defer { try? FileManager.default.removeItem(at: root) }
    let file = root.appendingPathComponent("IMG_20261117_194501.jpg")
    try Data([1, 2, 3]).write(to: file)
    let files = VoiceShareFiles(container: root)
    let access = VoiceShareAccess(token: "scoped", memberId: "member",
      conversationId: UUID().uuidString.lowercased(), expiresAt: Date().addingTimeInterval(600), reviewEnvironment: true)
    try files.save(access)
    let wire = VoiceTestTransport()
    let delivery = VoiceShareDelivery(files: files) { try await wire.transmit($0, file: $1) }
    let targets = try await delivery.targets(using: access)
    let target = try XCTUnwrap(targets.first)
    XCTAssertEqual(target.name, "自在作业")
    XCTAssertTrue(target.homeworkIntake)
    do {
      try await delivery.send(file, using: access, to: target)
      XCTFail("The simulated lost response must surface")
    } catch let error as URLError { XCTAssertEqual(error.code, .timedOut) }
    try await delivery.send(file, using: access, to: target)
    let calls = await wire.calls
    XCTAssertEqual(calls.first?.path, "/app-review/api/v1/voice-share/targets")
    XCTAssertTrue(calls.dropFirst().allSatisfy {
      $0.path.hasPrefix("/app-review/api/v1/voice-share/conversations/\(target.conversationId)/attachments/")
    })
    XCTAssertEqual(calls.filter { $0.path.hasSuffix("/send") }.count, 1)
    XCTAssertNil(files.takeSentRecording(memberId: access.memberId,
      conversationId: access.conversationId, reviewEnvironment: true))
  }

  func testReshareAfterLostResponseReadsReceiptWithoutSendingAgain() async throws {
    let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
    defer { try? FileManager.default.removeItem(at: root) }
    let file = root.appendingPathComponent("一条录音.m4a")
    let renamed = root.appendingPathComponent("同一录音.m4a")
    try Data([1, 2, 3]).write(to: file)
    try FileManager.default.copyItem(at: file, to: renamed)
    let files = VoiceShareFiles(container: root)
    let access = VoiceShareAccess(token: "scoped", memberId: "member",
      conversationId: UUID().uuidString, expiresAt: Date().addingTimeInterval(600), reviewEnvironment: true)
    try files.save(access)
    let wire = VoiceTestTransport()
    let delivery = VoiceShareDelivery(files: files) { try await wire.transmit($0, file: $1) }
    do {
      try await delivery.send(file, using: access)
      XCTFail("The lost response must be surfaced")
    } catch let error as URLError { XCTAssertEqual(error.code, .timedOut) }
    try await delivery.send(renamed, using: access)
    let calls = await wire.calls
    let creates = calls.filter { $0.method == "POST" && !$0.path.hasSuffix("/send") }
    XCTAssertEqual(creates.count, 2)
    XCTAssertEqual(creates.first?.path, creates.last?.path)
    XCTAssertTrue(creates.first?.path.hasPrefix("/app-review/api/v1/voice-share/") == true)
    let name = try JSONSerialization.jsonObject(with: XCTUnwrap(creates.last?.body)) as? [String: Any]
    XCTAssertEqual(name?["originalName"] as? String, file.lastPathComponent)
    XCTAssertEqual(calls.filter { $0.path.hasSuffix("/send") }.count, 1)
    XCTAssertEqual(calls.filter { $0.method == "PUT" }.count, 1)
    let sent = await wire.sent
    XCTAssertNil(files.takeSentRecording(memberId: "another-member",
      conversationId: access.conversationId, reviewEnvironment: true))
    XCTAssertNil(files.takeSentRecording(memberId: access.memberId,
      conversationId: access.conversationId, reviewEnvironment: false))
    XCTAssertEqual(files.takeSentRecording(memberId: access.memberId,
      conversationId: access.conversationId, reviewEnvironment: true), sent)
    XCTAssertNil(files.takeSentRecording(memberId: access.memberId,
      conversationId: access.conversationId, reviewEnvironment: true))
    files.clear()
    do {
      try await delivery.send(file, using: access)
      XCTFail("A cleared grant must not send")
    } catch VoiceShareError.loginRequired {}
  }
}
