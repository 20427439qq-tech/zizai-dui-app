import XCTest
@testable import ZzdCore
final class AssistantProgressTests:XCTestCase {
 func testServerClockAndHeartbeatExpiry(){
  let row=JSON.object(["stage":.string("generating"),"text":.string("正在根据资料组织回答"),"live":.bool(true),"startedAt":.string("2026-10-22T00:00:00.000Z"),"heartbeatAt":.string("2026-10-22T00:00:05Z")]);
  let fresh=AssistantProgress.view(row,serverTime:"2026-10-22T00:00:06.000Z",age:2);XCTAssertTrue(fresh.live);XCTAssertEqual(fresh.elapsedSeconds,8)
  XCTAssertFalse(AssistantProgress.view(row,serverTime:"2026-10-22T00:00:06.000Z",age:12).live)
  XCTAssertFalse(AssistantProgress.view(row,serverTime:"2026-10-22T00:00:20Z",age:0).live)
  XCTAssertEqual(AssistantProgress.view(row.adding(["stage":.string("failed")]),serverTime:"2026-10-22T00:00:06Z",age:0).text,"处理未完成，请稍后重试")
 }
 func testQueuedAndStalled(){
  let row=JSON.object(["stage":.string("queued"),"text":.string("已收到，正在排队"),"live":.bool(true),"startedAt":.string("2026-10-22T00:00:00Z"),"heartbeatAt":.string("2026-10-22T00:00:00Z")]);
  XCTAssertTrue(AssistantProgress.view(row,serverTime:"2026-10-22T00:01:00Z",age:0).live)
  XCTAssertFalse(AssistantProgress.view(row,serverTime:"2026-10-22T00:02:00Z",age:0).live)
 }
}
