#if os(iOS)
import SwiftUI
import ImageIO
import ZzdCore

struct ParityStepsPhotos: View {
 @EnvironmentObject var model: AppModel
 @EnvironmentObject var router: ParityRouter
 let date: String
 var chooseOnOpen = false
 @State private var draft: UploadDraft?
 @State private var record: JSON = .null
 @State private var proof: String?
 @State private var busy = false
 @State private var picking = false
 @State private var phase: HomeworkUploadPhase?
 @State private var error = ""

 private var batch: UploadDraft? { draft.flatMap { !$0.archived && !$0.files.isEmpty ? $0 : nil } }
 private var qualified: Bool { record.yes("qualified") }
 private var frozen: Bool { batch?.stepProofID != nil || batch?.submissionId != nil || phase != nil }
 private var chosen: String? {
  if frozen { return batch?.stepProofID }
  if qualified { return "" }
  return proof ?? (batch?.files.count == 1 ? batch?.files.first?.id : nil)
 }

 var body: some View {
  OaPage(title: batch == nil ? "万步及锻炼" : "上传照片", background: Oa.cream, actions: { EmptyView() }) {
   ScrollView {
    VStack(alignment: .leading, spacing: 16) {
     Text(date).font(.system(size: 15)).foregroundStyle(Oa.sub)
     if let batch { selection(batch) } else { history }
     if let phase { Text(phase.label).font(.system(size: 14)).foregroundStyle(Oa.sub) }
     if busy { ProgressView() }
     OaError(error: error) { Task { await reload() } }
    }.padding(16)
   }
  }.safeAreaInset(edge: .bottom) {
   VStack {
    if let batch {
     OaButton(phase == .failed ? "重试保存" : "保存照片", solid: true, ink: Oa.ink,
       enabled: !busy && phase != .uploading && phase != .awaitingArchive && (chosen != nil || frozen)) { save(batch) }
     if !frozen && !busy { Button("清除所选照片") { clear(batch) }.frame(minHeight: 44) }
    } else {
     OaButton(qualified ? "补充照片" : "上传照片", solid: true, ink: Oa.ink,
       enabled: !busy && draft != nil && record != .null) { picking = true }
    }
   }.padding(.horizontal, 16).padding(.vertical, 8).background(Oa.cream)
  }.sheet(isPresented: $picking) {
   NativePhotoPicker(limit: 5, filter: .images, kind: "照片") { urls in
    picking = false
    if !urls.isEmpty { Task { await prepare(urls) } }
   }
  }.task(id: date) {
   guard !model.isDemo else { return }
   await reload()
   if chooseOnOpen && batch == nil && record != .null { picking = true }
   while !Task.isCancelled {
    do { try await Task.sleep(nanoseconds: 3_000_000_000) } catch { return }
    if !busy && !picking { await reload() }
   }
  }
 }

 private func selection(_ batch: UploadDraft) -> some View {
  OaCard {
   Text("已选 \(batch.files.count)/5 张").font(.system(size: 20, weight: .semibold))
   if !frozen { Text(qualified ? "已达标，补充照片无需重新核验" : "请选择一张作为步数凭证")
    .font(.system(size: 14)).foregroundStyle(Oa.sub) }
   ForEach(batch.files) { file in
    let selected = chosen == file.id
    Button { proof = file.id } label: {
     HStack(spacing: 12) {
      if !qualified || selected { Image(systemName: selected ? "largecircle.fill.circle" : "circle") }
      StepsPhotoThumbnail(id: file.id) { try? model.drafts.fileURL(file,draft:batch) }.frame(width: 62, height: 56)
      Text(selected ? "步数凭证" : "锻炼照片").font(.system(size: 16, weight: .medium))
      Spacer()
     }.padding(8).background(selected ? Oa.soft : Oa.paper, in: RoundedRectangle(cornerRadius: 9))
    }.buttonStyle(.plain).disabled(qualified || frozen || busy)
   }
  }
 }

