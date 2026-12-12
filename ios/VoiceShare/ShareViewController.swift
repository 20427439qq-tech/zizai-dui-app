import AVFoundation
import UIKit
import UniformTypeIdentifiers

final class ShareViewController: UIViewController {
  private let message = UILabel()
  private let filename = UILabel()
  private let targets = UIStackView()
  private let action = UIButton(type: .system)
  private let cancel = UIButton(type: .system)
  private var started = false
  private var sending = false
  private var destinationLocked = false
  private var finished = false
  private var attachments: [URL] = []
  private var available: [NativeShareTarget] = []
  private var selected: NativeShareTarget?
  private var access: VoiceShareAccess?
  private let temporary = FileManager.default.temporaryDirectory
    .appendingPathComponent("native-share-" + UUID().uuidString, isDirectory: true)

  override func viewDidLoad() {
    super.viewDidLoad()
    view.backgroundColor = .systemBackground
    message.text = "正在准备分享…"
    message.font = .preferredFont(forTextStyle: .headline)
    filename.font = .preferredFont(forTextStyle: .body)
    for label in [message, filename] {
      label.numberOfLines = 0
      label.adjustsFontForContentSizeCategory = true
    }
    targets.axis = .vertical
    targets.spacing = 4
    action.isHidden = true
    action.addTarget(self, action: #selector(confirm), for: .touchUpInside)
    cancel.setTitle("取消", for: .normal)
    cancel.addTarget(self, action: #selector(close), for: .touchUpInside)
    let stack = UIStackView(arrangedSubviews: [message, filename, targets, action, cancel])
    stack.axis = .vertical
    stack.spacing = 12
    let scroll = UIScrollView()
    for view in [scroll, stack] { view.translatesAutoresizingMaskIntoConstraints = false }
    view.addSubview(scroll)
    scroll.addSubview(stack)
    NSLayoutConstraint.activate([
      scroll.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
      scroll.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor),
      scroll.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor),
      scroll.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor),
      stack.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor, constant: 24),
      stack.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor, constant: -24),
      stack.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor, constant: 20),
      stack.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor, constant: -20),
      stack.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor, constant: -40),
      action.heightAnchor.constraint(greaterThanOrEqualToConstant: 44),
      cancel.heightAnchor.constraint(greaterThanOrEqualToConstant: 44),
    ])
  }

  override func viewDidAppear(_ animated: Bool) {
    super.viewDidAppear(animated)
    guard !started else { return }
    started = true
    prepare()
  }

  @objc private func close() {
    guard !sending else { return }
    try? FileManager.default.removeItem(at: temporary)
    if finished { extensionContext?.completeRequest(returningItems: nil) }
    else { extensionContext?.cancelRequest(withError: CocoaError(.userCancelled)) }
  }

  private func prepare() {
    guard let files = VoiceShareFiles.shared(), let access = try? files.access() else {
      failure(VoiceShareError.loginRequired.localizedDescription, retry: false)
      return
    }
    self.access = access
    let providers = (extensionContext?.inputItems as? [NSExtensionItem] ?? [])
      .flatMap { $0.attachments ?? [] }
      .filter { !ShareFile.candidates($0.registeredTypeIdentifiers).isEmpty }
    guard (1...9).contains(providers.count) else {
      failure("请选择一至九份作业文件。", retry: false)
      return
    }
    sending = true
    cancel.isEnabled = false
    action.isHidden = true
    message.text = "正在读取作业文件…"
    Task {
      defer { sending = false; cancel.isEnabled = true }
      do {
        if attachments.isEmpty {
          var prepared: [URL] = []
          for (index, provider) in providers.enumerated() {
            let destination = temporary.appendingPathComponent(String(index), isDirectory: true)
            prepared.append(try await ShareFile.read(provider, to: destination))
          }
          attachments = prepared
        }
        filename.text = attachments.map(\.lastPathComponent).joined(separator: "\n")
        available = try await VoiceShareDelivery(files: files).targets(using: access)
        targets.arrangedSubviews.forEach { $0.removeFromSuperview() }
        for target in available {
          var config = UIButton.Configuration.tinted()
          config.title = target.name
          config.subtitle = target.sundayShareIntake == true ? "自动归档到周日分享"
            : target.homeworkIntake ? "识别成功后归档并同步到全员群" : nil
          config.titleAlignment = .leading
          let button = UIButton(configuration: config)
          button.contentHorizontalAlignment = .leading
          button.addAction(UIAction { [weak self] _ in self?.select(target) }, for: .touchUpInside)
          button.heightAnchor.constraint(greaterThanOrEqualToConstant: 48).isActive = true
          targets.addArrangedSubview(button)
        }
        message.text = access.reviewEnvironment ? "独立测试环境 · 选择聊天或群" : "选择聊天或群"
      } catch {
        if attachments.isEmpty { try? FileManager.default.removeItem(at: temporary) }
        failure(error.localizedDescription, retry: true)
      }
    }
  }

  private func select(_ target: NativeShareTarget) {
    guard !sending, !finished, !destinationLocked else { return }
    selected = target
    for (button, option) in zip(targets.arrangedSubviews, available) {
      button.accessibilityTraits = option.conversationId == target.conversationId ? [.button, .selected] : .button
    }
    action.setTitle("发送到「\(target.name)」", for: .normal)
    action.isHidden = false
  }

  @objc private func confirm() {
    if finished { close(); return }
    guard !sending else { return }
    guard let selected, let access, let files = VoiceShareFiles.shared() else { prepare(); return }
    destinationLocked = true
    sending = true
    targets.isHidden = true
    cancel.isEnabled = false
    action.isHidden = true
    message.text = "正在发送到\(selected.name)…"
    Task {
      defer { sending = false; cancel.isEnabled = true }
      do {
        let delivery = VoiceShareDelivery(files: files)
        while let file = attachments.first {
          try await delivery.send(file, using: access, to: selected) { [weak self] status in
            Task { @MainActor in
              if self?.sending == true { self?.message.text = status }
            }
          }
          attachments.removeFirst()
        }
        try? FileManager.default.removeItem(at: temporary)
        filename.text = nil
        finished = true
        cancel.isHidden = true
        message.text = selected.homeworkIntake ? "已发送到自在作业，正在识别。" : "已发送到\(selected.name)。"
        action.setTitle("完成", for: .normal)
        action.isHidden = false
      } catch {
        if case VoiceShareError.loginRequired = error { failure(error.localizedDescription, retry: false) }
        else { failure(error.localizedDescription, retry: true) }
      }
    }
  }

  private func failure(_ text: String, retry: Bool) {
    message.text = text
    action.setTitle(selected == nil ? "重试读取" : "重试发送", for: .normal)
    action.isHidden = !retry
  }
}

