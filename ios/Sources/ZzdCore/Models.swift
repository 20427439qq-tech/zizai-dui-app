import Foundation

public enum ClientError: LocalizedError {
    case invalidResponse, sessionChanged, invalidPath, archiveUnverified, notReady(String), storage(OSStatus)
    public var errorDescription: String? {
        switch self {
        case .invalidResponse: return "服务响应无效，请重新读取"
        case .sessionChanged: return "登录身份已变化，请重新打开页面"
        case .invalidPath: return "请求地址不正确"
        case .archiveUnverified: return "服务器尚未确认文件归档，草稿已保留"
        case .notReady(let message): return message
        case .storage: return "无法保存安全登录状态，请重新登录"
        }
    }
}
public struct APIError: Error, LocalizedError {
    public let status: Int
    public let code: String
    public let message: String
    public init(status: Int, code: String, message: String) {
        self.status = status; self.code = code; self.message = message
    }
    public var errorDescription: String? { message }
}

/// A JSON boundary preserving signed Int64 values; fractional values use Double.
/// Missing fields remain nil and required collections are validated explicitly.
public enum JSON: Codable, Sendable, Equatable {
    case object([String: JSON]), array([JSON]), string(String), integer(Int64), number(Double), bool(Bool), null
    public init(from decoder: Decoder) throws {
        let c = try decoder.singleValueContainer()
        if c.decodeNil() { self = .null }
        else if let x = try? c.decode(Bool.self) { self = .bool(x) }
        else if let x = try? c.decode(String.self) { self = .string(x) }
        else if let x = try? c.decode(Int64.self) { self = .integer(x) }
        else if let x = try? c.decode(Double.self) { self = .number(x) }
        else if let x = try? c.decode([String: JSON].self) { self = .object(x) }
        else { self = .array(try c.decode([JSON].self)) }
    }
    public func encode(to encoder: Encoder) throws {
        var c = encoder.singleValueContainer()
        switch self {
        case .object(let x): try c.encode(x)
        case .array(let x): try c.encode(x)
        case .string(let x): try c.encode(x)
        case .integer(let x): try c.encode(x)
        case .number(let x): try c.encode(x)
        case .bool(let x): try c.encode(x)
        case .null: try c.encodeNil()
        }
    }
    public subscript(_ key: String) -> JSON { if case .object(let x) = self { return x[key] ?? .null }; return .null }
    public var text: String? { if case .string(let x) = self { return x }; return nil }
    public var number: Double? { switch self { case .number(let x): return x; case .integer(let x): return Double(x); default: return nil } }
    public var int: Int? { switch self { case .integer(let x): return Int(exactly: x); case .number(let x): return Int(exactly: x); default: return nil } }
    public var flag: Bool? { if case .bool(let x) = self { return x }; return nil }
    public var rows: [JSON]? { if case .array(let x) = self { return x }; return nil }
    public func requiredRows(idKey: String? = nil) throws -> [JSON] {
        guard let rows else { throw ClientError.invalidResponse }
        if let idKey {
            let ids = rows.compactMap { $0[idKey].text }.filter { !$0.isEmpty }
            guard ids.count == rows.count, Set(ids).count == rows.count else { throw ClientError.invalidResponse }
        }
        return rows
    }
    public var identity: String { for key in ["messageId", "photoId", "coverId", "jobId", "requestId", "id", "assignmentId", "attachmentId", "activityId", "conversationId", "memberId", "key", "type", "code"] { if let id = self[key].text, !id.isEmpty { return id } }; return fingerprint }
    public func decode<T: Decodable>(_ type: T.Type) throws -> T { try JSONDecoder().decode(type, from: JSONEncoder().encode(self)) }
    public static func body(_ values: [String: String]) -> JSON { .object(values.mapValues(JSON.string)) }
}

