#if DEBUG && os(iOS)
import SwiftUI
import ZzdCore
private actor DailyNoteTransport:HTTPTransport {
 let fallback=SyntheticUITransport()
 var content=DailyNote(priorities:[DailyPriority(what:"核对三份记录",why:"先核对再承诺")],result:"完成了今天的核对",learning:"先看证据，再作决定",nextStep:"联系仓库",notes:"PRIVATE_ONLY_DO_NOT_PUBLISH")
 var revision=1
 func send(_ request:URLRequest,file:URL?)async throws->(Data,HTTPURLResponse){
  if request.url?.path=="/api/v1/daily-notes" {
   let body=(try? request.httpBody.map{try JSONDecoder().decode(JSON.self,from:$0)}) ?? .null
   if request.httpMethod=="PUT"{guard body["revision"].int==revision else{throw ClientError.invalidResponse};content=try body["content"].decode(DailyNote.self);revision+=1}
   let query=URLComponents(url:request.url!,resolvingAgainstBaseURL:false)?.queryItems?.first{$0.name=="date"}?.value
   let value:JSON = .object(["revision":.integer(Int64(revision)),"content":query=="2026-11-21" ? try content.json() : .null,"clock":.body(["localDate":"2026-11-21"])])
   return(try JSONEncoder().encode(value),HTTPURLResponse(url:request.url!,statusCode:200,httpVersion:nil,headerFields:nil)!)
  }
  return try await fallback.send(request,file:file)
 }
}
struct DailyNoteFixture:View {
 @StateObject private var model=AppModel(api:APIClient(transport:DailyNoteTransport(),vault:EmptyVault()),downloader:SyntheticAssetDownloader())
 @State private var renderResult=""
 var body:some View{Group{if model.restoring{ProgressView("正在准备合成界面")}else{DailyNotePage(date:"2026-11-21").environmentObject(model)}}.overlay(alignment:.top){if !renderResult.isEmpty{Text(renderResult).accessibilityIdentifier("dailyImageProof").padding(4).background(.white)}}.task{
  await model.restore()
  if ProcessInfo.processInfo.arguments.contains("--daily-render"){
   do{
    let note=DailyNote(result:String(repeating:"完成记录核对，逐项确认原始证据。\n",count:100),learning:String(repeating:"先核对再承诺，完整保留记录与反思。\n",count:100),notes:"PRIVATE_ONLY_DO_NOT_PUBLISH")
    try note.validate();let text=note.snapshotText(date:"2026-11-21",name:"合成队员",studentNo:"99")
    let pages=try DailyNoteImages.render(text:text,date:"2026-11-21",name:"合成队员",studentNo:"99")
    guard pages.count>1,!text.contains(note.notes),pages.allSatisfy({UIImage(contentsOfFile:$0.path)?.size==CGSize(width:1160,height:1560)})else{throw ClientError.invalidResponse}
    let folder=FileManager.default.urls(for:.cachesDirectory,in:.userDomainMask)[0].appendingPathComponent("daily-image-evidence")
    try FileManager.default.createDirectory(at:folder,withIntermediateDirectories:true)
    for (i,page) in pages.enumerated(){let target=folder.appendingPathComponent("page-\(i+1).jpg");try? FileManager.default.removeItem(at:target);try FileManager.default.copyItem(at:page,to:target)}
    try? FileManager.default.removeItem(at:pages[0].deletingLastPathComponent())
    renderResult="分页与隐私验证通过：\(pages.count)页"
   }catch{renderResult="快照失败："+error.localizedDescription}
  }
 }}
}
private enum AlbumSamples {
 static let activity="00000000-0000-0000-0000-000000000099"
 static var grid:Bool{ProcessInfo.processInfo.arguments.contains("--album-grid")}
 static var photos:[JSON]{(1...(grid ? 4:3)).map{n in SyntheticAsset.metadata.adding(["photoId":.string("00000000-0000-0000-0000-00000000000\(n)"),"originalName":.string("合成照片\(n).png"),"uploaderId":.string(n<4 ? "person-a":"person-b"),"uploaderName":.string(grid ? (n<4 ? "合成甲":"合成乙") : "合成队员\(n)"),"canDelete":.bool(true),"hasPreview":.bool(n != 1),"photoDate":.string("2026-11-21"),"uploadedAt":.string("2026-11-21T01:00:00Z")])}}
}
private actor AlbumTransport:HTTPTransport {
 let fallback=SyntheticUITransport()
 var previewAttempts=0
 func send(_ request:URLRequest,file:URL?)async throws->(Data,HTTPURLResponse){
  let url=request.url!,path=url.path;var status=200;let body:JSON
  if path.contains("/photos/") {
   previewAttempts+=1
   if AlbumSamples.grid && path.hasSuffix("/preview-ticket") && previewAttempts==1 {status=503;body = .body(["code":"PHOTO_PROCESSOR_BUSY","message":"合成繁忙"])}
   else {let id=path.split(separator:"/").dropLast().last!;body = .object(["downloadUrl":.string("https://goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com/synthetic-only/\(id)"),"byteSize":.integer(Int64(SyntheticAsset.bytes.count)),"sha256":.string(SyntheticAsset.sha),"contentType":.string("image/png")])}
  } else if AlbumSamples.grid && path.hasSuffix("/photos") {
   let q=Dictionary(uniqueKeysWithValues:URLComponents(url:url,resolvingAgainstBaseURL:false)!.queryItems?.map{($0.name,$0.value ?? "")} ?? [])
   let rows=AlbumSamples.photos.filter{q["uploaderId"]==nil || $0.s("uploaderId")==q["uploaderId"]}
   body = .object(["items":.array(q["uploaderId"]==nil ? rows:q["before"]==nil ? Array(rows.prefix(2)):Array(rows.dropFirst(2))),"nextCursor":q["uploaderId"] != nil && q["before"]==nil ? .string("fixture-next"):.null])
  } else if AlbumSamples.grid && path.hasSuffix("/activities/"+AlbumSamples.activity) {
   body = .body(["activityId":AlbumSamples.activity,"title":"合成个人相册","startDate":"2026-11-20","endDate":"2026-11-22"]).adding(["photoCount":.integer(4)])
  } else {return try await fallback.send(request,file:file)}
  return(try JSONEncoder().encode(body),HTTPURLResponse(url:url,statusCode:status,httpVersion:nil,headerFields:nil)!)
 }
}
struct AlbumFixture:View {
 @StateObject private var model=AppModel(api:APIClient(transport:AlbumTransport(),vault:EmptyVault()),downloader:SyntheticAssetDownloader())
 @StateObject private var router=ParityRouter()
 var body: some View {
  Group {
   if model.restoring {
    ProgressView()
   } else if AlbumSamples.grid {
    let route = router.path.last ?? PageRoute(.activityAlbum, AlbumSamples.activity)
    if route.kind == .activityUpload {
     ParityAlbumUploadPage(id: route.id, activity: route.json)
    } else {
     ParityActivityDetailPage(route: route)
    }
   } else {
    ParityPhotoPage(activity: AlbumSamples.activity, photo: AlbumSamples.photos[0].adding(["_albumItems":.array(AlbumSamples.photos)]))
   }
  }.environmentObject(model).environmentObject(router).task { await model.restore() }
 }
}
struct FinanceReceiptFixture: View {
 @StateObject private var model = AppModel(
  api: APIClient(transport: SyntheticUITransport(), vault: EmptyVault()),
  downloader: SyntheticAssetDownloader())
 @StateObject private var router = ParityRouter()

