import Foundation
public enum FinanceContract {
 public static func incomeDescription(_ row:JSON)->String {
  if row.s("kind")=="sponsorship" {let content=row.s("content");return content.isEmpty ? "赞助":"赞助 · "+content}
  var names:[String]=[]
  for item in row["chargeItems"].rows ?? [] {let name=item.s("typeName");if !name.isEmpty && name != "待核" && !names.contains(name){names.append(name)}}
  let items=row["chargeItems"].rows ?? [];let overdue = !items.isEmpty && items.allSatisfy{$0.s("reason").contains("未按时") || $0.s("reason").contains("逾期")}
  return names.isEmpty ? "乐捐项目待核":names.joined(separator:"、")+(overdue ? "逾期乐捐":"乐捐")
 }
 public static func day(_ date:Date)->String{let f=DateFormatter();f.locale=Locale(identifier:"en_US_POSIX");f.timeZone=TimeZone(identifier:"Asia/Shanghai");f.dateFormat="yyyy-MM-dd";return f.string(from:date)}
 public static func cents(_ text:String)->Int? {
  let raw=text.trimmingCharacters(in:.whitespacesAndNewlines)
  guard raw.range(of:"^[0-9]+(?:\\.[0-9]{1,2})?$",options:.regularExpression) != nil,
        let value=Decimal(string:raw,locale:Locale(identifier:"en_US_POSIX")),value>0,value<=1000000 else{return nil}
  return NSDecimalNumber(decimal:value*100).intValue
 }
}

/// Locks the entire decision, including the opposite choice, until synchronization finishes.
public struct FinanceActionState {
 public private(set) var submitting=false
 public init() {}
 public mutating func begin()->Bool {guard !submitting else{return false};submitting=true;return true}
 public mutating func finish(){submitting=false}
}
