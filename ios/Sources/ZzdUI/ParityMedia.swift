#if os(iOS)
  import SwiftUI
  import UIKit
  import AVFoundation
  import AVKit
  import QuickLook
  import ImageIO
  import UniformTypeIdentifiers
  import ZzdCore

  struct LocalPreview: Identifiable {
    let id = UUID()
    let url: URL
  }
  struct FileQuickLook: UIViewControllerRepresentable {
    let url: URL
    func makeCoordinator() -> Coordinator { Coordinator(url) }
    func makeUIViewController(context: Context) -> QLPreviewController {
      let c = QLPreviewController()
      c.dataSource = context.coordinator
      return c
    }
    func updateUIViewController(_ c: QLPreviewController, context: Context) {}
    final class Coordinator: NSObject, QLPreviewControllerDataSource {
      let url: URL
      init(_ url: URL) { self.url = url }
      func numberOfPreviewItems(in controller: QLPreviewController) -> Int { 1 }
      func previewController(_ controller: QLPreviewController, previewItemAt index: Int)
        -> any QLPreviewItem
      { url as NSURL }
    }
  }
  private struct ChatDocumentOpenMenu: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> Presenter { Presenter(url: url) }
    func updateUIViewController(_ presenter: Presenter, context: Context) {}

    final class Presenter: UIViewController {
      private let document: UIDocumentInteractionController
      private var attempted = false

      init(url: URL) {
        document = UIDocumentInteractionController(url: url)
        super.init(nibName: nil, bundle: nil)
      }

      required init?(coder: NSCoder) { return nil }

      override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        guard !attempted, view.window != nil else { return }
        attempted = true
        let anchor = CGRect(x: view.bounds.midX, y: view.bounds.midY, width: 1, height: 1)
        document.presentOpenInMenu(from: anchor, in: view, animated: true)
      }
    }
  }
  struct LocalPreviewSheet: View {
    let url: URL
    var body: some View {
      NavigationStack {
        FileQuickLook(url: url).navigationTitle("预览").navigationBarTitleDisplayMode(.inline).toolbar
        { ShareLink(item: url) { Label("保存文件", systemImage: "square.and.arrow.up") } }
      }.onDisappear { try? FileManager.default.removeItem(at: url.deletingLastPathComponent()) }
    }
  }
  func assetPath(_ asset: JSON, scope: String = "archive", activity: String = "") throws -> String {
    if scope == "cover" { return "/activities/covers/" + (try safeID(asset.s("coverId"))) }
    if scope == "album" {
      return "/activities/" + (try safeID(activity)) + "/photos/" + (try safeID(asset.s("photoId")))
    }
    let id = asset.s("attachmentId", asset.s("id"))
    return (scope == "chat" ? "/social" : "") + "/attachments/" + (try safeID(id))
  }
  struct VerifiedThumbnail: View {
    @EnvironmentObject var model: AppModel
    let asset: JSON
    var scope = "chat"
    var activity = ""
    var fit = false
    @State private var picture: UIImage?
    @State private var error = ""
    @State private var retry = 0
    var body: some View {
      GeometryReader { g in
        ZStack {
          Color(hex: 0xE5E9EE)
          if let picture {
            Image(uiImage: picture).resizable().aspectRatio(contentMode: fit ? .fit : .fill).frame(
              width: g.size.width, height: g.size.height)
          } else if !error.isEmpty {
            Button("重新加载") { retry += 1 }.font(.system(size: 13))
          } else {
            ProgressView()
          }
        }.frame(width: g.size.width, height: g.size.height).clipped()
      }.task(id: asset.fingerprint + String(retry)) {
        guard let owner = model.member?.memberId else { return }
        error = ""
        do {
          let p = try assetPath(asset, scope: scope, activity: activity)
          let url = try await model.assets.download(
            asset: asset, path: p, owner: owner, preview: true)
          defer { try? FileManager.default.removeItem(at: url.deletingLastPathComponent()) }
          try Task.checkCancellation()
          guard let image = UIImage(contentsOfFile: url.path) else { throw ClientError.notReady("缩略图暂未显示，请重新加载") }
          picture = image
          error = ""
        } catch is CancellationError {} catch { self.error = error.localizedDescription }
      }.accessibilityLabel(scope == "cover" ? "活动封面" : "媒体缩略图")
    }
  }
  struct ParityMediaPage: View {
    @EnvironmentObject var model: AppModel
    let route: PageRoute
    var close: (() -> Void)? = nil
    @State private var local: URL?
    @State private var error = ""
    @State private var attempt = 0
    private var opensInApp: Bool {
      route.json.s("_scope") == "chat" && route.json.yes("_openDocumentInApp")
    }
    var body: some View {
      OaPage(
        title: route.title.isEmpty ? "原文件" : route.title,
        backAction: close,
        actions: {
          if let local {
            ShareLink(item: local) {
              Text(opensInApp ? "用 App 打开" : "保存文件").font(.system(size: 16))
            }
          }
        }
      ) {
        VStack {
          if let local {
            FileQuickLook(url: local).background {
              if opensInApp { ChatDocumentOpenMenu(url: local).id(local) }
            }
          } else {
            ProgressView(opensInApp ? "正在打开文档…" : "正在读取原文件…")
            OaError(error: error) { attempt += 1 }
          }
        }.frame(maxWidth: .infinity, maxHeight: .infinity)
      }.task(id: attempt) {
        guard let owner = model.member?.memberId else { return }
        do {
          let asset = route.json
          let scope = asset.s("_scope", "archive")
          let p = try assetPath(asset, scope: scope, activity: asset.s("_activity"))
          let url = try await model.assets.download(asset: asset, path: p, owner: owner)
          guard !Task.isCancelled, model.member?.memberId == owner else {
            try? FileManager.default.removeItem(at: url.deletingLastPathComponent())
            return
          }
          local = url
          error = ""
        } catch is CancellationError {} catch { self.error = error.localizedDescription }
      }.onDisappear {
        if let local { try? FileManager.default.removeItem(at: local.deletingLastPathComponent()) }
      }
    }
  }
  struct MediaAssetRow: View {
    @EnvironmentObject var router: ParityRouter
    let asset: JSON
    var scope = "archive"
    var activity = ""
    var openDocumentInApp = false
    var body: some View {
      Button {
        let a = asset.adding([
          "_scope": .string(scope), "_activity": .string(activity),
          "_openDocumentInApp": .bool(openDocumentInApp),
        ])
        router.push(.media, "", asset.s("originalName", "原文件"), a.fingerprint)
      } label: {
        HStack(spacing: 10) {
          if asset.yes("previewAvailable") || asset.yes("hasPreview") {
            VerifiedThumbnail(asset: asset, scope: scope, activity: activity).frame(
              width: 74, height: 74)
          } else {
            Image(
              systemName: asset.s("contentType").hasPrefix("video/")
                ? "play.rectangle"
                : asset.s("contentType").hasPrefix("audio/") ? "waveform" : "doc.text"
            ).font(.system(size: 30)).foregroundStyle(Oa.blue).frame(width: 56, height: 64)
          }
          VStack(alignment: .leading, spacing: 6) {
            Text(asset.s("originalName", "附件")).font(.system(size: 16)).lineLimit(3)
            Text(
              asset["byteSize"].int.map {
                ByteCountFormatter.string(fromByteCount: Int64($0), countStyle: .file)
              } ?? "大小待确认"
            ).font(.system(size: 13)).foregroundStyle(Oa.sub)
            if let duration = asset["durationMillis"].int, duration > 0 {
              Text(String(format: "%02d:%02d", duration / 60000, duration / 1000 % 60)).font(
                .system(size: 13))
            }
          }
          Spacer()
          Image(systemName: "chevron.right").font(.system(size: 13)).foregroundStyle(Oa.sub)
        }.padding(8)
      }.buttonStyle(.plain)
    }
  }
  struct CameraCapture: UIViewControllerRepresentable {
    var video = false
    var completion: (URL?) -> Void
    func makeCoordinator() -> Coordinator { Coordinator(self) }
    func makeUIViewController(context: Context) -> UIImagePickerController {
      let c = UIImagePickerController()
      c.sourceType =
        UIImagePickerController.isSourceTypeAvailable(.camera) ? .camera : .photoLibrary
      c.mediaTypes = [video ? UTType.movie.identifier : UTType.image.identifier]
      if video { c.videoQuality = .typeHigh }
      c.delegate = context.coordinator
      return c
    }
    func updateUIViewController(_ c: UIImagePickerController, context: Context) {}
    final class Coordinator: NSObject, UINavigationControllerDelegate,
      UIImagePickerControllerDelegate
    {
      let parent: CameraCapture
      init(_ parent: CameraCapture) { self.parent = parent }
      func imagePickerControllerDidCancel(_ picker: UIImagePickerController) {
        parent.completion(nil)
      }
      func imagePickerController(
        _ picker: UIImagePickerController,
        didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]
      ) {
        if let url = info[.mediaURL] as? URL {
          parent.completion(url)
        } else if let image = info[.originalImage] as? UIImage,
          let data = image.jpegData(compressionQuality: 0.95)
        {
          let url = FileManager.default.temporaryDirectory.appendingPathComponent(
            "拍照-" + UUID().uuidString + ".jpg")
          do {
            try data.write(to: url, options: .completeFileProtection)
            parent.completion(url)
          } catch { parent.completion(nil) }
        } else {
          parent.completion(nil)
        }
      }
    }
  }
  @MainActor final class VoiceRecorder: ObservableObject {
    @Published var recording = false
    @Published var error = ""
    private var recorder: AVAudioRecorder?
    private var timer: Task<Void, Never>?
    private var started = Date()
    private var file: URL?
    var onFinish: ((URL) -> Void)?
    func start() {
      guard !recording else { return }
      let audio = AVAudioSession.sharedInstance()
      guard AVAudioApplication.shared.recordPermission == .granted else {
        AVAudioApplication.requestRecordPermission { [weak self] allowed in
          Task { @MainActor in self?.error = allowed ? "麦克风已允许，请再次按住说话" : "请在系统设置中允许麦克风权限" }
        }
        return
      }
      do {
        try audio.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker])
        try audio.setActive(true)
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(
          "语音-" + UUID().uuidString + ".m4a")
        let r = try AVAudioRecorder(
          url: url,
          settings: [
            AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 44100, AVNumberOfChannelsKey: 1,
            AVEncoderBitRateKey: 96000,
          ])
        guard r.record() else { throw ClientError.notReady("无法启动录音，请检查麦克风是否被占用") }
        recorder = r
        file = url
        started = Date()
        recording = true
        error = ""
        timer = Task {
          try? await Task.sleep(nanoseconds: 60_000_000_000)
          if !Task.isCancelled { finish() }
        }
      } catch { self.error = error.localizedDescription }
    }
    func finish() {
      guard recording else { return }
      let enough = Date().timeIntervalSince(started) >= 1
      recorder?.stop()
      recorder = nil
      recording = false
      timer?.cancel()
      timer = nil
      try? AVAudioSession.sharedInstance().setActive(false)
      guard let url = file else { return }
      file = nil
      if enough {
        onFinish?(url)
      } else {
        try? FileManager.default.removeItem(at: url)
        error = "录音太短，请按住至少1秒"
      }
    }
    func cancel() {
      recorder?.stop()
      recorder = nil
      recording = false
      timer?.cancel()
      timer = nil
      if let file { try? FileManager.default.removeItem(at: file) }
      file = nil
      try? AVAudioSession.sharedInstance().setActive(false)
    }
  }
  struct HoldToRecord: View {
    @StateObject private var voice = VoiceRecorder()
    @Environment(\.scenePhase) var phase
    var completion: (URL) -> Void
    var body: some View {
      VStack {
        Text(voice.recording ? "松开完成录音" : "按住说话").font(.system(size: 16)).frame(
          maxWidth: .infinity, minHeight: 44
        ).background(.white, in: RoundedRectangle(cornerRadius: 4)).overlay(
          RoundedRectangle(cornerRadius: 4).stroke(Oa.line)
        ).onLongPressGesture(
          minimumDuration: 0.05,
          pressing: { pressed in
            if pressed {
              voice.onFinish = completion
              voice.start()
            } else {
              voice.finish()
            }
          }, perform: {})
        if voice.recording { Text("录音中 · 最长60秒 · 离开页面自动取消").font(.system(size: 13)) }
        OaError(error: voice.error)
      }.onChange(of: phase) { _, p in if p != .active { voice.cancel() } }.onDisappear {
        voice.cancel()
      }
    }
  }
  func originalPhotoDate(_ url: URL, fallback: String) -> String {
    guard let s = CGImageSourceCreateWithURL(url as CFURL, nil),
      let p = CGImageSourceCopyPropertiesAtIndex(s, 0, nil) as? [CFString: Any],
      let exif = p[kCGImagePropertyExifDictionary] as? [CFString: Any],
      let stamp = exif[kCGImagePropertyExifDateTimeOriginal] as? String
    else { return fallback }
    let date = String(stamp.prefix(10)).replacingOccurrences(of: ":", with: "-")
    return ParityContract.validDate(date) ? date : fallback
  }
#endif
