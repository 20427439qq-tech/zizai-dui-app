import XCTest
@testable import ZzdCore
final class FinanceTests:XCTestCase {
 func testBookkeepingDayUsesBeijingMidnight(){XCTAssertEqual(FinanceContract.day(ISO8601DateFormatter().date(from:"2026-10-19T16:30:00Z")!),"2026-10-20")}
 func testMoneyRejectsFractionsOfCentAndInvalidValues(){
  XCTAssertEqual(FinanceContract.cents("0.01"),1)
  XCTAssertEqual(FinanceContract.cents("1000.20"),100020)
  for value in ["0","-1","1.001","NaN","1000000.01",""]{XCTAssertNil(FinanceContract.cents(value))}
 }
}

final class FinanceFeedbackTests:XCTestCase {
 func testApprovalLocksBothChoicesUntilRequestFinishes(){var state=FinanceActionState();XCTAssertTrue(state.begin());XCTAssertTrue(state.submitting);XCTAssertFalse(state.begin());state.finish();XCTAssertFalse(state.submitting);XCTAssertTrue(state.begin())}
 func testIncomeNamesTheSourceHomeworkAndDoesNotInventMissingWork(){
  let row=JSON.object(["kind":.string("contribution"),"chargeItems":.array([.body(["typeName":"工作计划","reason":"当地22:00未按时提交"]),.body(["typeName":"一万步","reason":"当地22:00未按时提交"]),.body(["typeName":"工作计划","reason":"当地22:00未按时提交"])])]);XCTAssertEqual(FinanceContract.incomeDescription(row),"工作计划、一万步逾期乐捐")
  XCTAssertEqual(FinanceContract.incomeDescription(.body(["kind":"contribution","content":"历史截图待核"])),"乐捐项目待核")
  XCTAssertEqual(FinanceContract.incomeDescription(.object(["kind":.string("contribution"),"chargeItems":.array([.body(["typeName":"一万步","reason":"本人主动登记乐捐"])])])),"一万步乐捐")
  XCTAssertEqual(FinanceContract.incomeDescription(.body(["kind":"sponsorship","content":"共学资料"])),"赞助 · 共学资料")
 }
}
