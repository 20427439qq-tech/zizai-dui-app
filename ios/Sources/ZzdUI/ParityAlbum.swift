#if os(iOS)
  import SwiftUI
  import ZzdCore
  import UniformTypeIdentifiers
  import PhotosUI
  import UIKit
  import ImageIO
  import AVKit

  func albumVideo(_ item: JSON) -> Bool { item.s("contentType").hasPrefix("video/") }

  struct AlbumThumbnail: View {
    let asset: JSON
    let activity: String
    var body: some View {
      VerifiedThumbnail(asset: asset, scope: "album", activity: activity)
        .overlay(alignment: .topTrailing) {
          if albumVideo(asset) {
            Image(systemName: "play.fill").font(.system(size: 13)).foregroundStyle(.white)
              .padding(6).background(.black.opacity(0.65), in: RoundedRectangle(cornerRadius: 4))
              .padding(5).accessibilityLabel("视频")
          }
        }
    }
  }

  struct ParityPhotoPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    let activity: String
    let photo: JSON
    @State private var items:[JSON]
    @State private var selectedID:String
    @State private var cursor:String?
    @State private var file:URL?
    @State private var picture:UIImage?
    @State private var player: AVPlayer?
    @State private var error=""
    @State private var confirm=false
    @State private var removing=false
    @State private var loading=false
    @State private var loadingMore=false
    @State private var expanded=false
    @State private var revision=0
    @State private var request=RequestIdentity()
    init(activity:String,photo:JSON){self.activity=activity;self.photo=photo;_items=State(initialValue:photo["_albumItems"].rows ?? [photo]);_selectedID=State(initialValue:photo.s("photoId"));_cursor=State(initialValue:photo["_albumCursor"].text)}
    private var index:Int{items.firstIndex{$0.s("photoId")==selectedID} ?? 0}
    private var current:JSON{items.indices.contains(index) ? items[index] : photo}
    var body:some View{
      OaPage(title:albumVideo(current) ? "活动视频" : "活动照片",actions:{EmptyView()}){
        VStack(spacing:8){
          VStack(alignment:.leading,spacing:4){Text(current.s("uploaderName")+"上传 · "+current.s("photoDate")).font(.system(size:16));Text("上传于 "+displayTime(current.s("uploadedAt"))).font(.system(size:13)).foregroundStyle(Oa.sub)}.frame(maxWidth:.infinity,alignment:.leading).padding(.horizontal,16)
          canvas(full:false).frame(maxWidth:.infinity,maxHeight:.infinity)
          thumbnails(full:false)
          VStack(alignment:.leading,spacing:6){
            Text(current.s("originalName")+" · "+(current["byteSize"].int.map{ByteCountFormatter.string(fromByteCount:Int64($0),countStyle:.file)} ?? "大小待确认")).font(.system(size:13)).foregroundStyle(Oa.sub).lineLimit(2)
            OaError(error:error){revision+=1}
            if let file{ShareLink(item:file){Text(albumVideo(current) ? "下载原视频" : "下载原图").frame(maxWidth:.infinity,minHeight:48).foregroundStyle(.white).background(Oa.blue,in:RoundedRectangle(cornerRadius:8))}.accessibilityIdentifier("albumDownload")}
            if current.yes("canDelete"){Button(albumVideo(current) ? "移除视频" : "移除照片",role:.destructive){confirm=true}.frame(minHeight:44).disabled(removing)}
          }.padding(.horizontal,16).padding(.bottom,8)
        }.accessibilityHidden(expanded)
      }.task(id:selectedID+"-\(revision)"){await load()}
       .fullScreenCover(isPresented:$expanded){VStack(spacing:8){HStack{Button("关闭大图"){expanded=false}.frame(minHeight:44);Spacer();Text("\(index+1) / \(items.count)").foregroundStyle(.white)}.padding(.horizontal,16);canvas(full:true).frame(maxWidth:.infinity,maxHeight:.infinity);thumbnails(full:true)}.background(.black).tint(.white)}
       .onDisappear{if !expanded{cleanup()}}
       .alert(albumVideo(current) ? "移除视频" : "移除照片",isPresented:$confirm){Button("取消",role:.cancel){};Button("移除",role:.destructive){Task{await remove()}}}message:{Text("移除后不再出现在活动相册中。")}
    }
    private func canvas(full:Bool)->some View{
      ZStack{
        (full ? Color.black : Color(hex:0xE5E9EE))
        if let player {
          VideoPlayer(player: player).id(selectedID)
        } else if albumVideo(current) {
          AlbumThumbnail(asset: current, activity: activity)
          if loading { ProgressView("正在读取视频").padding(8).background(.regularMaterial) }
        } else if let picture{
          if full{AlbumZoomImage(image:picture,identity:selectedID)}
          else{Image(uiImage:picture).resizable().scaledToFit().contentShape(Rectangle()).onTapGesture{expanded=true}.accessibilityLabel("点击放大当前照片").accessibilityIdentifier("albumLargeImage")}
        }else if loading{ProgressView().tint(full ? .white : Oa.blue)}else{Text("照片暂未显示，可重试读取原图").font(.system(size:14)).foregroundStyle(full ? .white : Oa.sub)}
        HStack{arrow(previous:true,full:full);Spacer();arrow(previous:false,full:full)}.padding(.horizontal,8)
      }.clipped().simultaneousGesture(DragGesture(minimumDistance:65).onEnded{v in if !full && abs(v.translation.width)>abs(v.translation.height)*1.5{move(v.translation.width>0 ? -1 : 1)}})
    }
    private func arrow(previous:Bool,full:Bool)->some View{
      Button{move(previous ? -1 : 1)}label:{Image(systemName:previous ? "chevron.left" : "chevron.right").font(.system(size:22,weight:.bold)).foregroundStyle(.white).frame(width:44,height:52).background(.black.opacity(0.5),in:RoundedRectangle(cornerRadius:10))}
        .disabled(loadingMore || removing || (previous ? index==0 : index==items.count-1 && cursor==nil)).opacity((previous ? index>0 : index<items.count-1 || cursor != nil) ? 1 : 0.25)
        .accessibilityLabel(previous ? "上一张照片" : "下一张照片").accessibilityIdentifier((full ? "albumFull" : "album")+(previous ? "Previous" : "Next"))
    }
    private func thumbnails(full:Bool)->some View{
      VStack(spacing:4){
        ScrollViewReader{reader in ScrollView(.horizontal){LazyHStack(spacing:8){ForEach(items,id:\.albumPhotoID){p in
          Button{select(p.s("photoId"))}label:{AlbumThumbnail(asset:p,activity:activity).frame(width:60,height:60).clipShape(RoundedRectangle(cornerRadius:5)).overlay(RoundedRectangle(cornerRadius:5).stroke(p.s("photoId")==selectedID ? Oa.blue : .clear,lineWidth:3))}.buttonStyle(.plain).id(p.s("photoId")).accessibilityLabel("查看缩略图："+p.s("originalName")).accessibilityIdentifier((full ? "albumFullThumb-" : "albumThumb-")+p.s("photoId"))
        };if cursor != nil{Button(loadingMore ? "读取中" : "更多照片"){Task{await more(advance:false)}}.font(.system(size:13)).disabled(loadingMore)}}.padding(.horizontal,12).padding(.vertical,4)}.onAppear{reader.scrollTo(selectedID,anchor:.center)}.onChange(of:selectedID){_,id in withAnimation{reader.scrollTo(id,anchor:.center)}}}
        Text("\(index+1) / \(items.count)"+(cursor == nil ? "" : " · 可继续加载")).font(.system(size:13)).foregroundStyle(expanded ? .white : Oa.sub).accessibilityIdentifier(full ? "albumFullCounter" : "albumCounter")
      }.frame(height:90)
    }
    private func cleanup(){
      player?.pause()
      player = nil
      if let file{try? FileManager.default.removeItem(at:file.deletingLastPathComponent())}
    }
    private func select(_ id:String){guard !removing,id != selectedID else{return};cleanup();file=nil;picture=nil;error="";selectedID=id}
    private func move(_ step:Int){let next=index+step;if items.indices.contains(next){select(items[next].s("photoId"))}else if step>0,cursor != nil{Task{await more(advance:true)}}}
    private func more(advance:Bool)async{
      guard !loadingMore,let cursor else{return};loadingMore=true;defer{loadingMore=false}
      let oldIndex=index
      do{var query=["includeVideo":"1","mine":photo.s("_albumMine","0"),"before":cursor];if !photo.s("_albumDate").isEmpty{query["date"]=photo.s("_albumDate")}
        let uploader=photo.s("_albumUploaderId");if !uploader.isEmpty{query=["includeVideo":"1","uploaderId":try safeID(uploader),"before":cursor]}
        let r=try await model.read("/activities/\(try safeID(activity))/photos",query:query);let fresh=try r["items"].requiredRows(idKey:"photoId");guard uploader.isEmpty || fresh.allSatisfy({$0.s("uploaderId")==uploader})else{throw ClientError.invalidResponse};var ids=Set(items.map{$0.s("photoId")});items+=fresh.filter{ids.insert($0.s("photoId")).inserted};self.cursor=r["nextCursor"].text
        if advance,items.indices.contains(oldIndex+1){select(items[oldIndex+1].s("photoId"))}
      }catch{self.error=error.localizedDescription}
    }
    private func load()async{
      guard let owner=model.member?.memberId else{return};let target=current;loading=true;error="";defer{if selectedID==target.s("photoId"){loading=false}}
      do{let path=try assetPath(target,scope:"album",activity:activity);let local=try await model.assets.download(asset:target,path:path,owner:owner)
        guard !Task.isCancelled,selectedID==target.s("photoId") else{try? FileManager.default.removeItem(at:local.deletingLastPathComponent());return}
        if albumVideo(target) {
          cleanup()
          file = local
          player = AVPlayer(url: local)
          return
        }
        guard let source=CGImageSourceCreateWithURL(local as CFURL,nil),let cg=CGImageSourceCreateThumbnailAtIndex(source,0,[kCGImageSourceCreateThumbnailFromImageAlways:true,kCGImageSourceThumbnailMaxPixelSize:4096,kCGImageSourceCreateThumbnailWithTransform:true] as CFDictionary)else{try? FileManager.default.removeItem(at:local.deletingLastPathComponent());throw ClientError.notReady("此照片暂不能预览，请重试")}
        cleanup();file=local;picture=UIImage(cgImage:cg)
      }catch is CancellationError{}catch{if selectedID==target.s("photoId"){self.error=error.localizedDescription}}
    }
    private func remove()async{
      guard !removing,current.yes("canDelete")else{return};removing=true;defer{removing=false};let target=current
      do{let path=try assetPath(target,scope:"album",activity:activity);_ = try await model.read(path,method:"DELETE",body:.body(["clientRequestId":request.key(for:path)]));router.back()}catch{self.error=error.localizedDescription}
    }
  }
  private extension JSON{var albumPhotoID:String{s("photoId")}}
  private struct AlbumZoomImage:UIViewRepresentable{
    let image:UIImage,identity:String
    func makeCoordinator()->Coordinator{Coordinator()}
    func makeUIView(context:Context)->UIScrollView{let view=AlbumZoomScroll();view.delegate=context.coordinator;view.minimumZoomScale=1;view.maximumZoomScale=5;view.showsHorizontalScrollIndicator=false;view.showsVerticalScrollIndicator=false;let tap=UITapGestureRecognizer(target:context.coordinator,action:#selector(Coordinator.doubleTap(_:)));tap.numberOfTapsRequired=2;view.addGestureRecognizer(tap);return view}
    func updateUIView(_ view:UIScrollView,context:Context){guard let view=view as? AlbumZoomScroll else{return};if view.identity != identity{view.setZoomScale(1,animated:false);view.identity=identity;view.picture.image=image;view.setNeedsLayout()}}
    final class Coordinator:NSObject,UIScrollViewDelegate{func viewForZooming(in scrollView:UIScrollView)->UIView?{(scrollView as? AlbumZoomScroll)?.picture};@objc func doubleTap(_ tap:UITapGestureRecognizer){guard let view=tap.view as? UIScrollView else{return};view.setZoomScale(view.zoomScale>1 ? 1 : 2.5,animated:true)}}
  }
  private final class AlbumZoomScroll:UIScrollView{
    let picture=UIImageView();var identity="";private var size=CGSize.zero
    override init(frame:CGRect){super.init(frame:frame);picture.contentMode = .scaleAspectFit;addSubview(picture)}
    required init?(coder:NSCoder){fatalError("init(coder:) has not been implemented")}
    override func layoutSubviews(){super.layoutSubviews();if size != bounds.size{size=bounds.size;setZoomScale(1,animated:false);picture.frame=CGRect(origin:.zero,size:bounds.size);contentSize=bounds.size}}
  }
  struct ParityAlbumUploadPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    let id: String
    var activity: JSON = .null
    @State private var draft: UploadDraft?
    @State private var fallback = ""
    @State private var dates: [String: String] = [:]
    @State private var photos = false
    @State private var error = ""
    @State private var stage = ""
    @State private var busy = false
    @State private var completed = 0
    @State private var task: Task<Void, Never>?
    var body: some View {
      OaPage(title: "上传照片或视频", actions: { EmptyView() }) {
        ScrollView {
          VStack(alignment: .leading, spacing: 14) {
            Text("上传原文件，不压缩").font(.system(size: 20, weight: .semibold))
            Text("优先使用照片拍摄日期。视频及缺少拍摄日期的照片使用下方日期，可逐项修改。").font(.system(size: 14)).foregroundStyle(Oa.sub)
            OaDateField(label: "默认归入", value: $fallback).disabled(busy)
            if completed > 0 { Text("已上传 \(completed) 项").foregroundStyle(Oa.blue) }
            ForEach(draft?.files ?? []) { f in
              OaCard {
                Text(f.name).font(.system(size: 15)).lineLimit(2)
                Text(ByteCountFormatter.string(fromByteCount: f.byteSize, countStyle: .file)).font(
                  .system(size: 13)
                ).foregroundStyle(Oa.sub)
                OaDateField(
                  label: "归组日期",
                  value: Binding(
                    get: { dates[f.id] ?? fallback },
                    set: {
                      dates[f.id] = $0
                      persistDates()
                    })
                ).disabled(busy || dates["locked-" + f.id] != nil)
                Button("移除") {
                  if let draft {
                    do {
                      self.draft = try model.drafts.remove(fileID: f.id, from: draft)
                      dates.removeValue(forKey: f.id)
                      persistDates()
                    } catch { self.error = error.localizedDescription }
                  }
                }.frame(minHeight: 44).disabled(busy)
              }
            }
            OaError(error: error)
            if !stage.isEmpty { Text(stage).font(.system(size: 14)) }
            OaButton("选择照片或视频（\(draft?.files.count ?? 0)/20）", enabled: !busy && draft != nil && (draft?.files.count ?? 0) < 20) { photos = true }
            OaButton(
              busy ? "正在上传" : error.isEmpty ? "上传 \(draft?.files.count ?? 0) 项" : "重试上传",
              solid: true, enabled: !busy && draft?.files.isEmpty == false
            ) { upload() }
            if busy {
              ProgressView()
              Text("请等待文件归档完成").font(.system(size: 13))
              OaButton("停止等待，保留文件") { task?.cancel() }
            }
          }.padding(16)
        }
      }.task { await restore() }.sheet(isPresented: $photos) {
        NativePhotoPicker(limit: max(1, 20 - (draft?.files.count ?? 0)), kind: "照片或视频") { urls in
          photos = false
          prepare(urls)
        }
      }.onDisappear { task?.cancel() }
    }
    private func restore() async {
      guard let owner = model.member?.memberId else { return }
      do {
        fallback = router.catalog.s("today")
        if fallback.isEmpty {
          router.catalog = try await model.read("/catalog")
          fallback = router.catalog.s("today")
        }
        if ParityContract.validDate(activity.s("startDate")),
          ParityContract.validDate(activity.s("endDate")) {
          fallback = min(max(fallback, activity.s("startDate")), activity.s("endDate"))
        }
        draft = try model.drafts.loadOrCreate(owner: owner, date: "album", type: id)
        if let title = draft?.title,
          let value = try? JSONDecoder().decode(JSON.self, from: Data(title.utf8)),
          case .object(let fields) = value
        {
          dates = fields.compactMapValues { $0.text }
        }
      } catch { self.error = error.localizedDescription }
    }
    private func persistDates() {
      guard var draft else { return }
      draft.title = JSON.object(dates.mapValues(JSON.string)).fingerprint
      do {
        try model.drafts.save(draft)
        self.draft = draft
      } catch { self.error = error.localizedDescription }
    }
    private func prepare(_ urls: [URL]) {
      guard !busy, let original = draft else {
        urls.forEach(cleanPickedFile)
        return
      }
      busy = true
      task = Task { @MainActor in
        defer {
          busy = false
          urls.forEach(cleanPickedFile)
        }
        do {
          var next = original
          for url in urls {
            try Task.checkCancellation()
            let type = try url.resourceValues(forKeys: [.contentTypeKey, .fileSizeKey])
            let ut = type.contentType ?? UTType(filenameExtension: url.pathExtension) ?? .data
            let videoMime = ["mp4": "video/mp4", "mov": "video/quicktime"][url.pathExtension.lowercased()]
            guard ut.conforms(to: .image) || videoMime != nil
            else { throw ClientError.notReady("请选择照片或 MP4、MOV 视频") }
            let limitMiB = videoMime == nil ? 50 : 512
            guard (type.fileSize ?? 0) > 0, (type.fileSize ?? 0) <= limitMiB * 1024 * 1024
            else { throw ClientError.notReady("单个文件最多 \(limitMiB) MiB") }
            // Copy the original bytes. Albums never use the chat image/video compressor.
            let old = Set(next.files.map(\.id))
            let store = model.drafts, snapshot = next
            let mime = videoMime ?? ut.preferredMIMEType ?? "application/octet-stream"
            let copy = Task.detached(priority: .userInitiated) {
              try store.add(source: url, name: url.lastPathComponent, contentType: mime, to: snapshot)
            }
            next = try await withTaskCancellationHandler {
              try await copy.value
            } onCancel: {
              copy.cancel()
            }
            if let f = next.files.first(where: { !old.contains($0.id) }) {
              let day = videoMime == nil ? originalPhotoDate(url, fallback: fallback) : fallback
              let start = activity.s("startDate"), end = activity.s("endDate")
              dates[f.id] = start.isEmpty || end.isEmpty || (start...end).contains(day) ? day : fallback
            }
            draft = next
            persistDates()
          }
          error = ""
        } catch is CancellationError { stage = "已停止，未完成的原图保留在本机" } catch {
          self.error = error.localizedDescription
        }
      }
    }
    private func upload() {
      guard !busy, let original = draft else { return }
      busy = true
      error = ""
      task = Task { @MainActor in
        defer { busy = false }
        do {
          let context = try await model.api.context(for: original.owner)
          var current = original
          for f in original.files {
            try Task.checkCancellation()
            try await model.api.requireContext(context)
            guard let date = dates[f.id], ParityContract.validDate(date) else {
              throw ClientError.notReady("请核对归组日期")
            }
            dates["locked-" + f.id] = date
            persistDates()
            current = draft ?? current
            _ = try await model.assets.upload(
              file: f, url: model.drafts.fileURL(f, draft: current),
              scope: "/activities/\(try safeID(id))/photos", owner: current.owner, photoDate: date
            ) { s in Task { @MainActor in stage = s } }
            current = try model.drafts.remove(fileID: f.id, from: current)
            dates.removeValue(forKey: f.id)
            draft = current
            persistDates()
            current = draft ?? current
            completed += 1
          }
          stage = "文件已全部归档"
          error = ""
        } catch is CancellationError { stage = "已停止等待，未完成的原图保留，可重试。" } catch {
          self.error = error.localizedDescription + "，未完成的原图已保留，可重试。"
        }
      }
    }
  }
#endif
