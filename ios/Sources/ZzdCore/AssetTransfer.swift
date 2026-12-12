import Foundation

private final class DownloadNoRedirect: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
  func urlSession(
    _ session: URLSession, task: URLSessionTask,
    willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest,
    completionHandler: @escaping (URLRequest?) -> Void
  ) { completionHandler(nil) }
}
public protocol AssetDownloader: Sendable {
  func download(_ url: URL) async throws -> (URL, HTTPURLResponse)
}
public struct URLSessionAssetDownloader: AssetDownloader {
  public init() {}
  public func download(_ url: URL) async throws -> (URL, HTTPURLResponse) {
    let c = URLSessionConfiguration.ephemeral
    c.httpCookieStorage = nil
    c.urlCredentialStorage = nil
    c.urlCache = nil
    let session = URLSession(configuration: c, delegate: DownloadNoRedirect(), delegateQueue: nil)
    defer { session.invalidateAndCancel() }
    let (file, response) = try await session.download(for: URLRequest(url: url))
    guard let response = response as? HTTPURLResponse else {
      try? FileManager.default.removeItem(at: file)
      throw ClientError.invalidResponse
    }
    return (file, response)
  }
}
/// Source bytes are preserved for albums; chat can supply an explicitly prepared/compressed draft file.
public actor AssetTransfer {
  private let api: APIClient
  private let downloader: any AssetDownloader
  private let retryWait: @Sendable (Int) async throws -> Void
  public init(api: APIClient, downloader: any AssetDownloader = URLSessionAssetDownloader(),
              retryWait: @escaping @Sendable (Int) async throws -> Void = { attempt in try await Task.sleep(for:.seconds(min(8,1<<attempt))) }) {
    self.api = api
    self.downloader = downloader
    self.retryWait = retryWait
  }
  public func upload(
    file: DraftFile, url: URL, scope: String, owner: String, photoDate: String? = nil,
    stage: @Sendable (String) -> Void = { _ in }
  ) async throws -> JSON {
    let context = try await api.context(for: owner)
    guard try DraftStore.hash(url) == file.sha256,
      try url.resourceValues(forKeys: [.fileSizeKey]).fileSize == Int(file.byteSize)
    else { throw ClientError.archiveUnverified }
    let album = photoDate != nil
    var meta: [String: JSON] = [
      "clientRequestId": .string(file.id), "originalName": .string(file.name),
      "byteSize": .integer(file.byteSize), "sha256": .string(file.sha256),
    ]
    if let photoDate {
      guard ParityContract.validDate(photoDate) else { throw ClientError.invalidResponse }
      meta["photoDate"] = .string(photoDate)
      meta["contentType"] = .string(file.contentType)
    }
    let initValue = try await albumRequest(
      scope, method: "POST", body: .object(meta), context: context, retry: album, stage: stage)
    let raw = initValue.s(album ? "photoId" : "attachmentId")
    let id = try safeID(raw)
    let path = album ? scope + "/" + id : "/social/attachments/" + id
    var value = try await albumRequest(path + "/status", context: context, retry: album, stage: stage)
    if value.s("status") != "archived" {
      stage("正在上传：" + file.name)
      for attempt in 0...4 {
        if ["archived","uploading","processing"].contains(value.s("status")) { break }
        do {
          _ = try await api.request(path + "/content", method: "PUT", file: url, session: context)
          break
        } catch {
          if error is CancellationError { throw error }
          if let e = error as? URLError, e.code == .cancelled { throw CancellationError() }
          if let e = error as? APIError, e.status < 500 && e.status != 429 && e.code != "UPLOAD_IN_PROGRESS" { throw error }
          value = try await albumRequest(path + "/status", context: context, retry: album, stage: stage)
          if ["archived", "uploading", "processing"].contains(value.s("status")) { break }
          let transient = error is URLError || (error as? APIError).map{ $0.status >= 500 || $0.status == 429 } == true
          guard album, attempt < 4, transient, ["pending","failed"].contains(value.s("status")) else { throw error }
          stage("连接暂不可用，正在自动重试（\(attempt+1)/4）；原图已保留")
          try await retryWait(attempt)
          try await api.requireContext(context)
        }
      }
      for _ in 0..<90 {
        try Task.checkCancellation()
        try await api.requireContext(context)
        stage("正在确认服务器归档…")
        value = try await albumRequest(path + "/status", context: context, retry: album, stage: stage)
        if value.s("status") == "archived" { break }
        if ["failed", "rejected"].contains(value.s("status")) {
          throw ClientError.archiveUnverified
        }
        try await Task.sleep(nanoseconds: 2_000_000_000)
      }
    }
    try value.decode(AttachmentState.self).verify(file)
    try await api.requireContext(context)
    return value.adding([album ? "photoId" : "attachmentId": .string(id)])
  }
  private func albumRequest(_ path: String, method: String = "GET", body: JSON? = nil,
                            context: SessionContext, retry: Bool,
                            stage: @Sendable (String) -> Void) async throws -> JSON {
    for attempt in 0...4 {
      try Task.checkCancellation()
      try await api.requireContext(context)
      do { return try await api.request(path, method: method, body: body, session: context) }
      catch {
        if error is CancellationError { throw error }
        if let e = error as? URLError, e.code == .cancelled { throw CancellationError() }
        let transient = error is URLError || (error as? APIError).map { $0.status >= 500 || $0.status == 429 } == true
        guard retry, transient, attempt < 4 else { throw error }
        stage("连接暂不可用，正在恢复上传确认（\(attempt+1)/4）；原图已保留")
        try await retryWait(attempt)
      }
    }
    throw ClientError.archiveUnverified
  }
  public func download(asset: JSON, path: String, owner: String, preview: Bool = false) async throws
    -> URL
  {
    let context = try await api.context(for: owner)
    let ticket = try await albumRequest(
      path + (preview ? "/preview-ticket" : "/download-ticket"), method: "POST",
      context: context, retry: preview && path.hasPrefix("/activities/"), stage: { _ in })
    let bytes = (preview ? ticket["byteSize"] : asset["byteSize"]).int
    let sha = (preview ? ticket : asset).s("sha256")
    guard let bytes, (1...536_870_912).contains(bytes), sha.count == 64,
      sha.allSatisfy({ $0.isHexDigit }), !preview || bytes <= 524_288
    else { throw ClientError.archiveUnverified }
    let url = try ParityContract.downloadURL(ticket.s("downloadUrl"))
    let (temp, response) = try await downloader.download(url)
    defer { try? FileManager.default.removeItem(at: temp) }
    guard response.statusCode == 200, response.url == url,
      try temp.resourceValues(forKeys: [.fileSizeKey]).fileSize == bytes,
      try DraftStore.hash(temp) == sha
    else { throw ClientError.archiveUnverified }
    try await api.requireContext(context)
    let root = FileManager.default.temporaryDirectory.appendingPathComponent(
      "verified-" + UUID().uuidString, isDirectory: true)
    try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true,attributes:[.posixPermissions:0o700])
    let rawName = asset.s("originalName", "原文件")
    let name = URL(fileURLWithPath: rawName).lastPathComponent
    let target = root.appendingPathComponent(
      preview ? "preview.jpg" : (name.isEmpty ? "原文件" : name))
    try FileManager.default.copyItem(at: temp, to: target)
    #if os(iOS)
      try FileManager.default.setAttributes(
        [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
        ofItemAtPath: target.path)
    #endif
    try FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: target.path)
    var mutable = target
    var values = URLResourceValues()
    values.isExcludedFromBackup = true
    try mutable.setResourceValues(values)
    return target
  }
}
