import XCTest
@testable import ZzdCore

final class DailyNoteTests: XCTestCase {
 func testSnapshotExcludesPrivateNotesAndKeepsIdentity() throws {
  let note=DailyNote(priorities:[DailyPriority(what:"核对记录",why:"避免遗漏",done:true)],result:"完成核对",notes:"PRIVATE_ONLY")
  let text=note.snapshotText(date:"2026-11-21",name:"合成队员",studentNo:"99")
  XCTAssertTrue(text.contains("2026-11-21"));XCTAssertTrue(text.contains("99"));XCTAssertTrue(text.contains("核对记录"));XCTAssertFalse(text.contains("PRIVATE_ONLY"))
  XCTAssertEqual(try JSONDecoder().decode(DailyNote.self,from:JSONEncoder().encode(note)),note)
 }
 func testLimitsUseServerUTF16AndPrivateOnlyIsNotSubmission() throws {
  XCTAssertFalse(DailyNote(notes:"仅私人记录").hasSubmissionContent)
  XCTAssertThrowsError(try DailyNote(result:String(repeating:"🙂",count:1001)).validate())
  XCTAssertThrowsError(try DailyNote(priorities:Array(repeating:DailyPriority(),count:4)).validate())
  XCTAssertThrowsError(try DailyNote(result:"abc\u{0001}").validate())
 }
 func testLocalDraftIsAtomicAndAccountDateIsolated() throws {
  let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
  defer{try? FileManager.default.removeItem(at:root)}
  let store=DailyNoteStore(root:root),note=DailyNote(result:"今日总结",notes:"PRIVATE_ONLY")
  try store.save(DailyNoteRecord(owner:"a",date:"2026-11-21",note:note,revision:3,dirty:true,sequence:10))
  try store.save(DailyNoteRecord(owner:"a",date:"2026-11-21",note:DailyNote(result:"旧稿"),revision:2,dirty:true,sequence:9))
  XCTAssertEqual(try store.load(owner:"a",date:"2026-11-21")?.note,note)
  XCTAssertNil(try store.load(owner:"b",date:"2026-11-21"));XCTAssertNil(try store.load(owner:"a",date:"2026-11-20"))
  XCTAssertThrowsError(try store.load(owner:"a",date:"../escape"))
 }
 func testCloudMergePreservesDirtyLocalAndRecognizesLostReply() {
  let local=DailyNote(result:"本机稿"),cloud=DailyNote(result:"云端稿")
  XCTAssertEqual(DailyNoteMerge.decide(local:local,dirty:true,revision:1,cloud:cloud,cloudRevision:2),.conflict)
  XCTAssertEqual(DailyNoteMerge.decide(local:local,dirty:true,revision:1,cloud:local,cloudRevision:2),.cloud)
  XCTAssertEqual(DailyNoteMerge.decide(local:local,dirty:true,revision:1,cloud:cloud,cloudRevision:1),.local)
  XCTAssertEqual(DailyNoteMerge.decide(local:local,dirty:false,revision:1,cloud:cloud,cloudRevision:2),.cloud)
 }
 func testSnapshotRetryDoesNotDuplicateAndRecallCreatesFreshIdentity() throws {
  let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString),store=DraftStore(root:root)
  defer{try? FileManager.default.removeItem(at:root)}
  try FileManager.default.createDirectory(at:root,withIntermediateDirectories:true)
  let page=root.appendingPathComponent("page.jpg");try Data("synthetic-page".utf8).write(to:page)
  let first=try store.dailySnapshot(owner:"a",date:"2026-11-21",text:"公开记录",pages:[page])
  let again=try store.dailySnapshot(owner:"a",date:"2026-11-21",text:"公开记录",pages:[page])
  XCTAssertEqual(first.id,again.id);XCTAssertEqual(again.files.count,1)
  _ = try store.clear(again)
  let replacement=try store.dailySnapshot(owner:"a",date:"2026-11-21",text:"公开记录",pages:[page])
  XCTAssertNotEqual(first.id,replacement.id);XCTAssertEqual(replacement.type,"work_plan")
 }
 func testSnapshotCannotMixUnrelatedDraftAndFailedGenerationIsAtomic() throws {
  let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString),store=DraftStore(root:root)
  defer{try? FileManager.default.removeItem(at:root)}
  try FileManager.default.createDirectory(at:root,withIntermediateDirectories:true)
  let page=root.appendingPathComponent("page.jpg");try Data("synthetic-page".utf8).write(to:page)
  let original=try store.loadOrCreate(owner:"a",date:"2026-11-21",type:"work_plan")
  XCTAssertThrowsError(try store.dailySnapshot(owner:"a",date:"2026-11-21",text:"公开记录",pages:[page,root.appendingPathComponent("missing.jpg")]))
  XCTAssertEqual(try store.loadOrCreate(owner:"a",date:"2026-11-21",type:"work_plan").id,original.id)
  let handwritten=try store.add(source:page,name:"手写.jpg",contentType:"image/jpeg",to:original)
  XCTAssertThrowsError(try store.dailySnapshot(owner:"a",date:"2026-11-21",text:"公开记录",pages:[page]))
  XCTAssertEqual(try store.loadOrCreate(owner:"a",date:"2026-11-21",type:"work_plan").files,handwritten.files)
 }
}