private enum ShareFile {
  private static let videoExtensions = Set(["mp4", "mov", "m4v", "webm"])
  private static let officeExtensions = Set(["doc", "docx", "ppt", "pptx", "xls", "xlsx", "pdf", "txt", "csv"])
  private static let supported = Set(["m4a", "mp3", "wav", "aac", "ogg", "flac", "qta",
    "jpg", "jpeg", "png", "webp", "heic", "gif"]).union(videoExtensions).union(officeExtensions)
  private static let quickTimeAudio = "com.apple.quicktime-audio"

  static func candidates(_ registered: [String]) -> [String] {
    let file = UTType.fileURL.identifier
    let supportedTypes = registered.filter { identifier in
      if identifier == quickTimeAudio || identifier == "com.apple.m4a-audio" { return true }
      if ShareDocumentFormat.allCases.contains(where: { $0.typeIdentifier == identifier }) { return true }
      guard let type = UTType(identifier) else { return false }
      if let ext = type.preferredFilenameExtension, officeExtensions.contains(ext) { return true }
      return [.audio, .movie, .image, .pdf].contains { type.conforms(to: $0) }
    }
    return supportedTypes + (registered.contains(file) ? [file] : [])
  }

  static func read(_ provider: NSItemProvider, to directory: URL) async throws -> URL {
    let title = provider.suggestedName
    for type in candidates(provider.registeredTypeIdentifiers) {
      let copy: URL? = await withCheckedContinuation { continuation in
        provider.loadFileRepresentation(forTypeIdentifier: type) { source, _ in
          continuation.resume(returning: source.flatMap { try? stage($0, title: title, identifier: type, to: directory) })
        }
      }
      if let copy { return try await renderIfNeeded(copy) }
      if type == UTType.fileURL.identifier {
        let copy: URL? = await withCheckedContinuation { continuation in
          provider.loadItem(forTypeIdentifier: type, options: nil) { item, _ in
            let source = (item as? URL) ?? (item as? Data).flatMap { URL(dataRepresentation: $0, relativeTo: nil) }
            continuation.resume(returning: source.flatMap { try? stage($0, title: title, identifier: type, to: directory) })
          }
        }
        if let copy { return try await renderIfNeeded(copy) }
      }
    }
    throw VoiceShareError.server("未能读取这份作业。请下载原文件，并确认文件大小不超过 512 MiB。语音备忘录也可在分享选项中选择「已渲染」。")
  }

