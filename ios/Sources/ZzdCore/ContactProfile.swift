import Foundation

public struct ContactProfile: Codable, Sendable, Identifiable {
    public var id: String { memberId }
    public let memberId: String
    public let studentNo: String
    public let name: String
    public let title: String?
    public let phone: String?
    public let address: String?
    public let updatedAt: String?
    public let active: Bool
    public var incomplete: Bool {
        (phone ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
        (address ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
}
public struct ContactResponse: Decodable, Sendable { public let member: ContactProfile; public let canEdit: Bool }
public struct ContactEdit: Sendable {
    public let requestID: String
    public let profile: ContactProfile
    public let phone: String
    public let address: String
    public init(requestID: String = UUID().uuidString.lowercased(), profile: ContactProfile, phone: String, address: String) { self.requestID = requestID; self.profile = profile; self.phone = phone; self.address = address }
    public var body: JSON { .object(["clientRequestId": .string(requestID), "phone": .string(phone), "address": .string(address), "expectedUpdatedAt": profile.updatedAt.map(JSON.string) ?? .null]) }
    public func validate() throws {
        let p = phone.trimmingCharacters(in: .whitespacesAndNewlines)
        guard phone.utf16.count <= 40, address.utf16.count <= 1500 else { throw ClientError.notReady("电话最多40字，地址最多1500字") }
        guard ![phone, address].contains(where: { $0.unicodeScalars.contains { (0...8).contains($0.value) || (11...12).contains($0.value) || (14...31).contains($0.value) || $0.value == 127 } }) else { throw ClientError.notReady("联系方式包含不支持的控制字符") }
        guard p.isEmpty || p.range(of: #"^[+\d ()-]{3,40}$"#, options: .regularExpression) != nil else { throw ClientError.notReady("联系电话格式不正确") }
    }
}