public struct Member: Codable, Sendable, Equatable {
    public let memberId: String
    public let studentNo: String
    public let name: String
    public let isTest: Bool
    public let isSuperadmin: Bool?
    public let canManagePasswords: Bool?
    public let passwordChangeRequired: Bool?
}
public struct Checkins: Decodable, Sendable {
    public let date: String
    public let deadline: String
    public let source: String
    public let serverTime: String
    public let assignmentClock: AssignmentClock?
    public let items: [CheckinItem]
}
public struct AssignmentClock: Decodable, Sendable { public let zoneId: String? }
public struct CheckinItem: Decodable, Sendable, Identifiable {
    public var id: String { type }
    public let type: String
    public let typeName: String
    public let status: String
    public let submissionId: String?
    public let homeworkLeave: String?
    public let verification: CheckinVerification?
    public var isSubmitted: Bool { status != "missing" && submissionId?.isEmpty == false }
    public var isQualified: Bool { verification?.qualified == true }
    public var statusLabel: String {
        if homeworkLeave?.isEmpty == false && !isSubmitted { return "已请假 · 免打卡" }
        if let verification { return verification.label }
        switch status {
        case "on_time": return isSubmitted ? "已提交" : "待确认"
        case "late": return isSubmitted ? "迟交 · 乐捐保留" : "待确认"
        case "missing": return "待提交"
        case "pending": return "微信作业已归档 · 等待考核核对"
        default: return "待确认"
        }
    }
}
public struct DraftFile: Codable, Sendable, Equatable, Identifiable {
    public let id: String
    public let name: String
    public let contentType: String
    public let byteSize: Int64
    public let sha256: String
    public let relativePath: String
    public let homeworkPrepared: Bool?
    public init(id: String, name: String, contentType: String, byteSize: Int64, sha256: String, relativePath: String, homeworkPrepared: Bool? = nil) {
        self.id = id; self.name = name; self.contentType = contentType; self.byteSize = byteSize; self.sha256 = sha256; self.relativePath = relativePath
        self.homeworkPrepared = homeworkPrepared
    }
    public var assetKind: String {
        if contentType.hasPrefix("image/") { return "photo" }
        if contentType.hasPrefix("video/") { return "source_video" }
        if contentType.hasPrefix("audio/") { return "audio" }
        return "document"
    }
}
public struct UploadDraft: Codable, Sendable, Identifiable {
    public let id: String
    public let owner: String
    public let date: String
    public let type: String
    public var title: String
    public var files: [DraftFile]
    public var submissionId: String?
    public var archived: Bool
    public var actionID: String? = nil
    public var actionFingerprint: String? = nil
    public var quotedMessage: JSON? = nil
    public var dailyNoteFingerprint: String? = nil
    public var stepProofID: String? = nil
}
public struct AttachmentState: Codable, Sendable {
    public let status: String
    public let byteSize: Int64?
    public let sha256: String?
    public let sourceByteSize: Int64?
    public let sourceSha256: String?
    public init(status: String, byteSize: Int64?, sha256: String?, sourceByteSize: Int64? = nil, sourceSha256: String? = nil) {
        self.status = status; self.byteSize = byteSize; self.sha256 = sha256; self.sourceByteSize = sourceByteSize; self.sourceSha256 = sourceSha256
    }
    public func verify(_ file: DraftFile) throws {
        guard status == "archived", (sourceByteSize ?? byteSize) == file.byteSize,
              (sourceSha256 ?? sha256) == file.sha256 else { throw ClientError.archiveUnverified }
    }
}
public func safeID(_ value: String) throws -> String {
    guard !value.isEmpty, value.count <= 100, value.allSatisfy({ $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "-") }) else { throw ClientError.invalidPath }
    return value
}
public func displayTime(_ raw: String?, zoneID: String = "Asia/Shanghai") -> String {
    guard let raw, let zone = TimeZone(identifier: zoneID) else { return "待确认" }
    let parser = ISO8601DateFormatter()
    parser.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    var date = parser.date(from: raw)
    if date == nil { parser.formatOptions = [.withInternetDateTime]; date = parser.date(from: raw) }
    guard let date else { return "待确认" }
    let format = DateFormatter(); format.locale = Locale(identifier: "zh_CN"); format.timeZone = zone; format.dateFormat = "yyyy-MM-dd HH:mm:ss"
    return format.string(from: date)
}
