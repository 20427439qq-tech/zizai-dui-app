import Foundation

public struct ReleaseNote: Decodable, Identifiable, Sendable {
    public let versionCode: Int
    public let versionName: String
    public let date: String
    public let notes: [String]
    public var id: Int { versionCode }
}
public struct ReleaseNotesCatalog: Sendable {
    public let android: [ReleaseNote]
    public let ios: [ReleaseNote]
    /// Same as APK: the first recorded release is the baseline, subsequent records are updates.
    public var updateCount: Int { max(0,android.count + ios.count - 1) }
    private struct Envelope: Decodable { let packageName: String; let history: [ReleaseNote] }
    private static func decode(_ data: Data, package: String) throws -> [ReleaseNote] {
        let source = try JSONDecoder().decode(Envelope.self,from:data)
        guard source.packageName == package, !source.history.isEmpty else { throw ClientError.invalidResponse }
        var previous = Int.max
        var names = Set<String>()
        for row in source.history {
            guard row.versionCode > 0, row.versionCode < previous,
                  row.versionName.range(of:#"^\d+\.\d+\.\d+$"#,options:.regularExpression) != nil,
                  names.insert(row.versionName).inserted, ParityContract.validDate(row.date),
                  !row.notes.isEmpty, row.notes.count <= 30,
                  row.notes.allSatisfy({ !$0.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty && $0.count <= 1000 })
            else { throw ClientError.invalidResponse }
            previous = row.versionCode
        }
        return source.history
    }
    public init(android: Data, ios: Data, installedVersion: String, installedBuild: Int) throws {
        self.android = try Self.decode(android,package:"cn.goodsilk.zzdoa")
        self.ios = try Self.decode(ios,package:"cn.goodsilk.zzdoa.ios").filter { $0.versionCode <= installedBuild }
        guard self.ios.first?.versionCode == installedBuild,
              self.ios.first?.versionName == installedVersion else {
            throw ClientError.notReady("当前版本缺少更新说明，请重新构建完整安装包")
        }
    }
}
