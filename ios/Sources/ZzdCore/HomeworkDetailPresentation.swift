import Foundation
public enum HomeworkDetailPresentation {
 public static func processing(for asset:JSON,originals:[JSON],items:[JSON])->JSON {
  let id=asset.s("attachmentId"),name=asset.s("originalName")
  if !id.isEmpty,let exact=items.first(where:{$0.s("sourceAttachmentId")==id}){return exact}
  guard !name.isEmpty,originals.filter({$0.s("originalName")==name}).count==1 else{return .null}
  let matches=items.filter{$0.s("sourceAttachmentId").isEmpty && $0.s("sourceName")==name}
  return matches.count==1 ? matches[0] : .null
 }
 public static func segmentStart(_ segment:JSON)->Int? {
  guard let start=segment["startMillis"].int,let end=segment["endMillis"].int,start>=0,end>start else{return nil};return start
 }
}
