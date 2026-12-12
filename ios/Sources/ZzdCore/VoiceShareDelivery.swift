import CryptoKit
import Foundation

public enum ShareDocumentFormat: String, CaseIterable, Sendable {
  case doc, docx, pdf

  public var typeIdentifier: String {
    switch self {
    case .doc: return "com.microsoft.word.doc"
    case .docx: return "org.openxmlformats.wordprocessingml.document"
    case .pdf: return "com.adobe.pdf"
    }
  }

  public func filename(suggested: String?, source: URL) -> String {
    let name = suggested?.trimmingCharacters(in: .whitespacesAndNewlines)
    let candidate = name.flatMap { $0.isEmpty ? nil : $0 } ?? source.lastPathComponent
    let suffix = "." + rawValue
    let stem = candidate.lowercased().hasSuffix(suffix) ? String(candidate.dropLast(suffix.count)) : candidate
    let scalars = stem.unicodeScalars.filter {
      !CharacterSet.controlCharacters.contains($0) && $0 != "/" && $0 != "\\"
    }
    // Stay within the server's UTF-16 filename limit and the local filesystem's byte limit.
    var base = ""
    for character in String.UnicodeScalarView(scalars) {
      let part = String(character)
      guard base.utf16.count + part.utf16.count + suffix.utf16.count <= 180,
        base.utf8.count + part.utf8.count + suffix.utf8.count <= 255 else { break }
      base.append(contentsOf: part)
    }
    base = base.trimmingCharacters(in: .whitespacesAndNewlines)
    return (base.isEmpty || base == "." || base == ".." ? "共享文稿" : base) + suffix
  }
}

public struct VoiceShareAccess: Codable, Sendable {
  public let token: String
  public let memberId: String
  public let conversationId: String
  public let expiresAt: Date
  public let reviewEnvironment: Bool

  public init(token: String, memberId: String, conversationId: String, expiresAt: Date, reviewEnvironment: Bool) {
    self.token = token
    self.memberId = memberId
    self.conversationId = conversationId
    self.expiresAt = expiresAt
    self.reviewEnvironment = reviewEnvironment
  }
}

public struct NativeShareTarget: Codable, Sendable {
  public let conversationId: String
  public let name: String
  public let homeworkIntake: Bool
  public let sundayShareIntake: Bool?
}

public struct VoiceShareFiles: Sendable {
  private let directory: URL
  public init(container: URL) {
    directory = container.appendingPathComponent("DirectVoiceShare", isDirectory: true)
  }
  #if os(iOS)
  public static func shared() -> Self? {
    FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: VoiceShareInbox.group)
      .map { Self(container: $0) }
  }
  #endif
  private var credential: URL { directory.appendingPathComponent("access.json") }
  private var sentRecording: URL { directory.appendingPathComponent("sent-recording.json") }
  public func access() throws -> VoiceShareAccess {
    let value = try JSONDecoder().decode(VoiceShareAccess.self, from: Data(contentsOf: credential))
    guard value.expiresAt > Date() else { throw VoiceShareError.loginRequired }
    return value
  }
  public func save(_ access: VoiceShareAccess) throws { try write(access, to: credential) }
  public func clear() { try? FileManager.default.removeItem(at: credential) }

  private struct Receipt: Codable {
    let memberId: String
    let conversationId: String
    let reviewEnvironment: Bool
    let messageId: UUID
  }

  func recordSend(_ messageId: UUID, access: VoiceShareAccess) throws {
    try write(Receipt(memberId: access.memberId, conversationId: access.conversationId,
      reviewEnvironment: access.reviewEnvironment, messageId: messageId), to: sentRecording)
  }

  public func takeSentRecording(memberId: String, conversationId: String, reviewEnvironment: Bool) -> UUID? {
    guard let data = try? Data(contentsOf: sentRecording),
      let receipt = try? JSONDecoder().decode(Receipt.self, from: data),
      receipt.memberId == memberId, receipt.conversationId == conversationId,
      receipt.reviewEnvironment == reviewEnvironment else { return nil }
    try? FileManager.default.removeItem(at: sentRecording)
    return receipt.messageId
  }

  struct Attempt: Codable {
    let id: UUID
    let name: String
  }
  func attempt(for access: VoiceShareAccess, sha256: String, name: String, document: Bool) throws -> (Attempt, URL) {
    let scope = "\(access.reviewEnvironment):\(access.memberId):\(access.conversationId):\(sha256)"
    let key = document ? "document:\(scope):\(name)" : scope
    let nameHash = Self.hex(SHA256.hash(data: Data(key.utf8)))
    let url = directory.appendingPathComponent(nameHash + ".json")
    if let data = try? Data(contentsOf: url) {
      return (try JSONDecoder().decode(Attempt.self, from: data), url)
    }
    let attempt = Attempt(id: UUID(), name: name)
    let staged = directory.appendingPathComponent(".attempt-" + attempt.id.uuidString)
    try write(attempt, to: staged)
    defer { try? FileManager.default.removeItem(at: staged) }
    do {
      try FileManager.default.linkItem(at: staged, to: url)
      return (attempt, url)
    } catch CocoaError.fileWriteFileExists {
      return (try JSONDecoder().decode(Attempt.self, from: Data(contentsOf: url)), url)
    }
  }
  private func write<T: Encodable>(_ value: T, to url: URL) throws {
    try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true,
      attributes: [.posixPermissions: 0o700])
    var folder = directory
    var flags = URLResourceValues()
    flags.isExcludedFromBackup = true
    try folder.setResourceValues(flags)
    #if os(iOS)
      try JSONEncoder().encode(value).write(to: url, options: [.atomic, .completeFileProtection])
    #else
      try JSONEncoder().encode(value).write(to: url, options: .atomic)
    #endif
  }
  static func hex(_ hash: SHA256.Digest) -> String {
    hash.map { String(format: "%02x", $0) }.joined()
  }
}

