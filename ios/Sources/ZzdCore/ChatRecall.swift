import Foundation
public enum ChatRecall{
 public static func canRecall(_ row:JSON,now:Date=Date())->Bool{
  guard row.yes("canRecall"),row.s("recalledAt").isEmpty else{return false}
  let parser=ISO8601DateFormatter();parser.formatOptions=[.withInternetDateTime,.withFractionalSeconds]
  var end=parser.date(from:row.s("recallDeadline"));if end==nil{parser.formatOptions=[.withInternetDateTime];end=parser.date(from:row.s("recallDeadline"))}
  return end.map{now<$0} ?? false
 }

 public static func apply(_ rows:[JSON],updates:[JSON])->[JSON]{
  let recalled=Dictionary(updates.map{($0.s("messageId"),$0.s("recalledAt"))},uniquingKeysWith:{_,new in new})
  return rows.map{row in
   if let at=recalled[row.s("messageId")]{return row.adding(["recalledAt":.string(at),"canRecall":.bool(false),"text":.string(row.s("senderName")+"撤回了一条消息"),"attachments":.array([]),"mentions":.array([]),"sources":.array([]),"reply":.null,"forward":.null,"markdown":.null,"assignmentSubmission":.null,"financeExpense":.null,"homeworkLeave":.null,"travelRequest":.null,"releaseNotice":.null,"readCount":.null])}
   if recalled[row["reply"].s("messageId")] != nil{return row.adding(["reply":row["reply"].adding(["text":.string("原消息已撤回"),"attachmentNames":.array([])])])}
   return row
  }
 }
}
