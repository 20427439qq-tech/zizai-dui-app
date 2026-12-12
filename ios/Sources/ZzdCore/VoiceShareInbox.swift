import Foundation

/// A file-only handoff from the system share extension to an authenticated chat.
public struct VoiceShareInbox: Sendable {
  public static let group = "group.cn.goodsilk.zzdoa.ios.voice"
  public static let maximumBytes = 536_870_912
  private let folder: URL

  public struct Recording: Sendable, Identifiable {
    public let id: UUID
    public let url: URL
    public var name: String { url.lastPathComponent }
  }

  public init(container: URL) {
    folder = container.appendingPathComponent("SharedVoice", isDirectory: true)
  }

  #if os(iOS)
    public static func shared() -> Self? {
      FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group)
        .map { Self(container: $0) }
    }
  #endif

  /// Copy while the item provider's temporary representation is still valid.
  public func enqueue(_ source: URL, title: String?) throws -> Recording {
    let manager = FileManager.default
    let info = try source.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey])
    guard info.isRegularFile == true, let size = info.fileSize, (1...Self.maximumBytes).contains(size) else {
      throw CocoaError(.fileReadCorruptFile)
    }
    try manager.createDirectory(at: folder, withIntermediateDirectories: true)
    let id = UUID()
    let pending = folder.appendingPathComponent(".\(id.uuidString)", isDirectory: true)
    let queuedAt = Int64(Date().timeIntervalSince1970 * 1000)
    let ready = folder.appendingPathComponent("\(queuedAt)-\(id.uuidString)", isDirectory: true)
    let suggested = (title ?? source.lastPathComponent).trimmingCharacters(in: .whitespacesAndNewlines)
    let base = suggested.lowercased().hasSuffix(".m4a") ? String(suggested.dropLast(4)) : suggested
    let safe = base.unicodeScalars.filter {
      !CharacterSet.controlCharacters.contains($0) && $0 != "/" && $0 != "\\" && $0 != ":"
    }
    let name = String(String(String.UnicodeScalarView(safe)).prefix(45))
      .trimmingCharacters(in: .whitespacesAndNewlines)
    let filename = (name.isEmpty || name.hasPrefix(".") ? "语音备忘录" : name) + ".m4a"
    try manager.createDirectory(at: pending, withIntermediateDirectories: false)
    defer { try? manager.removeItem(at: pending) }
    let copy = pending.appendingPathComponent(filename)
    try manager.copyItem(at: source, to: copy)
    #if os(iOS)
      try manager.setAttributes([.protectionKey: FileProtectionType.complete], ofItemAtPath: copy.path)
    #endif
    try manager.moveItem(at: pending, to: ready)
    return Recording(id: id, url: ready.appendingPathComponent(filename))
  }

  public func first() throws -> Recording? {
    let manager = FileManager.default
    guard manager.fileExists(atPath: folder.path) else { return nil }
    let ordered = try manager.contentsOfDirectory(
      at: folder, includingPropertiesForKeys: nil, options: [.skipsHiddenFiles]
    ).sorted { $0.lastPathComponent < $1.lastPathComponent }
    for directory in ordered {
      let name = directory.lastPathComponent.split(separator: "-", maxSplits: 1)
      guard name.count == 2, Int64(name[0]) != nil, let id = UUID(uuidString: String(name[1])) else { continue }
      let files = try manager.contentsOfDirectory(
        at: directory, includingPropertiesForKeys: [.isRegularFileKey], options: [.skipsHiddenFiles])
      if let file = files.first, file.pathExtension == "m4a",
        try file.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile == true
      {
        return Recording(id: id, url: file)
      }
    }
    return nil
  }

  public func remove(_ recording: Recording) throws {
    let directory = recording.url.deletingLastPathComponent()
    guard directory.deletingLastPathComponent().standardizedFileURL == folder.standardizedFileURL else {
      throw CocoaError(.fileWriteNoPermission)
    }
    do {
      try FileManager.default.removeItem(at: directory)
    } catch CocoaError.fileNoSuchFile {}
  }
}