public enum VoiceShareError: LocalizedError {
  case loginRequired, invalidResponse, invalidFile, server(String)
  public var errorDescription: String? {
    switch self {
    case .loginRequired: return "请先打开自在队并登录，再重新分享。"
    case .invalidResponse: return "服务器尚未确认发送，可以重试。"
    case .invalidFile: return "请选择一个 Word（.doc、.docx）、PDF 或语音备忘录文件。"
    case .server(let reason): return reason
    }
  }
}

private final class VoiceShareRedirect: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
  func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
    completionHandler(nil)
  }
}

public struct VoiceShareDelivery: Sendable {
  public typealias Transport = @Sendable (URLRequest, URL?) async throws -> (Data, HTTPURLResponse)
  private let files: VoiceShareFiles
  private let transport: Transport

  public init(files: VoiceShareFiles, transport: Transport? = nil) {
    self.files = files
    self.transport = transport ?? { try await Self.transmit($0, $1) }
  }

  private struct Reply: Decodable {
    var status: String?
    var messageId: String?
    var accepted: Bool?
    var message: String?
    var code: String?
    var items: [NativeShareTarget]?
  }
  private struct Upload: Encodable {
    let originalName: String
    let byteSize: Int
    let sha256: String
  }
  public func targets(using access: VoiceShareAccess) async throws -> [NativeShareTarget] {
    let reply = try await request("/voice-share/targets", "POST", access, body: Data("{}".utf8))
    guard let items = reply.items, !items.isEmpty else { throw VoiceShareError.invalidResponse }
    return items
  }