 private var history: some View {
  VStack(alignment: .leading, spacing: 16) {
   OaCard {
    if qualified { Label("已达标", systemImage: "checkmark.circle.fill").foregroundStyle(Oa.ink).font(.system(size: 20, weight: .semibold)) }
    else { Text(record["verification"].s("status") == "failed" ? "未达标" : record["verification"].s("status").isEmpty ? "万步目标 10,000 步" : "待核验")
      .font(.system(size: 20, weight: .semibold)) }
    if let steps = record["steps"].int { Text("\(steps.formatted()) 步").font(.system(size: 32, weight: .bold)) }
   }
   OaCard(title: "当天照片") {
    let photos = record["items"].rows ?? []
    if photos.isEmpty && record != .null { Text("当天暂无照片").font(.system(size: 14)).foregroundStyle(Oa.sub) }
    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
     ForEach(photos, id: \.fingerprint) { asset in
      let label = asset.s("role") == "proof" ? "步数凭证" : "锻炼照片"
      Button { router.push(.media,"",label,asset.fingerprint) } label: {
       VStack(spacing: 0) {
        StepsPhotoThumbnail(id: asset.s("attachmentId"), temporary: true) {
         guard let owner = model.member?.memberId, let path = try? assetPath(asset) else { return nil }
         return try? await model.assets.download(asset:asset,path:path,owner:owner)
        }.frame(height: 82)
        Text(label).font(.system(size: 13)).foregroundStyle(.white).frame(maxWidth:.infinity).padding(.vertical,5).background(Oa.ink)
       }.clipShape(RoundedRectangle(cornerRadius: 8))
      }.buttonStyle(.plain)
     }
    }
    if qualified { Text("达标后补照片无需重新核验").font(.system(size: 14)).foregroundStyle(Oa.sub) }
   }
  }
 }

 private func reload() async {
  guard let owner = model.member?.memberId else { return }
  do {
   let saved = try model.drafts.loadOrCreate(owner: owner, date: date, type: "steps")
   draft = saved
   phase = await model.uploads.checkinPhases(for: [saved])[saved.id]
   record = try await model.read("/checkins/steps/photos", query: ["date": date])
  } catch is CancellationError {} catch { self.error = error.localizedDescription }
 }

 private func prepare(_ urls: [URL]) async {
  defer { urls.forEach(cleanPickedFile) }
  guard var next = draft, urls.count <= 5, !busy else { return }
  busy = true; error = ""; proof = nil
  defer { busy = false }
  do {
   if next.archived { next = try model.drafts.clear(next) }
   guard urls.count <= 5 - next.files.count else { throw ClientError.notReady("一次最多上传5张照片") }
   for url in urls {
    try Task.checkCancellation()
    let prepared = try await MediaPreparation.prepare(url, homeworkType: "steps")
    defer { if prepared.temporary { try? FileManager.default.removeItem(at: prepared.url) } }
    guard prepared.mime.hasPrefix("image/") else { throw ClientError.notReady("请选择照片") }
    let store = model.drafts, current = next
    next = try await Task.detached(priority: .userInitiated) {
     try store.add(source: prepared.url, name: prepared.name, contentType: prepared.mime, to: current, homeworkPrepared: true)
    }.value
    draft = next
   }
  } catch is CancellationError {} catch { self.error = error.localizedDescription }
 }

 private func save(_ batch: UploadDraft) {
  Task {
   busy=true; error=""
   defer { busy=false }
   do {
    var saved=batch
    if !frozen {
     guard let chosen else { return }
     saved.stepProofID=chosen
     try model.drafts.save(saved)
     draft=saved
    }
    try await model.uploads.enqueue(saved)
    phase = .uploading
   } catch { self.error=error.localizedDescription }
  }
 }

 private func clear(_ batch: UploadDraft) {
  do { draft=try model.drafts.clear(batch); proof=nil }
  catch { self.error=error.localizedDescription }
 }
}

private struct StepsPhotoThumbnail: View {
 let id: String
 var temporary = false
 let fetch: () async -> URL?
 @State private var image: UIImage?

 var body: some View {
  GeometryReader { size in
   ZStack {
    Oa.soft
    if let image { Image(uiImage: image).resizable().scaledToFill() }
    else { Image(systemName: "photo").foregroundStyle(Oa.sub) }
   }.frame(width: size.size.width, height: size.size.height).clipped()
  }.accessibilityHidden(true).task(id:id) {
   guard let url=await fetch() else { return }
   defer { if temporary { try? FileManager.default.removeItem(at:url.deletingLastPathComponent()) } }
   image=await Task.detached {
    let options=[kCGImageSourceCreateThumbnailFromImageAlways:true,kCGImageSourceCreateThumbnailWithTransform:true,kCGImageSourceThumbnailMaxPixelSize:380] as CFDictionary
    guard let source=CGImageSourceCreateWithURL(url as CFURL,nil),let frame=CGImageSourceCreateThumbnailAtIndex(source,0,options) else { return nil as UIImage? }
    return UIImage(cgImage:frame)
   }.value
  }
 }
}
#endif
