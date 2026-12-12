import Foundation

extension JSON {
  public func s(_ key: String, _ fallback: String = "") -> String { self[key].text ?? fallback }
  public func yes(_ key: String) -> Bool { self[key].flag ?? (self[key].int == 1) }
  public func adding(_ fields: [String: JSON]) -> JSON {
    guard case .object(var object) = self else { return .object(fields) }
    object.merge(fields) { _, new in new }
    return .object(object)
  }
  public var fingerprint: String {
    String(data: (try? JSONEncoder.sorted.encode(self)) ?? Data(), encoding: .utf8) ?? ""
  }
}
extension JSONEncoder {
  fileprivate static var sorted: JSONEncoder {
    let e = JSONEncoder()
    e.outputFormatting = [.sortedKeys]
    return e
  }
}
public struct RequestIdentity: Sendable {
  private var intent = ""
  private var value = UUID().uuidString.lowercased()
  public init() {}
  public mutating func key(for fingerprint: String) -> String {
    if intent != fingerprint {
      intent = fingerprint
      value = UUID().uuidString.lowercased()
    }
    return value
  }
}
public enum ParityContract {
  public static func amount(_ value: JSON) -> String {
    guard let cents = value.int else { return "待查询" }
    let format = NumberFormatter()
    format.locale = Locale(identifier: "en_US_POSIX")
    format.numberStyle = .decimal
    format.usesGroupingSeparator = true
    format.groupingSeparator = ","
    format.minimumFractionDigits = 2
    format.maximumFractionDigits = 2
    let number = NSDecimalNumber(decimal: Decimal(cents) / 100)
    return format.string(from: number).map { $0 + " 元" } ?? "待查询"
  }
  public static func message(
    text: String, attachments: [String], mentions: [String] = [], reply: String?, requestID: String
  ) throws -> JSON {
    let text = text.trimmingCharacters(in: .whitespacesAndNewlines)
    guard text.utf16.count <= 4000, !text.isEmpty || !attachments.isEmpty, attachments.count <= 9,
      Set(attachments).count == attachments.count
    else { throw ClientError.notReady("请输入消息；单条最多4000字、9份附件") }
    for id in attachments + mentions { _ = try safeID(id) }
    var b: [String: JSON] = [
      "clientRequestId": .string(requestID), "text": .string(text),
      "attachmentIds": .array(attachments.map(JSON.string)),
    ]
    if let reply { b["replyToMessageId"] = .string(try safeID(reply)) }
    // The server parses @ names against current group membership; the client never asserts sender identity.
    return .object(b)
  }
  public static func activityQuery(before: String?) -> [String: String] {
    before.map { ["before": $0] } ?? [:]
  }
  public static func validDate(_ s: String) -> Bool {
    let f = DateFormatter()
    f.locale = Locale(identifier: "en_US_POSIX")
    f.timeZone = TimeZone(secondsFromGMT: 0)
    f.dateFormat = "yyyy-MM-dd"
    f.isLenient = false
    return s.count == 10 && f.date(from: s).map { f.string(from: $0) == s } == true
  }
  public static func archiveQuery(
    start: String, end: String, member: String, type: String, page: Int
  ) throws -> [String: String] {
    guard validDate(start), validDate(end), start <= end, page > 0 else {
      throw ClientError.notReady("开始日期不能晚于结束日期")
    }
    if !member.isEmpty { _ = try safeID(member) }
    return [
      "startDate": start, "endDate": end, "memberId": member, "assignmentType": type,
      "page": String(page), "pageSize": "20",
    ]
  }
  public static func downloadURL(_ raw: String) throws -> URL {
    guard let c = URLComponents(string: raw), c.scheme == "https",
      (c.host == "goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com" ||
        (c.host == "zzd.goodsilk.cn" &&
         ["/api/v1/chant-recordings/content", "/app-review/api/v1/chant-recordings/content"].contains(c.percentEncodedPath) &&
         c.percentEncodedQuery?.range(of: "^token=[a-f0-9]{64}$", options: .regularExpression) != nil)),
      c.user == nil, c.password == nil, c.port == nil, c.fragment == nil, let url = c.url
    else { throw ClientError.notReady("原件下载来源不正确") }
    return url
  }
  public static func mergeMessages(_ old: [JSON], _ fresh: [JSON], hidden: Set<String>) throws
    -> [JSON]
  {
    _ = try JSON.array(old).requiredRows(idKey: "messageId")
    _ = try JSON.array(fresh).requiredRows(idKey: "messageId")
    var values = Dictionary(uniqueKeysWithValues: old.map { ($0.s("messageId"), $0) })
    fresh.forEach { values[$0.s("messageId")] = $0 }
    let imported = values.values.contains { $0["sourceOrigin"].s("kind") == "wechat" }
    let formatter = ISO8601DateFormatter()
    func epoch(_ row: JSON) -> Double {
      let source = row["sourceOrigin"].s("sourceTimelineAt")
      let value = source.isEmpty ? row.s("createdAt") : source
      formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
      if let value = formatter.date(from: value) { return value.timeIntervalSince1970 }
      formatter.formatOptions = [.withInternetDateTime]
      return formatter.date(from: value)?.timeIntervalSince1970 ?? 0
    }
    return values.values.filter { !hidden.contains($0.s("messageId")) }.sorted {
      if imported && epoch($0) != epoch($1) { return epoch($0) < epoch($1) }
      let orderA = $0["sourceOrigin"]["sourceOrder"].int ?? $0["seq"].int ?? 0
      let orderB = $1["sourceOrigin"]["sourceOrder"].int ?? $1["seq"].int ?? 0
      if imported && orderA != orderB { return orderA < orderB }
      return ($0["seq"].int ?? 0) < ($1["seq"].int ?? 0)
    }
  }
  public static func integer(_ number: Int) -> JSON { .integer(Int64(number)) }
}
