import XCTest
@testable import ZzdCore
final class ChatTimeTests:XCTestCase {
 private func instant(_ s:String)->Date {ISO8601DateFormatter().date(from:s)!}
 func testCalendarDayLabelsAndMinutePrecision(){
  let now=instant("2026-10-20T03:07:59Z")
  let cases=["2026-10-20T03:05:44Z":"11:05","2026-10-19T03:35:11Z":"昨天 11:35","2026-10-18T02:05:32Z":"星期日 10:05","2026-10-14T02:05:32Z":"星期三 10:05","2026-10-13T02:35:59Z":"10月13日 10:35","2026-11-02T02:35:59Z":"11月2日 10:35"]
  for (raw,want) in cases {XCTAssertEqual(chatTime(raw,now:now),want)}
  XCTAssertEqual(chatTime("bad",now:now),"待确认");XCTAssertEqual(chatTime(nil,now:now),"待确认")
 }
 func testMidnightDaylightSavingAndFractionalSeconds(){
  XCTAssertEqual(chatTime("2026-10-19T15:59:59Z",now:instant("2026-10-19T16:00:01Z")),"昨天 23:59")
  XCTAssertEqual(chatTime("2026-10-31T16:00:00Z",now:instant("2026-11-01T17:00:00Z"),zoneID:"America/New_York"),"昨天 12:00")
  XCTAssertEqual(chatTime("2026-10-20T03:05:44.123Z",now:instant("2026-10-20T03:07:00Z")),"11:05")
 }
}