  public func send(_ file: URL, using access: VoiceShareAccess, to target: NativeShareTarget? = nil,
    stage: @Sendable (String) -> Void = { _ in }) async throws {
    guard (try? files.access().token) == access.token else { throw VoiceShareError.loginRequired }
    let ext = file.pathExtension.lowercased()
    let document = ShareDocumentFormat(rawValue: ext) != nil
    guard target != nil || document || ext == "m4a" else { throw VoiceShareError.invalidFile }
    guard let size = try file.resourceValues(forKeys: [.fileSizeKey]).fileSize,
      (1...VoiceShareInbox.maximumBytes).contains(size) else { throw VoiceShareError.invalidResponse }
    let handle = try FileHandle(forReadingFrom: file)
    defer { try? handle.close() }
    var hash = SHA256()
    while let chunk = try handle.read(upToCount: 65_536), !chunk.isEmpty {
      try Task.checkCancellation()
      hash.update(data: chunk)
    }
    let digest = VoiceShareFiles.hex(hash.finalize())
    let destination = target.map {
      VoiceShareAccess(token: access.token, memberId: access.memberId, conversationId: $0.conversationId,
        expiresAt: access.expiresAt, reviewEnvironment: access.reviewEnvironment)
    } ?? access
    let (attempt, marker) = try files.attempt(for: destination, sha256: digest, name: file.lastPathComponent, document: target != nil || document)
    let category = target.map { "conversations/\($0.conversationId)/attachments" } ?? (document ? "documents" : "recordings")
    let path = "/voice-share/\(category)/" + attempt.id.uuidString.lowercased()
    _ = try await request(path, "POST", access, body: JSONEncoder().encode(
      Upload(originalName: attempt.name, byteSize: size, sha256: digest)))
    var status = try await request(path, "GET", access)
    if UUID(uuidString: status.messageId ?? "") == nil {
      if status.status != "archived" {
        stage("正在上传文件…")
        do {
          _ = try await request(path + "/content", "PUT", access, file: file)
        } catch {
          try Task.checkCancellation()
          status = try await request(path, "GET", access)
          guard ["archived", "uploading"].contains(status.status) else { throw error }
        }
        for _ in 0..<12 {
          status = try await request(path, "GET", access)
          if status.status != "uploading" { break }
          try await Task.sleep(for: .seconds(1))
        }
        guard status.status == "archived" else { throw VoiceShareError.invalidResponse }
      }
      stage("正在发送到\(target?.name ?? "自在队全员群")…")
      let sent = try await request(path + "/send", "POST", access, body: Data("{}".utf8))
      guard sent.accepted == true, UUID(uuidString: sent.messageId ?? "") != nil
      else { throw VoiceShareError.invalidResponse }
      status = sent
    }
    if target?.homeworkIntake != true, target?.sundayShareIntake != true,
       let id = UUID(uuidString: status.messageId ?? "") {
      try? files.recordSend(id, access: access)
    }
    // If cleanup fails, a retry uses the same attempt and checks the saved receipt.
    try? FileManager.default.removeItem(at: marker)
  }

  private func request(_ path: String, _ method: String, _ access: VoiceShareAccess,
    body: Data? = nil, file: URL? = nil) async throws -> Reply
  {
    let base = access.reviewEnvironment ? "https://zzd.goodsilk.cn/app-review/api/v1" : "https://zzd.goodsilk.cn/api/v1"
    guard let url = URL(string: base + path) else { throw VoiceShareError.invalidResponse }
    guard let current = try? files.access(), current.token == access.token else {
      throw VoiceShareError.loginRequired
    }
    var request = URLRequest(url: url)
    request.httpMethod = method
    request.setValue("Bearer " + access.token, forHTTPHeaderField: "Authorization")
    if let body {
      request.setValue("application/json", forHTTPHeaderField: "Content-Type")
      request.httpBody = body
    } else if file != nil {
      request.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
    }
    let (data, response) = try await transport(request, file)
    guard response.url == url else { throw VoiceShareError.invalidResponse }
    let reply = try? JSONDecoder().decode(Reply.self, from: data)
    if response.statusCode == 401 || reply?.code == "VOICE_SHARE_GROUP_CHANGED" {
      if (try? files.access().token) == access.token { files.clear() }
      throw VoiceShareError.loginRequired
    }
    guard (200..<300).contains(response.statusCode) else {
      throw VoiceShareError.server(reply?.message ?? "发送未确认，请重试。")
    }
    guard let reply else { throw VoiceShareError.invalidResponse }
    return reply
  }

  private static func transmit(_ request: URLRequest, _ file: URL?) async throws -> (Data, HTTPURLResponse) {
    let config = URLSessionConfiguration.ephemeral
    config.httpShouldSetCookies = false
    config.httpCookieStorage = nil
    config.urlCredentialStorage = nil
    let session = URLSession(configuration: config, delegate: VoiceShareRedirect(), delegateQueue: nil)
    defer { session.finishTasksAndInvalidate() }
    let (data, raw): (Data, URLResponse)
    if let file { (data, raw) = try await session.upload(for: request, fromFile: file) }
    else { (data, raw) = try await session.data(for: request) }
    guard let response = raw as? HTTPURLResponse else { throw VoiceShareError.invalidResponse }
    return (data, response)
  }
}
