#if DEBUG && os(iOS)
import SwiftUI
import ZzdCore
private actor HomeworkDetailTransport:HTTPTransport {
 let fallback=SyntheticUITransport()
 func send(_ request:URLRequest,file:URL?)async throws->(Data,HTTPURLResponse){
  if request.url?.path=="/api/v1/assignments/detail-fixture" {
   let assets=["00000000-0000-0000-0000-0000000000a1","00000000-0000-0000-0000-0000000000a2"].map{SyntheticAsset.metadata.adding(["attachmentId":.string($0),"assetKind":.string("source_image"),"originalName":.string("相同文件名.png")])}
   let items=assets.enumerated().map{index,asset in JSON.body(["sourceAttachmentId":asset.s("attachmentId"),"sourceName":"相同文件名.png","status":"done","text":index==0 ? "第一份解析文字\n"+String(repeating:"这是真实布局的合成验收文字，不对应正式作业。\n",count:24) : "第二份解析文字，仅属于第二份附件。","editedText":"","kind":"ocr"]).adding(["fields":.body(["observedDate":"2026-11-25"])])}
   let value=JSON.body(["assignmentId":"detail-fixture","memberId":"synthetic-ui-member","name":"合成队员","studentNo":"01","assignmentDate":"2026-11-25","assignmentType":"work_plan","submittedAt":"2026-11-25T14:01:00Z","timeliness":"late"]).adding(["attachments":.array(assets),"processing":.object(["items":.array(items)])])
   return(try JSONEncoder().encode(value),HTTPURLResponse(url:request.url!,statusCode:200,httpVersion:nil,headerFields:nil)!)
  }
  return try await fallback.send(request,file:file)
 }
}
struct HomeworkDetailFixture:View {
 @StateObject private var model=AppModel(api:APIClient(transport:HomeworkDetailTransport(),vault:EmptyVault()),downloader:SyntheticAssetDownloader())
 @StateObject private var router=ParityRouter()
 private var review:JSON{.object(["sources":.array(["00000000-0000-0000-0000-0000000000a1","00000000-0000-0000-0000-0000000000a2"].map{JSON.body(["attachmentId":$0,"sourceSha":String(repeating:"a",count:64),"expectedUpdatedAt":"2026-11-25T14:02:00Z","status":ProcessInfo.processInfo.arguments.contains("--detail-failed") ? "failed":"pending","reason":ProcessInfo.processInfo.arguments.contains("--detail-failed") ? "图片日期为2026-11-21，应为2026-11-25":"日期识别仍待确认，请结合原件核对。"]).adding(["canReview":.bool(!ProcessInfo.processInfo.arguments.contains("--detail-readonly"))])})])}
 var body:some View{Group{if model.restoring{ProgressView()}else{ParityAssignmentPage(id:"detail-fixture",review:review).environmentObject(model).environmentObject(router)}}.task{await model.restore()}}
}
#endif
