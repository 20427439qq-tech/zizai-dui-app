import Foundation
import SwiftUI
import ZzdCore

@MainActor public final class AppModel: ObservableObject {
  @Published public var member: Member? {
    didSet {
      #if os(iOS)
        if member == nil { VoiceShareFiles.shared()?.clear() }
      #endif
    }
  }
  @Published public var busy = false
  @Published public var error = ""
  @Published public var restoring = true
  @Published public var passwordChangeRequired = false
  @Published public var reviewEnvironment = false
  private var authRevision = 0
  public let api: APIClient
  public let isDemo: Bool
  public let assets: AssetTransfer
  public let drafts = DraftStore()
  @Published public var uploadMessages:[String:String]=[:]
  public lazy var uploads=DurableSubmissions(api:api,store:drafts,prepare:{ [drafts] draft in
    try await HomeworkMediaEncoding.prepareLegacyDraft(draft, store: drafts)
  }){[weak self] draft,stage in
    Task{@MainActor in
      guard self?.member?.memberId==draft.owner else{return}
      self?.uploadMessages[draft.id]=stage
      if stage.hasPrefix("作业已归档"){try? await Task.sleep(nanoseconds:8_000_000_000);self?.uploadMessages.removeValue(forKey:draft.id)}
    }
  }
  public lazy var cameraSender = ChatCameraSender(api: api, store: drafts, assets: assets)
  private lazy var pendingMutations = PendingMutations(store: drafts)
  public init(
    api: APIClient = APIClient(), downloader: any AssetDownloader = URLSessionAssetDownloader(),
    isDemo: Bool = false
  ) {
    self.api = api
    self.isDemo = isDemo
    self.assets = AssetTransfer(api: api, downloader: downloader)
  }
  public func restore() async {
    authRevision += 1
    let attempt = authRevision
    busy = true
    defer {
      if attempt == authRevision {
        busy = false
        restoring = false
      }
    }
    do {
      let identity = try await api.me()
      let review = await api.reviewEnvironment
      if identity.passwordChangeRequired != true { try await api.rememberDevice() }
      if attempt == authRevision {
        member = identity
        reviewEnvironment = review
        passwordChangeRequired = identity.passwordChangeRequired == true
        if identity.passwordChangeRequired != true {await uploads.resume(owner:identity.memberId)}
        error = ""
      }
    } catch is CancellationError {} catch let e as APIError where e.status == 401 {
      if attempt == authRevision { member = nil }
    } catch { if attempt == authRevision { self.error = error.localizedDescription } }
  }
  public func login(name: String, password: String, reviewEnvironment: Bool = false) async {
    #if os(iOS)
      VoiceShareFiles.shared()?.clear()
    #endif
    authRevision += 1
    let attempt = authRevision
    busy = true
    error = ""
    defer {
      if attempt == authRevision {
        busy = false
        restoring = false
      }
    }
    do {
      let identity = try await api.login(name: name, password: password, reviewEnvironment:reviewEnvironment)
      if attempt == authRevision {
        member = identity
        self.reviewEnvironment = reviewEnvironment
        passwordChangeRequired = identity.passwordChangeRequired == true
        if identity.passwordChangeRequired != true {await uploads.resume(owner:identity.memberId)}
      }
    } catch is CancellationError {} catch {
      if attempt == authRevision { self.error = error.localizedDescription }
    }
  }
  public func read(
    _ path: String, method: String = "GET", body: JSON? = nil, query: [String: String] = [:]
  ) async throws -> JSON {
    let attempt = authRevision
    if passwordChangeRequired && path != "/auth/change-password" && path != "/auth/me" {
      throw APIError(status: 403, code: "PASSWORD_CHANGE_REQUIRED", message: "请先修改默认密码")
    }
    do {
      var context: SessionContext?
      var payload = body
      var pending: PendingMutations.Token?
      if method != "GET" {
        guard let owner = member?.memberId else { throw ClientError.sessionChanged }
        context = try await api.context(for: owner)
        guard attempt == authRevision else { throw ClientError.sessionChanged }
        if let body, !body.s("clientRequestId").isEmpty, !path.hasSuffix("/read") {
          let token = try pendingMutations.begin(
            owner: owner, path: path, method: method, body: body)
          pending = token
          payload = body.adding(["clientRequestId": .string(token.key)])
        }
      }
      let result = try await api.request(
        path, method: method, body: payload, query: query, session: context)
      guard attempt == authRevision else { throw ClientError.sessionChanged }
      if let pending { try? pendingMutations.complete(pending) }
      return result
    } catch let e as APIError where e.status == 403 && e.code == "PASSWORD_CHANGE_REQUIRED" {
      if attempt == authRevision { passwordChangeRequired = true }
      throw e
    } catch let e as APIError where e.status == 401 {
      if attempt == authRevision {
        member = nil
        error = "会话已过期，请重新登录"
      }
      throw e
    } catch ClientError.sessionChanged {
      if attempt == authRevision {
        member = nil
        error = "登录状态已变化，请重新登录"
      }
      throw ClientError.sessionChanged
    }
  }
  public func refreshIdentity() async throws {
    let attempt = authRevision
    do {
      let identity = try await api.me()
      guard attempt == authRevision else { throw ClientError.sessionChanged }
      if passwordChangeRequired && identity.passwordChangeRequired != true { authRevision += 1 }
      member = identity
      passwordChangeRequired = identity.passwordChangeRequired == true
    } catch let failure as APIError where failure.status == 401 {
      if attempt == authRevision {
        member = nil
        passwordChangeRequired = false
        error = "会话已过期，请重新登录"
      }
      throw failure
    }
  }
  public func changePassword(newPassword: String, confirmPassword: String) async throws {
    let attempt = authRevision
    _ = try await read("/auth/change-password", method: "POST", body: .body([
      "newPassword": newPassword, "confirmPassword": confirmPassword,
    ]))
    guard attempt == authRevision else { throw ClientError.sessionChanged }
    try await refreshIdentity()
    if passwordChangeRequired {
      throw APIError(status: 403, code: "PASSWORD_CHANGE_REQUIRED", message: "密码状态尚未确认，请重试")
    }
  }
  public func logout() async {
    #if os(iOS)
      VoiceShareFiles.shared()?.clear()
    #endif
    await uploads.cancelAll();uploadMessages=[:]
    authRevision += 1
    let attempt = authRevision
    busy = true
    defer { if attempt == authRevision { busy = false } }
    do {
      try await api.logout()
      error = ""
    } catch { if attempt == authRevision { self.error = "退出未全部确认：" + error.localizedDescription } }
    if attempt == authRevision {
      member = nil
      passwordChangeRequired = false
      reviewEnvironment = false
    }
  }
  #if os(iOS)
    func prepareVoiceShare() async {
      guard !isDemo, let owner = member?.memberId, let files = VoiceShareFiles.shared() else { return }
      guard !passwordChangeRequired, member?.canManagePasswords != true else { files.clear(); return }
      let environment = reviewEnvironment
      if let current = try? files.access(), current.memberId == owner,
        current.reviewEnvironment == environment, current.expiresAt.timeIntervalSinceNow > 3 * 86400
      { return }
      let revision = authRevision
      do {
        let value = try await read("/voice-share/token", method: "POST", body: .object([:]))
        guard !Task.isCancelled, revision == authRevision, member?.memberId == owner,
          value.s("memberId") == owner, !passwordChangeRequired,
          environment == reviewEnvironment else { return }
        let token = value.s("token")
        let format = ISO8601DateFormatter()
        format.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        guard token.count == 64, token.allSatisfy({ $0.isASCII && $0.isHexDigit }),
          let expiry = format.date(from: value.s("expiresAt")),
          UUID(uuidString: value.s("conversationId")) != nil else { return }
        try files.save(VoiceShareAccess(token: token, memberId: owner, conversationId: value.s("conversationId"),
          expiresAt: expiry, reviewEnvironment: environment))
      } catch {
        // The share sheet reports if its scoped authorization is unavailable.
      }
    }
  #endif
}

extension View {
  func compactTitle() -> some View {
    #if os(iOS)
      navigationBarTitleDisplayMode(.inline)
    #else
      self
    #endif
  }
}
struct Failure: View {
  let message: String
  var body: some View {
    Label(message, systemImage: "exclamationmark.circle").font(.system(size: 14)).foregroundStyle(
      .red
    ).textSelection(.enabled)
  }
}
struct SourceLine: View {
  let time: String
  var body: some View {
    Text("来源：自在队服务器 · " + (time.contains("T") ? displayTime(time) + " 北京时间" : time)).font(
      .system(size: 13)
    ).foregroundStyle(.secondary).textSelection(.enabled)
  }
}
enum Palette {
  static let green = Color(red: 23 / 255, green: 61 / 255, blue: 50 / 255)
  static let cream = Color(red: 245 / 255, green: 243 / 255, blue: 235 / 255)
}
