import XCTest
@testable import ZzdCore

final class ParityContractTests: XCTestCase {
    func testSharedLabelsUseSourcePositionWithoutChangingDisplayedTime() throws {
        func row(_ id:String,_ seq:Int64,_ source:Int64,_ original:String) -> JSON { .object([
            "messageId":.string(id),"seq":.integer(seq),"createdAt":.string(original),
            "sourceOrigin":.object(["kind":.string("wechat"),"sourceOrder":.integer(source),
                "sourceTimelineAt":.string("2026-10-25T21:59:00+08:00")])]) }
        let rows=try ParityContract.mergeMessages([], [row("later",1,2,"2026-10-25T21:58:00+08:00"),row("first",2,1,"2026-10-25T21:59:00+08:00")], hidden: [])
        XCTAssertEqual(rows.map{$0.s("messageId")},["first","later"])
        XCTAssertEqual(rows[1].s("createdAt"),"2026-10-25T21:58:00+08:00")
    }
    func testSameMinuteUsesSourceOrderAfterDelayedEvidence() throws {
        func row(_ id:String,_ seq:Int64,_ source:Int64) -> JSON { .object(["messageId":.string(id),"seq":.integer(seq),
            "createdAt":.string("2026-10-25T21:59:00+08:00"),"sourceOrigin":.object(["kind":.string("wechat"),"sourceOrder":.integer(source)])]) }
        XCTAssertEqual(try ParityContract.mergeMessages([], [row("second",1,2),row("first",2,1)], hidden: []).map{$0.s("messageId")}, ["first","second"])
    }
    func testImportedHistoryUsesOriginalTimeInsteadOfArrivalSequence() throws {
        let oa:JSON = .object(["messageId": .string("oa"), "seq": .integer(1), "createdAt": .string("2026-10-25T22:00:00+08:00")])
        let imported:JSON = .object(["messageId": .string("wechat"), "seq": .integer(2), "createdAt": .string("2026-10-25T21:59:00+08:00"),
            "sourceOrigin": .object(["kind": .string("wechat")])])
        XCTAssertEqual(try ParityContract.mergeMessages([oa], [imported], hidden: []).map { $0.s("messageId") }, ["wechat", "oa"])
    }
    func testMessageRetryKeyAndIdentityBoundary() throws {
        let key = "same-request"
        let body = try ParityContract.message(text: " hello ", attachments: ["asset-a"], mentions: ["member-a"], reply: "message-a", requestID: key)
        XCTAssertEqual(body["clientRequestId"].text, key)
        XCTAssertEqual(body["text"].text, "hello")
        XCTAssertNil(body["senderId"].text)
        XCTAssertEqual(body["attachmentIds"].rows, [.string("asset-a")])
        XCTAssertThrowsError(try ParityContract.message(text: " ", attachments: [], mentions: [], reply: nil, requestID: key))
        XCTAssertThrowsError(try ParityContract.message(text: String(repeating: "字", count: 4001), attachments: [], mentions: [], reply: nil, requestID: key))
        XCTAssertThrowsError(try ParityContract.message(text: "hi", attachments: ["../bad"], mentions: [], reply: nil, requestID: key))
    }
    func testActivityCursorAndArchiveFiltersMatchAndroid() throws {
        XCTAssertEqual(ParityContract.activityQuery(before: "2026|a"), ["before": "2026|a"])
        let q = try ParityContract.archiveQuery(start: "2026-10-01", end: "2026-10-19", member: "member-a", type: "steps", page: 2)
        XCTAssertEqual(q["memberId"], "member-a")
        XCTAssertEqual(q["assignmentType"], "steps")
        XCTAssertEqual(q["page"], "2")
        XCTAssertThrowsError(try ParityContract.archiveQuery(start: "2026-10-20", end: "2026-10-19", member: "", type: "", page: 1))
    }
    func testChantLocalTicketAllowsOnlyExactServerPathAndOpaqueToken() throws {
        let token=String(repeating:"a",count:64)
        XCTAssertNoThrow(try ParityContract.downloadURL("https://zzd.goodsilk.cn/api/v1/chant-recordings/content?token="+token))
        XCTAssertNoThrow(try ParityContract.downloadURL("https://zzd.goodsilk.cn/app-review/api/v1/chant-recordings/content?token="+token))
        for raw in ["https://zzd.goodsilk.cn/api/v1/other?token="+token,"https://zzd.goodsilk.cn/api/v1/chant-recordings/content?token=short","https://zzd.goodsilk.cn/api/v1/chant-recordings/content?token="+token+"&url=evil","https://zzd.goodsilk.cn:443/api/v1/chant-recordings/content?token="+token] {
            XCTAssertThrowsError(try ParityContract.downloadURL(raw))
        }
    }
    func testSignedDownloadRejectsForeignOriginAndCredentials() throws {
        XCTAssertNoThrow(try ParityContract.downloadURL("https://goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com/a?signature=x"))
        for bad in ["http://goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com/a", "https://evil.example/a", "https://user:password@goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com/a", "https://goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com:444/a"] {
            XCTAssertThrowsError(try ParityContract.downloadURL(bad))
        }
    }
    func testMergeUpdatesDuplicateAndRemovesHiddenWithoutLosingHistory() throws {
        let old: [JSON] = [.object(["messageId": .string("a"), "seq": .integer(1), "text": .string("old")]), .object(["messageId": .string("b"), "seq": .integer(2)])]
        let fresh: [JSON] = [.object(["messageId": .string("b"), "seq": .integer(2), "text": .string("new")]), .object(["messageId": .string("c"), "seq": .integer(3)])]
        let merged = try ParityContract.mergeMessages(old, fresh, hidden: ["a"])
        XCTAssertEqual(merged.map { $0["messageId"].text }, ["b", "c"])
        XCTAssertEqual(merged.first?["text"].text, "new")
        XCTAssertThrowsError(try ParityContract.mergeMessages([], [.body(["text": "missing ID"])], hidden: []))
    }
    func testRetryIdentityOnlyChangesForChangedIntent() {
        var intent = RequestIdentity()
        let first = intent.key(for: "same payload")
        XCTAssertEqual(intent.key(for: "same payload"), first)
        XCTAssertNotEqual(intent.key(for: "changed payload"), first)
    }
    func testLedgerAmountHasUnitsGroupingExactCentsAndUnknownState() {
        XCTAssertEqual(ParityContract.amount(.integer(100050)),"1,000.50 元")
        XCTAssertEqual(ParityContract.amount(.integer(-123)),"-1.23 元")
        XCTAssertEqual(ParityContract.amount(.integer(0)),"0.00 元")
        XCTAssertEqual(ParityContract.amount(.null),"待查询")
        XCTAssertEqual(ParityContract.amount(.string("100000")),"待查询")
    }
    func testChatUsesAndroidNineFileLimit() {
        XCTAssertThrowsError(try ParityContract.message(text:"",attachments:(1...10).map{"a-\($0)"},reply:nil,requestID:"same"))
    }
    func testRemovingDraftFileRejectsStaleSnapshotAndKeepsOtherFiles() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let source = root.appendingPathComponent("input.txt")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        try Data("original".utf8).write(to: source)
        let store = DraftStore(root: root.appendingPathComponent("store"))
        let empty = try store.loadOrCreate(owner: "a", date: "2026-10-19", type: "steps")
        let one = try store.add(source: source, name: "a.txt", contentType: "text/plain", to: empty)
        let two = try store.add(source: source, name: "b.txt", contentType: "text/plain", to: one)
        XCTAssertThrowsError(try store.remove(fileID: one.files[0].id, from: one))
        let remaining = try store.remove(fileID: two.files[0].id, from: two)
        XCTAssertEqual(remaining.files.map(\.name), ["b.txt"])
        XCTAssertTrue(FileManager.default.fileExists(atPath: try store.fileURL(remaining.files[0], draft: remaining).path))
    }
    func testActionIdentitySurvivesRestartAndClearRejectsOldPage() throws {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer{try? FileManager.default.removeItem(at:root)}
        let store=DraftStore(root:root)
        let draft=try store.loadOrCreate(owner:"a",date:"chat",type:"group")
        let intent=JSON.body(["text":"same","replyToMessageId":"quote-a"])
        let bound=try store.bindAction(intent,to:draft)
        let relaunched=DraftStore(root:root)
        let recovered=try relaunched.loadOrCreate(owner:"a",date:"chat",type:"group")
        XCTAssertEqual(try relaunched.bindAction(intent,to:recovered).actionID,bound.actionID)
        XCTAssertNotEqual(try relaunched.bindAction(.body(["text":"changed"]),to:recovered).actionID,bound.actionID)
        let cleared=try store.clear(recovered)
        XCTAssertNotEqual(cleared.id,recovered.id)
        XCTAssertNil(cleared.actionID)
        XCTAssertThrowsError(try store.save(recovered))
        XCTAssertThrowsError(try store.bindAction(intent,to:recovered))
        XCTAssertThrowsError(try store.clear(recovered))
    }
    func testUnconfirmedMutationKeepsRequestKeyAcrossRestartAndOwnerChanges()throws {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer{try? FileManager.default.removeItem(at:root)}
        let body=JSON.body(["reason":"synthetic","clientRequestId":"first"])
        let store=PendingMutations(store:DraftStore(root:root))
        let pending=try store.begin(owner:"a",path:"/leaves",method:"POST",body:body)
        let restarted=PendingMutations(store:DraftStore(root:root))
        let retry=try restarted.begin(owner:"a",path:"/leaves",method:"POST",body:body.adding(["clientRequestId":.string("new-caller-key")]))
        XCTAssertEqual(pending.key,retry.key)
        let other=try restarted.begin(owner:"b",path:"/leaves",method:"POST",body:body.adding(["clientRequestId":.string("other-owner")]))
        XCTAssertNotEqual(other.key,pending.key)
        try restarted.complete(retry)
        let next=try restarted.begin(owner:"a",path:"/leaves",method:"POST",body:body.adding(["clientRequestId":.string("next-action")]))
        XCTAssertEqual(next.key,"next-action")
        XCTAssertNotEqual(next.key,pending.key)
    }
}
