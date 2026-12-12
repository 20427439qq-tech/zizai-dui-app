import Foundation
public struct AssistantProgressView:Equatable,Sendable {
 public let text:String
 public let live:Bool
 public let elapsedSeconds:Int
}
public enum AssistantProgress {
 public static func view(_ item:JSON,serverTime:String,age:TimeInterval)->AssistantProgressView {
  func timestamp(_ value:String)->TimeInterval {let parser=ISO8601DateFormatter();parser.formatOptions=[.withInternetDateTime,.withFractionalSeconds];if let date=parser.date(from:value){return date.timeIntervalSince1970};parser.formatOptions=[.withInternetDateTime];return parser.date(from:value)?.timeIntervalSince1970 ?? 0}
  let age=max(0,age),now=timestamp(serverTime)+age,stage=item.s("stage")
  let stale=age>=12 || (stage != "queued" && now-timestamp(item.s("heartbeatAt"))>=15) || (stage=="queued" && now-timestamp(item.s("startedAt"))>=120)
  let failed=stage=="failed",live=item.yes("live") && !stale && !failed
  return AssistantProgressView(text:failed ? "处理未完成，请稍后重试" : !live ? "连接暂未更新，请稍后查看" : item.s("text"),live:live,elapsedSeconds:Int(max(0,now-timestamp(item.s("startedAt")))))
 }
}
