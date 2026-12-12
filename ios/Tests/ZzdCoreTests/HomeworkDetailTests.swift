import XCTest
@testable import ZzdCore
final class HomeworkDetailTests: XCTestCase {
 func testStableIDWinsAndDuplicateNamesNeverFallback() {
  let a=JSON.body(["attachmentId":"a","originalName":"same.jpg"]), b=JSON.body(["attachmentId":"b","originalName":"same.jpg"])
  let p=JSON.body(["sourceAttachmentId":"b","sourceName":"same.jpg","text":"second"])
  XCTAssertEqual(HomeworkDetailPresentation.processing(for:b,originals:[a,b],items:[p]),p)
  XCTAssertEqual(HomeworkDetailPresentation.processing(for:a,originals:[a,b],items:[p]),.null)
  XCTAssertEqual(HomeworkDetailPresentation.processing(for:a,originals:[a,b],items:[.body(["sourceName":"same.jpg","text":"ambiguous"])]),.null)
 }
 func testUniqueLegacyNameOnlyAndNoExplicitForeignIDFallback() {
  let a=JSON.body(["attachmentId":"a","originalName":"one.jpg"])
  let legacy=JSON.body(["sourceName":"one.jpg","text":"legacy"])
  XCTAssertEqual(HomeworkDetailPresentation.processing(for:a,originals:[a],items:[legacy]),legacy)
  XCTAssertEqual(HomeworkDetailPresentation.processing(for:a,originals:[a],items:[legacy.adding(["sourceAttachmentId":.string("other")])]),.null)
 }
 func testOnlyActualValidSegmentTimesAreSeekable() {
  XCTAssertNil(HomeworkDetailPresentation.segmentStart(.body(["text":"no time"])))
  XCTAssertNil(HomeworkDetailPresentation.segmentStart(.object(["startMillis":.integer(-1),"endMillis":.integer(300)])))
  XCTAssertNil(HomeworkDetailPresentation.segmentStart(.object(["startMillis":.integer(400),"endMillis":.integer(300)])))
  XCTAssertEqual(HomeworkDetailPresentation.segmentStart(.object(["startMillis":.integer(28000),"endMillis":.integer(56000)])),28000)
 }
}
