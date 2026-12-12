#if os(iOS)
import SwiftUI
import ZzdCore
import AVKit
import ImageIO
struct HomeworkOriginal:View {
 @EnvironmentObject private var model:AppModel
 @Environment(\.scenePhase) private var phase
 let asset:JSON
 var seekMillis:Int? = nil
 @State private var url:URL?
 @State private var picture:UIImage?
 @State private var player:AVPlayer?
 @State private var loading=false
 @State private var error=""
 @State private var expanded=false
 @State private var retry=0
 private var mime:String{asset.s("contentType")}
 var body:some View {
  VStack(alignment:.leading,spacing:12){
   HStack{Label("原作业",systemImage:"doc.richtext").font(.system(size:17,weight:.semibold));Spacer();if let url{ShareLink(item:url){Label("保存",systemImage:"square.and.arrow.down").font(.system(size:14))}}}.foregroundStyle(Oa.ink)
   if let picture {Button{expanded=true}label:{Image(uiImage:picture).resizable().scaledToFit().frame(maxWidth:.infinity,maxHeight:180).clipShape(RoundedRectangle(cornerRadius:12))}.buttonStyle(.plain).accessibilityLabel("放大原作业")}
   else if let player {VideoPlayer(player:player).frame(height:mime.hasPrefix("audio/") ? 100 : 180).clipShape(RoundedRectangle(cornerRadius:12));Button("全屏查看"){expanded=true}.frame(minHeight:44)}
   else if let url {FileQuickLook(url:url).frame(height:260);Button("打开原件"){expanded=true}.frame(minHeight:44)}
   else if loading {ProgressView("正在读取原作业…").frame(maxWidth:.infinity,minHeight:130)}
   else if mime.hasPrefix("video/") || mime.hasPrefix("audio/") {
    Button{Task{await load(play:true)}}label:{ZStack{RoundedRectangle(cornerRadius:12).fill(Oa.ink.opacity(0.08));if asset.yes("previewAvailable"){VerifiedThumbnail(asset:asset).clipShape(RoundedRectangle(cornerRadius:12))};Label(mime.hasPrefix("video/") ? "播放视频" : "播放录音",systemImage:"play.circle.fill").font(.system(size:20,weight:.semibold)).padding(12).background(.regularMaterial,in:Capsule())}.frame(height:mime.hasPrefix("audio/") ? 100 : 180)}.buttonStyle(.plain)
   }
   if !error.isEmpty{Text(error).font(.system(size:14)).foregroundStyle(.red);Button("重新读取原件"){retry += 1;Task{await load(play:false)}}.frame(minHeight:44)}
   DisclosureGroup("文件信息"){Text(asset.s("originalName","附件")).font(.system(size:14)).textSelection(.enabled);Text(asset["byteSize"].int.map{ByteCountFormatter.string(fromByteCount:Int64($0),countStyle:.file)} ?? "大小待确认").font(.system(size:13))}
  }.padding(16).background(.white,in:RoundedRectangle(cornerRadius:18))
  .task(id:asset.s("attachmentId")){if !mime.hasPrefix("video/") && !mime.hasPrefix("audio/"){await load(play:false)}}
  .onChange(of:seekMillis){_,value in if let value{Task{if player==nil{await load(play:false)};await player?.seek(to:CMTime(value:Int64(value),timescale:1000),toleranceBefore:.zero,toleranceAfter:.zero);player?.play()}}}
  .onChange(of:phase){_,value in if value != .active{player?.pause()}}
  .sheet(isPresented:$expanded){NavigationStack{Group{if let player{VideoPlayer(player:player)}else if let url{FileQuickLook(url:url)}}.navigationTitle("原作业").navigationBarTitleDisplayMode(.inline).toolbar{ToolbarItem(placement:.confirmationAction){Button("关闭"){expanded=false}}}}}
  .onDisappear{player?.pause()}
  .onChange(of:asset.s("attachmentId")){_,_ in cleanup()}
  .onDisappear{if !expanded{cleanup()}}
 }
 private func cleanup(){
  if let player {
   player.pause()
   self.player = nil
   try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
  }
  picture=nil
  if let url{try? FileManager.default.removeItem(at:url.deletingLastPathComponent())}
  url=nil
 }
 @MainActor private func load(play:Bool)async{
  guard !loading,url==nil,let owner=model.member?.memberId else{return};loading=true;error="";defer{loading=false}
  do{
   let local=try await model.assets.download(asset:asset,path:try assetPath(asset),owner:owner)
   let playable = mime.hasPrefix("video/") || mime.hasPrefix("audio/")
   do {
    try Task.checkCancellation()
    if playable {
     let session = AVAudioSession.sharedInstance()
     try session.setCategory(.playback, mode: mime.hasPrefix("video/") ? .moviePlayback : .default)
     try session.setActive(true)
    }
   } catch {
    try? FileManager.default.removeItem(at:local.deletingLastPathComponent())
    throw error
   }
   url=local
   if mime.hasPrefix("image/") {if let source=CGImageSourceCreateWithURL(local as CFURL,nil),let image=CGImageSourceCreateThumbnailAtIndex(source,0,[kCGImageSourceCreateThumbnailFromImageAlways:true,kCGImageSourceThumbnailMaxPixelSize:1800,kCGImageSourceCreateThumbnailWithTransform:true] as CFDictionary){picture=UIImage(cgImage:image)}else{error="图片暂不能直接预览，可打开原件查看。"}}
   else if playable {player=AVPlayer(url:local);if play{player?.play()}}
  }catch is CancellationError{}catch{self.error=error.localizedDescription}
 }
}
#endif
