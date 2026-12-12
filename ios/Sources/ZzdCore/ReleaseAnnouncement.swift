import Foundation
public struct ReleaseAnnouncement {
 public let platform: String
 public let version: String
 public let publishedAt: String
 public let notes: [String]
 public init(message: JSON) throws {
  let n=message["releaseNotice"]
  guard message.yes("senderIsBot"), ["android","ios"].contains(n.s("platform")),
        (n["versionCode"].int ?? 0)>0,
        n.s("versionName").range(of: #"^\d+\.\d+\.\d+$"#,options:.regularExpression) != nil,
        let rows=n["releaseNotes"].rows, !rows.isEmpty, rows.count<=30,
        rows.allSatisfy({$0.text?.isEmpty == false && ($0.text?.count ?? 0)<=1000})
  else {throw ClientError.invalidResponse}
  platform=n.s("platform");version=n.s("versionName");publishedAt=n.s("publishedAt");notes=rows.compactMap(\.text)
 }
}
