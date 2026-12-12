import Foundation

/// Retains an unconfirmed UI action across relaunches, scoped to the original account.
/// Uploads and messages use their own persisted draft identities instead.
public final class PendingMutations: @unchecked Sendable {
  public struct Token: Sendable {
    public let key: String
    fileprivate let draft: UploadDraft
  }
  private let store: DraftStore
  private let lock = NSLock()
  public init(store: DraftStore) { self.store = store }
  public func begin(owner: String, path: String, method: String, body: JSON) throws -> Token {
    lock.lock()
    defer { lock.unlock() }
    guard case .object(var fields) = body,
      let supplied = fields.removeValue(forKey: "clientRequestId")?.text
    else { throw ClientError.invalidResponse }
    _ = try safeID(supplied)
    let type = method + " " + path + " " + JSON.object(fields).fingerprint
    var draft = try store.loadOrCreate(owner: owner, date: "pending-mutation", type: type)
    if draft.title.isEmpty {
      draft.title = supplied
      try store.save(draft)
    }
    return Token(key: draft.title, draft: draft)
  }
  public func complete(_ token: Token) throws {
    lock.lock()
    defer { lock.unlock() }
    let d = token.draft
    let current = try store.loadOrCreate(owner: d.owner, date: d.date, type: d.type)
    guard current.id == d.id, current.title == token.key else { return }
    _ = try store.clear(current)
  }
}
