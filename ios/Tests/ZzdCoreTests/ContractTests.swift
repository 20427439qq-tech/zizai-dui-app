import XCTest
@testable import ZzdCore

final class ContractTests: XCTestCase {
    func testPendingScreenshotUsesAQuestionRatherThanFailing() {
        let pending = CheckinVerification(status: "pending", reason: "步数尚不能确定")
        XCTAssertEqual(pending.symbol, "?")
        XCTAssertFalse(pending.qualified)
        XCTAssertFalse(pending.failed)
        XCTAssertEqual(CheckinVerification(status: "processing", reason: "").symbol, "")
    }
    func testVerificationKeepsUploadedButInvalidWorkVisibleForCorrection() throws {
        let item = try JSONDecoder().decode(CheckinItem.self, from: Data(#"{"type":"steps","typeName":"一万步","status":"invalid","submissionId":"uploaded-id","verification":{"status":"failed","reason":"不足10000步","code":"BELOW_TARGET"}}"#.utf8))
        XCTAssertTrue(item.isSubmitted)
        XCTAssertFalse(item.isQualified)
        XCTAssertEqual(item.verification?.symbol, "✕")
        XCTAssertEqual(item.statusLabel, "不足10000步")
        XCTAssertEqual(CheckinVerification(status: "passed", reason: "10000步").symbol, "✓")
        XCTAssertFalse(CheckinVerification(status: "processing", reason: "").qualified)
    }
    func testServerDeterminesScheduledItemsAndLocalTravelDate() throws {
        let data = Data(#"{"date":"2026-10-18","deadline":"2026-10-18T14:00:00Z","source":"服务器归档提交时间","serverTime":"2026-10-18T08:00:00Z","assignmentClock":{"zoneId":"Europe/Paris"},"items":[{"type":"company_philosophy","typeName":"企业哲学迭代","status":"missing","submissionId":null,"homeworkLeave":null}]}"#.utf8)
        let result = try JSONDecoder().decode(Checkins.self, from: data)
        XCTAssertEqual(result.date, "2026-10-18")
        XCTAssertEqual(result.items.map(\.type), ["company_philosophy"])
        XCTAssertFalse(result.items[0].isSubmitted)
        XCTAssertEqual(result.assignmentClock?.zoneId, "Europe/Paris")
    }

    func testUploadRequiresArchivedMatchingSourceHashAndSize() throws {
        let f = DraftFile(id: "a", name: "test.jpg", contentType: "image/jpeg", byteSize: 3, sha256: String(repeating: "a", count: 64), relativePath: "a.jpg")
        XCTAssertThrowsError(try AttachmentState(status: "uploading", byteSize: 3, sha256: f.sha256).verify(f))
        XCTAssertThrowsError(try AttachmentState(status: "archived", byteSize: 4, sha256: f.sha256).verify(f))
        XCTAssertThrowsError(try AttachmentState(status: "archived", byteSize: 3, sha256: String(repeating: "b", count: 64)).verify(f))
        XCTAssertNoThrow(try AttachmentState(status: "archived", byteSize: 2, sha256: "compressed", sourceByteSize: 3, sourceSha256: f.sha256).verify(f))
    }

    func testUncertainDoesNotBecomeZeroOrSubmitted() throws {
        let item = try JSONDecoder().decode(CheckinItem.self, from: Data(#"{"type":"steps","typeName":"一万步","status":"unknown"}"#.utf8))
        XCTAssertEqual(item.statusLabel, "待确认")
        XCTAssertFalse(item.isSubmitted)
    }

    func testDraftRetryKeepsStableIdentityAndIsOwnerScoped() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = DraftStore(root: root)
        var d = try store.loadOrCreate(owner: "member-a", date: "2026-10-18", type: "steps")
        let original = d.id
        d.submissionId = "submission-1"
        try store.save(d)
        let same = try store.loadOrCreate(owner: "member-a", date: d.date, type: d.type)
        let other = try store.loadOrCreate(owner: "member-b", date: d.date, type: d.type)
        XCTAssertEqual(same.id, original)
        XCTAssertEqual(same.submissionId, "submission-1")
        XCTAssertNotEqual(other.id, original)
    }
}
