import Foundation

public struct CheckinVerification: Decodable, Sendable {
    public let status: String
    public let reason: String
    public var qualified: Bool { status == "passed" }
    public var failed: Bool { status == "failed" }
    public var pending: Bool { status == "pending" }
    public var symbol: String { qualified ? "✓" : failed ? "✕" : pending ? "?" : "" }
    public var label: String { status == "processing" ? "正在解析并核验" : reason.isEmpty ? "待核验" : reason }
    public init(status: String, reason: String) { self.status = status; self.reason = reason }
}
