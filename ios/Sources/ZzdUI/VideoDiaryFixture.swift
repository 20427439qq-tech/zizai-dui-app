#if DEBUG && os(iOS)
import SwiftUI
import CryptoKit
import ZzdCore
private actor VideoDiaryTransport:HTTPTransport {
 let fallback=SyntheticUITransport()
 func send(_ request:URLRequest,file:URL?)async throws->(Data,HTTPURLResponse){
  if request.url?.path == "/api/v1/attachments/video-source/download-ticket" {
   let ticket = JSON.body([
    "downloadUrl": "https://goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com/synthetic-only/video-source",
   ])
   return (try JSONEncoder().encode(ticket), HTTPURLResponse(url: request.url!, statusCode: 200, httpVersion: nil, headerFields: nil)!)
  }
  if request.url?.path=="/api/v1/assignments/synthetic-video" {
   let raw="嗯，今天我们去工厂，去工厂看了3个样品。大概下周再确认，不是已经决定采购。"
   var asset = JSON.body(["attachmentId": "video-source", "originalName": "合成日记.mp4", "assetKind": "source_video", "contentType": "video/mp4"])
   if let path = ProcessInfo.processInfo.environment["ZZD_VIDEO_TEST_FILE"] {
    let clip = try Data(contentsOf: URL(fileURLWithPath: path))
    await SyntheticBytesStore.shared.set("video-source", clip)
    let sha = SHA256.hash(data: clip).map { String(format: "%02x", $0) }.joined()
    asset = asset.adding(["sha256": .string(sha), "byteSize": .integer(Int64(clip.count))])
   }
   let value=JSON.body(["assignmentId":"synthetic-video","memberId":"synthetic-owner","name":"合成测试队友","studentNo":"01","assignmentDate":"2026-10-22","assignmentType":"video_diary","submittedAt":"2026-10-22T00:00:00Z","timeliness":"on_time"]).adding(["attachments":.array([asset]),"processing":.object(["items":.array([.body(["sourceAttachmentId":"video-source","status":"done","text":raw,"rawText":raw,"editedText":"今天我们去工厂看了3个样品。\n\n大概下周再确认，不是已经决定采购。","editionStatus":"done"]).adding(["editionUncertain":.array([])])])])])
   return(try JSONEncoder().encode(value),HTTPURLResponse(url:request.url!,statusCode:200,httpVersion:nil,headerFields:nil)!)
  }
  return try await fallback.send(request,file:file)
 }
}
struct VideoDiaryFixture:View {
 @StateObject private var model=AppModel(api:APIClient(transport:VideoDiaryTransport(),vault:EmptyVault()),downloader:SyntheticAssetDownloader())
 @StateObject private var router=ParityRouter()
 var body:some View{Group{if model.restoring{ProgressView("正在准备合成界面")}else{ParityAssignmentPage(id:"synthetic-video").environmentObject(model).environmentObject(router)}}.task{await model.restore()}}
}
#endif
