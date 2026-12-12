import Foundation
/// Only chat presentation changes. Calendar boundaries use the same zone as existing chat timestamps.
public func chatTime(_ raw:String?,now:Date=Date(),zoneID:String="Asia/Shanghai")->String {
 guard let raw,let zone=TimeZone(identifier:zoneID) else{return "待确认"}
 let parser=ISO8601DateFormatter();parser.formatOptions=[.withInternetDateTime,.withFractionalSeconds]
 let date:Date?
 if let d=parser.date(from:raw){date=d}else{parser.formatOptions=[.withInternetDateTime];date=parser.date(from:raw)}
 guard let date else{return "待确认"}
 var calendar=Calendar(identifier:.gregorian);calendar.timeZone=zone
 guard let days=calendar.dateComponents([.day],from:calendar.startOfDay(for:date),to:calendar.startOfDay(for:now)).day else{return "待确认"}
 let formatter=DateFormatter();formatter.locale=Locale(identifier:"zh_CN");formatter.timeZone=zone;formatter.dateFormat="HH:mm"
 let time=formatter.string(from:date)
 switch days {
 case 0:return time
 case 1:return "昨天 "+time
 case 2...6:let weekday=calendar.component(.weekday,from:date);return "星期"+["日","一","二","三","四","五","六"][weekday-1]+" "+time
 default:formatter.dateFormat="M月d日 HH:mm";return formatter.string(from:date)
 }
}