 var body: some View {
  Group {
   if let route = router.path.last {
    ParityMediaPage(route: route)
   } else if model.member != nil && !router.groupID.isEmpty {
    if ProcessInfo.processInfo.arguments.contains("--finance-contribution-album") {
     ParityFinanceForm(kind: "contribution")
    } else {
     ParityFinanceReceipt(initial: .body(["id": "synth-pending"]))
    }
   } else {
    ProgressView()
   }
  }.environmentObject(model).environmentObject(router).task {
   router.caps = .body(["assignmentGroupId": "synthetic-group"])
   await model.restore()
  }
 }
}
struct StepsPhotoFixture: View {
 @StateObject private var model=AppModel(api:APIClient(transport:SyntheticUITransport(),vault:EmptyVault()),downloader:SyntheticAssetDownloader())
 @StateObject private var router=ParityRouter()
 @State private var ready=false
 private let date="2026-11-30"
 var body: some View {
  Group {
   if ready { ParityStepsPhotos(date: date) } else { ProgressView() }
  }.environmentObject(model).environmentObject(router).task {
   await model.restore()
   guard let owner=model.member?.memberId else { return }
   do {
    let old=try model.drafts.loadOrCreate(owner:owner,date:date,type:"steps")
    var draft=try model.drafts.clear(old)
    let args=ProcessInfo.processInfo.arguments
    let count=args.contains("--steps-photo-history") ? 0 : args.contains("--steps-photo-single") ? 1 : 5
    let source=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString+".png")
    defer { try? FileManager.default.removeItem(at:source) }
    try SyntheticAsset.bytes.write(to:source)
    for i in 0..<count {
     draft=try model.drafts.add(source:source,name:"合成照片\(i).png",contentType:"image/png",to:draft,homeworkPrepared:true)
    }
    ready=true
   } catch { return }
  }
 }
}
#endif
