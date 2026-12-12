import Foundation
import Security

public protocol SessionVault: Sendable {
    func read() throws -> Data?
    func write(_ data: Data?) throws
}
public struct KeychainVault: SessionVault {
    public init() {}
    private var query: [String: Any] { [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "cn.goodsilk.zzdoa.ios.session", kSecAttrAccount as String: "current"] }
    public func read() throws -> Data? {
        var q = query; q[kSecReturnData as String] = true; q[kSecMatchLimit as String] = kSecMatchLimitOne
        var value: CFTypeRef?; let status = SecItemCopyMatching(q as CFDictionary, &value)
        if status == errSecItemNotFound { return nil }
        guard status == errSecSuccess else { throw ClientError.storage(status) }
        // Background upload restoration must read the revocable session after the first device unlock.
        #if os(iOS)
        let migrated=SecItemUpdate(query as CFDictionary,[kSecAttrAccessible as String:kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly] as CFDictionary)
        guard migrated==errSecSuccess else{throw ClientError.storage(migrated)}
        #endif
        return value as? Data
    }
    public func write(_ data: Data?) throws {
        guard let data else {
            let status = SecItemDelete(query as CFDictionary)
            guard status == errSecSuccess || status == errSecItemNotFound else { throw ClientError.storage(status) }; return
        }
        let attributes: [String: Any] = [kSecValueData as String: data, kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly]
        var status = SecItemUpdate(query as CFDictionary, attributes as CFDictionary)
        if status == errSecItemNotFound { status = SecItemAdd(query.merging(attributes) { _, new in new } as CFDictionary, nil) }
        guard status == errSecSuccess else { throw ClientError.storage(status) }
    }
}
private struct StoredCookie: Codable { let value: String; let expires: Date; var persistent: Bool? = nil
    var reviewEnvironment: Bool? = nil
    var usable: Bool { persistent == true || expires > Date() }
}
public struct SessionContext: Sendable, Equatable {
    fileprivate let owner: String
    fileprivate let revision: Int
}

public protocol HTTPTransport: Sendable {
    func send(_ request: URLRequest, file: URL?) async throws -> (Data, HTTPURLResponse)
}
private final class NoRedirect: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) { completionHandler(nil) }
}
public final class URLSessionTransport: HTTPTransport, @unchecked Sendable {
    private let session: URLSession
    public init() {
        let c = URLSessionConfiguration.ephemeral
        c.httpCookieStorage = nil; c.httpShouldSetCookies = false; c.urlCredentialStorage = nil; c.urlCache = nil
        c.timeoutIntervalForRequest = 40; c.timeoutIntervalForResource = 900
        session = URLSession(configuration: c, delegate: NoRedirect(), delegateQueue: nil)
    }
    deinit { session.invalidateAndCancel() }
    public func send(_ request: URLRequest, file: URL?) async throws -> (Data, HTTPURLResponse) {
        let result: (Data, URLResponse)
        if let file {
            #if os(iOS)
            if request.url?.path.contains("/transfer/parts/")==true {return try await BackgroundUploads.shared.send(request,file:file)}
            #endif
            result = try await session.upload(for: request, fromFile: file)
        }
        else { result = try await session.data(for: request) }
        guard let response = result.1 as? HTTPURLResponse else { throw ClientError.invalidResponse }
        return (result.0, response)
    }
}