  private static func stage(_ source: URL, title: String?, identifier: String, to directory: URL) throws -> URL {
    guard source.isFileURL else { throw VoiceShareError.invalidFile }
    let scoped = source.startAccessingSecurityScopedResource()
    defer { if scoped { source.stopAccessingSecurityScopedResource() } }
    let info = try source.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey])
    guard let ext = supportedExtension(source, title: title, identifier: identifier),
      info.isRegularFile == true, let size = info.fileSize, size > 0,
      videoExtensions.contains(ext) || size <= VoiceShareInbox.maximumBytes
    else { throw VoiceShareError.invalidFile }
    let suppliedName = title?.trimmingCharacters(in: .whitespacesAndNewlines)
    let candidate = suppliedName.flatMap { $0.isEmpty ? nil : $0 } ?? source.lastPathComponent
    let candidateExt = (candidate as NSString).pathExtension.lowercased()
    let stem = supported.contains(candidateExt) ? (candidate as NSString).deletingPathExtension : candidate
    let scalars = stem.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) && $0 != "/" && $0 != "\\" }
    var safe = ""
    for character in String.UnicodeScalarView(scalars) {
      let part = String(character)
      guard safe.utf8.count + part.utf8.count <= 250, safe.utf16.count + part.utf16.count + ext.utf16.count + 1 <= 180 else { break }
      safe.append(part)
    }
    safe = safe.trimmingCharacters(in: .whitespacesAndNewlines)
    if safe.isEmpty || safe.hasPrefix(".") { safe = "共享作业" }
    let manager = FileManager.default
    try manager.createDirectory(at: directory, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700])
    let target = directory.appendingPathComponent(safe).appendingPathExtension(ext)
    try manager.copyItem(at: source, to: target)
    try manager.setAttributes([.protectionKey: FileProtectionType.complete], ofItemAtPath: target.path)
    return target
  }

  private static func supportedExtension(_ source: URL, title: String?, identifier: String) -> String? {
    let ext = source.pathExtension.lowercased()
    if supported.contains(ext) { return ext }
    if identifier == quickTimeAudio { return "qta" }
    if identifier == "com.apple.m4a-audio" { return "m4a" }
    if let format = ShareDocumentFormat.allCases.first(where: { $0.typeIdentifier == identifier }) { return format.rawValue }
    if let preferred = UTType(identifier)?.preferredFilenameExtension, supported.contains(preferred) { return preferred }
    let suggested = ((title ?? "") as NSString).pathExtension.lowercased()
    return supported.contains(suggested) ? suggested : nil
  }

  private static func renderIfNeeded(_ source: URL) async throws -> URL {
    if videoExtensions.contains(source.pathExtension),
      (try source.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0) > VoiceShareInbox.maximumBytes {
      let video = AVURLAsset(url: source)
      let folder = source.deletingLastPathComponent().appendingPathComponent("encoded", isDirectory: true)
      try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true,
        attributes: [.posixPermissions: 0o700])
      let target = folder.appendingPathComponent(source.deletingPathExtension().lastPathComponent)
        .appendingPathExtension("mp4")
      guard let export = AVAssetExportSession(asset: video, presetName: AVAssetExportPreset960x540),
        export.supportedFileTypes.contains(.mp4) else {
        throw VoiceShareError.server("这个长视频无法在分享窗口压缩，请打开自在队，在「自在周日」私聊中选择视频。")
      }
      try await export.export(to: target, as: .mp4)
      guard let count = try target.resourceValues(forKeys: [.fileSizeKey]).fileSize,
        (1...VoiceShareInbox.maximumBytes).contains(count) else {
        throw VoiceShareError.server("压缩后的视频仍超过512 MiB，请缩短视频后重新分享。")
      }
      try FileManager.default.setAttributes([.protectionKey: FileProtectionType.complete], ofItemAtPath: target.path)
      try? FileManager.default.removeItem(at: source)
      return target
    }
    guard source.pathExtension == "qta" else { return source }
    let asset = AVURLAsset(url: source)
    let target = source.deletingPathExtension().appendingPathExtension("m4a")
    guard let export = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetAppleM4A) else {
      throw VoiceShareError.server("这条可编辑录音无法转换，请在语音备忘录的分享选项中选择「已渲染」后重试。")
    }
    do {
      try await export.export(to: target, as: .m4a)
      try FileManager.default.setAttributes([.protectionKey: FileProtectionType.complete], ofItemAtPath: target.path)
      try? FileManager.default.removeItem(at: source)
      return target
    } catch {
      throw VoiceShareError.server("这条可编辑录音无法转换，请在语音备忘录的分享选项中选择「已渲染」后重试。")
    }
  }
}
