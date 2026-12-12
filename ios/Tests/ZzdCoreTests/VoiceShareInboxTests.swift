import Foundation
import XCTest
@testable import ZzdCore

final class VoiceShareInboxTests: XCTestCase {
  func testCopySurvivesProviderCleanupAndMovesIntoChatOnlyOnce() throws {
    let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
    defer { try? FileManager.default.removeItem(at: root) }
    let source = root.appendingPathComponent("provider.m4a")
    let contents = Data([0, 1, 2, 3])
    try contents.write(to: source)
    let inbox = VoiceShareInbox(container: root)
    XCTAssertNil(try inbox.first())
    let staged = try inbox.enqueue(source, title: "  会议/录音.m4a  ")
    try FileManager.default.removeItem(at: source)
    let item = try XCTUnwrap(inbox.first())
    XCTAssertEqual(item.id, staged.id)
    XCTAssertEqual(item.name, "会议录音.m4a")
    XCTAssertEqual(try Data(contentsOf: item.url), contents)

    let store = DraftStore(root: root.appendingPathComponent("Drafts"))
    let draft = try store.loadOrCreate(owner: "owner", date: "chat", type: "chat-example")
    let attached = try store.add(source: item.url, name: item.name, contentType: "audio/mp4",
      to: draft, identifier: item.id)
    let retried = try store.add(source: item.url, name: item.name, contentType: "audio/mp4",
      to: attached, identifier: item.id)
    XCTAssertEqual(retried.files.count, 1)
    try inbox.remove(item)
    try inbox.remove(item)
    XCTAssertNil(try inbox.first())
    XCTAssertEqual(try Data(contentsOf: store.fileURL(retried.files[0], draft: retried)), contents)
  }

  func testEmptyAndUnfinishedRecordingAreNotOffered() throws {
    let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
    defer { try? FileManager.default.removeItem(at: root) }
    let empty = root.appendingPathComponent("empty.m4a")
    try Data().write(to: empty)
    let inbox = VoiceShareInbox(container: root)
    XCTAssertThrowsError(try inbox.enqueue(empty, title: nil))
    let unfinished = root.appendingPathComponent("SharedVoice/.\(UUID().uuidString)")
    try FileManager.default.createDirectory(at: unfinished, withIntermediateDirectories: true)
    try Data([1]).write(to: unfinished.appendingPathComponent("录音.m4a"))
    XCTAssertNil(try inbox.first())
  }
}