public actor APIClient {
    public static let origin = URL(string: "https://zzd.goodsilk.cn")!
    private let transport: any HTTPTransport
    private let vault: any SessionVault
    private var cookie: StoredCookie?
    private var csrf = ""
    private var revision = 0
    public private(set) var member: Member?
    public private(set) var reviewEnvironment = false
    public init(transport: any HTTPTransport = URLSessionTransport(), vault: any SessionVault = KeychainVault()) {
        self.transport = transport; self.vault = vault
        if let data = try? vault.read(), let saved = try? JSONDecoder().decode(StoredCookie.self, from: data), saved.usable { cookie = saved; reviewEnvironment = saved.reviewEnvironment == true }
    }
    private func clear() throws {
        #if os(iOS)
        BackgroundUploads.shared.cancelAll()
        #endif
        revision += 1; member = nil; csrf = ""; cookie = nil; reviewEnvironment=false; try vault.write(nil) }
    public func login(name: String, password: String, reviewEnvironment: Bool = false) async throws -> Member {
        try clear(); self.reviewEnvironment=reviewEnvironment; let generation = revision
        do {
            _ = try await request("/auth/login", method: "POST", body: .object(["loginName": .string(name), "password": .string(password), "rememberDevice": .bool(true)]))
            guard generation == revision else { throw ClientError.sessionChanged }
            return try await me()
        } catch { if generation == revision { try clear() }; throw error }
    }
    public func me() async throws -> Member {
        let generation = revision
        let value = try await request("/auth/me")
        let identity = try value.decode(Member.self)
        guard generation == revision else { throw ClientError.sessionChanged }
        guard let token = value["csrfToken"].text, !token.isEmpty else { throw ClientError.invalidResponse }
        if let member, member.memberId != identity.memberId { try clear(); throw ClientError.sessionChanged }
        member = identity; csrf = token; return identity
    }
    /// Promote this device only after the server acknowledges the revocable until-logout policy.
    public func rememberDevice() async throws {
        guard let cookie, cookie.persistent != true else { return }
        let value = try await request("/auth/remember", method: "POST", body: .object([:]))
        guard value.s("sessionPolicy") == "until_logout" else { throw ClientError.invalidResponse }
    }
    public func logout() async throws {
        do { _ = try await request("/auth/logout", method: "POST") }
        catch { try clear(); throw error }
        try clear()
    }
    public func requireOwner(_ owner: String) throws { guard member?.memberId == owner else { throw ClientError.sessionChanged } }
    public func context(for owner: String) throws -> SessionContext { try requireOwner(owner); return SessionContext(owner: owner, revision: revision) }
    public func requireContext(_ context: SessionContext) throws { guard context.revision == revision, context.owner == member?.memberId else { throw ClientError.sessionChanged } }
    public func request(_ path: String, method: String = "GET", body: JSON? = nil, query: [String: String] = [:], file: URL? = nil, session: SessionContext? = nil) async throws -> JSON {
        if let session { try requireContext(session) }
        guard path.hasPrefix("/"), !path.hasPrefix("//"), !path.contains("?"), !path.contains("#"), !path.contains("%"), !path.contains("\\"), !path.split(separator: "/").contains("..") else { throw ClientError.invalidPath }
        var c = URLComponents(url: Self.origin, resolvingAgainstBaseURL: false)!
        c.path = (reviewEnvironment ? "/app-review/api/v1" : "/api/v1") + path
        if !query.isEmpty { c.queryItems = query.sorted { $0.key < $1.key }.map { URLQueryItem(name: $0.key, value: $0.value) } }
        guard let url = c.url else { throw ClientError.invalidPath }
        var req = URLRequest(url: url); req.httpMethod = method
        req.setValue(Self.origin.absoluteString, forHTTPHeaderField: "Origin")
        if let cookie, cookie.usable { req.setValue("zzd_session=" + cookie.value, forHTTPHeaderField: "Cookie") }
        if method != "GET" && path != "/auth/login" {
            guard !csrf.isEmpty, member != nil else { throw APIError(status: 401, code: "LOGIN_REQUIRED", message: "请重新登录") }
            req.setValue(csrf, forHTTPHeaderField: "X-CSRF-Token")
        }
        if file != nil { req.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type"); req.timeoutInterval = 900 }
        else if method != "GET" { req.setValue("application/json", forHTTPHeaderField: "Content-Type"); req.httpBody = try JSONEncoder().encode(body ?? .object([:])) }
        let generation = revision
        let (data, response) = try await transport.send(req, file: file)
        guard generation == revision else { throw ClientError.sessionChanged }
        guard let responseURL = response.url, responseURL.host == Self.origin.host, responseURL.scheme == "https" else { throw ClientError.invalidResponse }
        if response.statusCode == 401 {
            do { try clear() }
            catch { throw APIError(status: 401, code: "SESSION_CLEAR_FAILED", message: "会话已过期，本机安全会话清理失败，请重新登录") }
        }
        guard !(300..<400).contains(response.statusCode) else { throw ClientError.invalidResponse }
        let value = try? JSONDecoder().decode(JSON.self, from: data)
        guard (200..<300).contains(response.statusCode) else {
            throw APIError(status: response.statusCode, code: value?["code"].text ?? "HTTP_ERROR", message: value?["message"].text ?? "读取失败，请重试")
        }
        guard let value else { throw ClientError.invalidResponse }
        let headers = response.allHeaderFields.reduce(into: [String: String]()) { if let key = $1.key as? String, let value = $1.value as? String { $0[key] = value } }
        for incoming in HTTPCookie.cookies(withResponseHeaderFields: headers, for: Self.origin) where incoming.name == "zzd_session" {
            guard incoming.isSecure, incoming.isHTTPOnly, incoming.domain == Self.origin.host, incoming.path == "/" else { throw ClientError.invalidResponse }
            guard let expires = incoming.expiresDate else { throw ClientError.invalidResponse }
            cookie = expires > Date() ? StoredCookie(value: incoming.value, expires: expires, persistent: value.s("sessionPolicy") == "until_logout" || (cookie?.value == incoming.value && cookie?.persistent == true), reviewEnvironment:reviewEnvironment) : nil
            do { try vault.write(try cookie.map { try JSONEncoder().encode($0) }) }
            catch { cookie = nil; csrf = ""; member = nil; revision += 1; throw error }
        }
        if value.s("sessionPolicy") == "until_logout", var current = cookie, current.persistent != true {
            current.persistent = true
            try vault.write(try JSONEncoder().encode(current))
            cookie = current
        }
        return value
    }
}
