import XCTest
@testable import ZzdCore
final class ChatRecallTests:XCTestCase{
 func testRecallDeadlineWithFractionalSecondsAndServerAuthority(){
 let now=Date(timeIntervalSince1970:0),row=JSON.object(["canRecall":.bool(true),"recallDeadline":.string("1970-01-01T00:02:00.000Z")]);XCTAssertTrue(ChatRecall.canRecall(row,now:now));XCTAssertFalse(ChatRecall.canRecall(row,now:now.addingTimeInterval(120)));XCTAssertFalse(ChatRecall.canRecall(row.adding(["canRecall":.bool(false)]),now:now))
 }
 func testRecallMetadataClearsCachedMediaCardsAndQuotedBodyWithoutDroppingHistory(){
 let original=JSON.object(["messageId":.string("one"),"senderName":.string("合成队友"),"text":.string("旧原文"),"attachments":.array([.object(["id":.string("file")])]),"financeExpense":.object(["amount":.integer(100)]),"reply":.null]);
 let quoted=JSON.object(["messageId":.string("two"),"text":.string("合成回复"),"reply":.object(["messageId":.string("one"),"text":.string("旧原文")])]);
 let result=ChatRecall.apply([original,quoted],updates:[.object(["messageId":.string("one"),"recalledAt":.string("2026-10-21T13:00:00Z")])]);
 XCTAssertEqual(result.count,2);XCTAssertEqual(result[0]["attachments"].rows,[]);XCTAssertEqual(result[0]["financeExpense"],.null);XCTAssertEqual(result[1]["reply"].s("text"),"原消息已撤回");XCTAssertFalse(result[0].s("text").contains("旧原文"));XCTAssertEqual(original.s("text"),"旧原文")
 }
}
