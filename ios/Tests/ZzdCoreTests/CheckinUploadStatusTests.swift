import XCTest
@testable import ZzdCore

final class CheckinUploadStatusTests: XCTestCase {
    func testRestoredCheckinStatusUsesOnlyTheMatchingDraft() async throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        let file = root.appendingPathComponent("synthetic.jpg")
        try Data([1, 2, 3]).write(to: file)
        let store = DraftStore(root: root.appendingPathComponent("drafts"))
        let queue = DurableSubmissions(api: APIClient(), store: store)
        let empty = try store.loadOrCreate(owner: "local-owner", date: "2026-11-16", type: "work_plan")
        let draft = try store.add(source: file, name: "synthetic.jpg", contentType: "image/jpeg", to: empty)
        let other = try store.loadOrCreate(owner: "another-owner", date: draft.date, type: draft.type)
        let folder = store.root.appendingPathComponent("_pending")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let path = folder.appendingPathComponent(draft.id + ".json")
        let value = try JSONSerialization.jsonObject(with: JSONEncoder().encode(draft))

        func labels(status: String, phase: String? = nil) async throws -> [String: String] {
            var row: [String: Any] = ["draft": value, "status": status, "stage": "合成后台任务"]
            row["phase"] = phase
            try JSONSerialization.data(withJSONObject: row).write(to: path)
            return await queue.checkinPhases(for: [draft, other]).mapValues(\.label)
        }

        let active = try await labels(status: "running")
        let ready = try await labels(status: "running", phase: "awaitingArchive")
        let failed = try await labels(status: "failed", phase: "awaitingArchive")
        let finished = try await labels(status: "done", phase: "awaitingArchive")

        XCTAssertEqual(active, [draft.id: "上传中"])
        XCTAssertEqual(ready, [draft.id: "已上传、待归档"])
        XCTAssertEqual(failed, [draft.id: "上传失败"])
        XCTAssertTrue(finished.isEmpty)
    }
}
