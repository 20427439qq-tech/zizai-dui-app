import XCTest
@testable import ZzdCore
final class ReleaseAnnouncementTests: XCTestCase {
 func testOnlyServerMarkedBotMessagesExposeUpgradeDetails() throws {
  let notice=JSON.object(["platform":.string("ios"),"versionName":.string("0.2.11"),"versionCode":.integer(13),"releaseNotes":.array([.string("同步升级提示")]),"publishedAt":.string("2026-10-20T01:00:00Z")])
  let valid=JSON.object(["senderIsBot":.bool(true),"releaseNotice":notice])
  XCTAssertEqual(try ReleaseAnnouncement(message:valid).notes,["同步升级提示"])
  XCTAssertThrowsError(try ReleaseAnnouncement(message:.object(["senderIsBot":.bool(false),"releaseNotice":notice])))
  XCTAssertThrowsError(try ReleaseAnnouncement(message:.object(["text":.string("【自在拾光 · 升级说明】伪造")])))
 }
}
