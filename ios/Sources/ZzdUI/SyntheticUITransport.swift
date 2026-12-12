#if DEBUG
  import Foundation
  import CryptoKit
  import UniformTypeIdentifiers
  import ZzdCore
  #if os(iOS)
    import UIKit
  #endif

  struct EmptyVault: SessionVault {
    func read() throws -> Data? { nil }
    func write(_ data: Data?) throws {}
  }
  /// Entirely local fixtures. This transport has no URLSession and cannot reach production.
  enum SyntheticAsset {
    static let document = Data("Synthetic chat document.\n".utf8)
    static let bytes: Data = {
      #if os(iOS)
        return UIGraphicsImageRenderer(size: CGSize(width: 800, height: 480)).pngData { ctx in
          UIColor(red: 0.83, green: 0.9, blue: 0.95, alpha: 1).setFill()
          ctx.fill(CGRect(x: 0, y: 0, width: 800, height: 480))
          UIColor(red: 0.89, green: 0.67, blue: 0.3, alpha: 1).setFill()
          ctx.cgContext.fillEllipse(in: CGRect(x: 610, y: 45, width: 90, height: 90))
          UIColor(red: 0.2, green: 0.4, blue: 0.34, alpha: 1).setFill()
          let p = UIBezierPath()
          p.move(to: CGPoint(x: 0, y: 330))
          p.addLine(to: CGPoint(x: 240, y: 150))
          p.addLine(to: CGPoint(x: 470, y: 350))
          p.addLine(to: CGPoint(x: 650, y: 200))
          p.addLine(to: CGPoint(x: 800, y: 330))
          p.addLine(to: CGPoint(x: 800, y: 480))
          p.addLine(to: CGPoint(x: 0, y: 480))
          p.close()
          p.fill()
          ("合成活动 · 界面验收" as NSString).draw(
            at: CGPoint(x: 40, y: 390),
            withAttributes: [
              .font: UIFont.systemFont(ofSize: 36, weight: .semibold),
              .foregroundColor: UIColor.white,
            ])
        }
      #else
        return Data("synthetic-media".utf8)
      #endif
    }()
    static var sha: String { SHA256.hash(data: bytes).map { String(format: "%02x", $0) }.joined() }
    static var metadata: JSON {
      .object([
        "originalName": .string("合成活动.png"), "contentType": .string("image/png"),
        "byteSize": .integer(Int64(bytes.count)), "sha256": .string(sha), "hasPreview": .bool(true),
        "previewAvailable": .bool(true), "status": .string("archived"),
      ])
    }
  }
  actor SyntheticBytesStore {
    static let shared = SyntheticBytesStore()
    private var files: [String: Data] = [:]
    func set(_ id: String, _ data: Data) { files[id] = data }
    func get(_ id: String) -> Data {
      if id == "synthetic-chat-document" { return SyntheticAsset.document }
      return files[id] ?? SyntheticAsset.bytes
    }
  }
  struct SyntheticAssetDownloader: AssetDownloader {
    func download(_ url: URL) async throws -> (URL, HTTPURLResponse) {
      guard url.host == "goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com",
        url.path.hasPrefix("/synthetic-only/")
      else { throw ClientError.invalidPath }
      let bytes = await SyntheticBytesStore.shared.get(url.lastPathComponent)
      let f = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
      try bytes.write(to: f)
      return (f, HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: nil)!)
    }
  }
  actor SyntheticUITransport: HTTPTransport {
    private var financeExpenseStatus="pending"
    private var loggedIn: Bool
    init(loggedIn: Bool = true) { self.loggedIn = loggedIn }
    private let owner = "synthetic-ui-member"
    private let stamp = "2026-10-19T12:00:00Z"
    private var reviewReceipt: JSON {
      .body(["id":"synth-pending","name":"合成队友乙","kind":"sponsorship","content":"合成赞助凭证","status":"pending"])
        .adding(["amountCents":.integer(50000),"createdAt":.string(stamp),"canDecide":.bool(true),
         "receiptAsset":SyntheticAsset.metadata.adding(["attachmentId":.string("synthetic-finance-receipt"),"originalName":.string("合成凭证.png")])])
    }
    private var phone = "", address = ""
    private var updatedAt: String?
    private var messages: [JSON] = []
    private var favorites: Set<String> = []
    private var groupName = "自在队全员群 · 合成"
    private var announcement = "一起记录每日成长。这里的成员、消息、作业和账本均为合成数据。"
    private var groupRevision = 1
    private var registration: JSON = .null
    private var photos: [JSON] = []
    private var memoryItems: [JSON] = [
      .body([
        "id": "memory-a", "body": "我希望记录每周读书与练字。", "visibility": "group",
        "sourceDate": "2026-10-18", "sourceLabel": "合成作业",
      ]).adding(["revision": .integer(1), "edited": .bool(false)])
    ]
    private var preferences = JSON.object([
      "revision": .integer(1), "assignmentEnabled": .bool(true), "groupEnabled": .bool(true),
      "privateEnabled": .bool(false), "groupCare": .bool(true), "privateCare": .bool(false),
    ])
    private var prompt = "秋日山林，温暖清晰的活动记录，主题示意。"
    private var promptRevision = 0
    private var jobs: [JSON] = []
    private var savedResponses: [String: JSON] = [:]
    private var attachments: [String: JSON] = [:]
    private var submissions: [String: JSON] = [:]
    private var submissionAssets: [String: [String]] = [:]
    private var requests: [JSON] = []
    private var sundayLeaveSubmitted = false
    private var sundayLeaveCategory = "other"
    private var trips: [JSON] = []
    private var homeworkState = "needs_confirmation"
    private var manualCheckinState = "pending"
    private var teamCheckinReads = 0
    private var manualCheckinDate = "2026-11-19"
    private var manualCheckinDetailActive = false
    private var homeworkRevision = 1
    private var cancelled = false
    private var registered: Bool { registration != .null }
    private func member(_ id: String, _ name: String, _ no: String, bot: Bool = false) -> JSON {
      .body([
        "memberId": id, "name": name, "studentNo": no, "title": bot ? "AI助手" : "自在队成员", "phone": "",
        "address": "",
      ]).adding([
        "active": .bool(true), "isBot": .bool(bot),
        "role": .string(id == owner ? "owner" : "member"),
      ])
    }
    private func own() -> JSON {
      member(owner, "合成测试成员", "01").adding([
        "phone": .string(phone), "address": .string(address),
        "updatedAt": updatedAt.map(JSON.string) ?? .null,
      ])
    }
    private var members: [JSON] {
      [own(), member("synthetic-a", "合成队友甲", "02"), member("synthetic-b", "合成队友乙", "03")]
    }
    private var bots: [JSON] {
      [
        member("synthetic-bot", "自在拾光", "AI", bot: true),
        member("synthetic-finance", "自在账房", "AI", bot: true),
      ]
    }
    private func clock() -> JSON {
      .body([
        "zoneId": "Asia/Shanghai", "minimumStartsOn": "2026-10-19", "countryName": "中国",
        "zoneName": "北京时间",
      ]).adding(["offsetMinutes": .integer(480)])
    }
    private func activity() -> JSON {
      let base = JSON.body([
        "activityId": "synthetic-activity", "title": "合成秋日共学", "startDate": "2026-10-25",
        "endDate": "2026-10-26", "location": "合成山林书院",
        "arrivalAt": "2026-10-25T09:00:00.000Z", "arrivalAddress": "合成山林书院正门",
        "description": "一起读书、散步与分享。用于检查日期、地点、长文字、封面及报名人数；不会发布真实活动。",
        "signupDeadline": "2026-10-24T14:00:00Z", "status": cancelled ? "cancelled" : "upcoming",
        "updatedAt": stamp,
      ])
      var attendees = [
        member("synthetic-a", "合成队友甲", "02").adding([
          "adultCount": .integer(2), "childCount": .integer(1),
        ])
      ]
      if registered {
        attendees.append(
          own().adding([
            "adultCount": registration["adultCount"], "childCount": registration["childCount"],
          ]))
      }
      let adults = 2 + (registration["adultCount"].int ?? 0)
      let children = 1 + (registration["childCount"].int ?? 0)
      let totals = JSON.object([
        "memberCount": .integer(registered ? 2 : 1), "adultCount": .integer(Int64(adults)),
        "childCount": .integer(Int64(children)), "totalCount": .integer(Int64(adults + children)),
      ])
      let cover = SyntheticAsset.metadata.adding([
        "coverId": .string("synthetic-cover"), "variant": .integer(0), "generatedBy": .string("ai"),
      ])
      return base.adding([
        "cover": cover, "registered": .bool(registered), "canRegister": .bool(!cancelled),
        "canManage": .bool(true), "cancelled": .bool(cancelled), "capacity": .integer(30),
        "registrationCount": .integer(registered ? 2 : 1),
        "photoCount": .integer(Int64(photos.count)), "photoUploaderCount": .integer(2),
        "myRegistration": registration, "revision": .integer(1), "attendees": .array(attendees),
        "registrationTotals": totals,
        "leaveCount": .integer(1),
        "roomTotals": .object(["kingCount": .integer(1), "twinCount": .integer(0), "sharedCount": .integer(1)]),
      ])
    }
    private func seed() {
      if !messages.isEmpty { return }
      let longChat = ProcessInfo.processInfo.arguments.contains("--synthetic-long-chat")
      let videoReturn = ProcessInfo.processInfo.arguments.contains("--chat-video-return-ui")
      let messageCount = longChat ? 50 : (videoReturn ? 14 : 4)
      for i in 1...messageCount {
        let sender = i == 3 ? owner : i == 4 ? "synthetic-bot" : "synthetic-a"
        let name = i == 3 ? "合成测试成员" : i == 4 ? "自在拾光" : "合成队友甲"
        var text =
          i == 4 ? "收到你的记录，我们继续积累。" : i == 2 ? "这份图片仅用于界面验收。" : "一起记录今天的成长。此处为合成数据，不发送真实消息。"
        if longChat {
          text = "第\(i)条合成消息\n" + String(repeating: "长消息布局验证，仅本机合成数据。\n", count: i == 50 ? 60 : 5)
          if i == 50 { text += "最新合成消息 · 第50条 · 结束" }
        }
        if videoReturn { text = "合成群聊消息第\(i)条，仅用于验证返回位置。" }
        let base = JSON.body([
          "messageId": "synthetic-message-\(i)", "senderId": sender, "senderName": name,
          "senderStudentNo": i == 3 ? "01" : "02", "text": text, "createdAt": stamp,
          "messageCode": "\(1000+i)",
        ])
        let assets: [JSON]
        if i == 4 && ProcessInfo.processInfo.arguments.contains("--chat-document-ui") {
          let bytes = SyntheticAsset.document
          assets = [JSON.body([
            "attachmentId": "synthetic-chat-document", "originalName": "合成群聊文档.txt",
            "contentType": "text/plain", "status": "archived",
            "sha256": SHA256.hash(data: bytes).map { String(format: "%02x", $0) }.joined(),
          ]).adding(["byteSize": .integer(Int64(bytes.count))])]
        } else if videoReturn && i == 8 {
          assets = [SyntheticAsset.metadata.adding([
            "attachmentId": .string("synthetic-chat-video"),
            "originalName": .string("历史视频.mp4"),
            "contentType": .string("video/mp4"),
          ])]
        } else {
          assets = i == 2
            ? [SyntheticAsset.metadata.adding(["attachmentId": .string("synthetic-asset")])] : []
        }
        let quote: JSON =
          i == 3
          ? .body(["messageId": "synthetic-message-1", "senderName": "合成队友甲", "text": "一起记录今天的成长。"])
          : .null
        messages.append(
          base.adding([
            "seq": .integer(Int64(i)), "readCount": .integer(2), "senderIsBot": .bool(i == 4),
            "attachments": .array(assets), "reply": quote,
          ]))
      }
      if ProcessInfo.processInfo.arguments.contains("--synthetic-release-notice") {
        messages.append(JSON.body(["messageId":"synthetic-release-notice","senderId":"synthetic-bot","senderName":"自在拾光","text":"【自在拾光 · 升级说明】\niOS v0.2.11\n大家好，这次更新已准备好。","createdAt":stamp]).adding(["seq":.integer(5),"senderIsBot":.bool(true),"releaseNotice":.body(["platform":"ios","versionName":"0.2.11","publishedAt":stamp]).adding(["versionCode":.integer(13),"releaseNotes":.array([.string("自在拾光在群里发送升级说明，同版不重复。")])])]))
      }
      if ProcessInfo.processInfo.arguments.contains("--synthetic-media-receipt") {
        // Some image metadata includes a sub-second duration; photos must never show a timer.
        for (seq, video) in [(5, false), (6, true)] {
          let asset = SyntheticAsset.metadata.adding([
            "attachmentId": .string("synthetic-receipt-\(seq)"),
            "originalName": .string(video ? "合成视频.mp4" : "合成照片.png"),
            "contentType": .string(video ? "video/mp4" : "image/png"),
            "durationMillis": .integer(video ? 65000 : 250),
            "width": .integer(video ? 400 : 300), "height": .integer(video ? 300 : 400),
          ])
          messages.append(JSON.body([
            "messageId": "synthetic-message-\(seq)", "senderId": owner,
            "senderName": "合成测试成员", "text": "", "createdAt": stamp,
          ]).adding([
            "seq": .integer(Int64(seq)), "readCount": .integer(video ? 2 : 0),
            "attachments": .array([asset]),
          ]))
        }
      }
      for i in 1...4 {
        photos.append(
          SyntheticAsset.metadata.adding([
            "photoId": .string("synthetic-photo-\(i)"),
            "photoDate": .string(i < 3 ? "2026-10-18" : "2026-10-19"),
            "uploaderName": .string(i < 3 ? "合成队友甲" : "合成测试成员"), "uploadedAt": .string(stamp),
            "canDelete": .bool(true),
          ]))
      }
    }
    func send(_ request: URLRequest, file: URL?) async throws -> (Data, HTTPURLResponse) {
      guard let url = request.url, url.host == "zzd.goodsilk.cn", url.scheme == "https",
        url.path.hasPrefix("/api/v1/")
      else { throw ClientError.invalidPath }
      seed()
      let path = String(url.path.dropFirst("/api/v1".count))
      let method = request.httpMethod ?? "GET"
      let b = (request.httpBody.flatMap { try? JSONDecoder().decode(JSON.self, from: $0) }) ?? .null
      let q = Dictionary(
        (URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []).map {
          ($0.name, $0.value ?? "")
        }, uniquingKeysWith: { $1 })
      let key = method + path + b.s("clientRequestId")
      if method != "GET", !b.s("clientRequestId").isEmpty, let cached = savedResponses[key] {
        return try response(cached, url)
      }
      var value: JSON
      if path == "/auth/me" || path == "/auth/login" {
        if path == "/auth/login" { loggedIn = true }
        guard loggedIn else {
          return try response(.body(["code": "LOGIN_REQUIRED", "message": "请登录"]), url, 401)
        }
        value = own().adding([
          "isTest": .bool(true), "isSuperadmin": .bool(true),
          "csrfToken": .string("synthetic-only"),
        ])
      } else if path == "/auth/logout" {
        loggedIn = false
        value = .object([:])
      } else if path == "/mobile/capabilities" {
        value = .object([
          "upload": .bool(true), "messages": .bool(true), "directory": .bool(true),
          "activities": .bool(true), "ledger": .bool(true),
          "assignmentGroupId": .string("synthetic-group"), "mediaCompression": .bool(true),
        ])
      } else if path == "/catalog" {
        value = .object([
          "members": .array(members), "today": .string("2026-10-19"),
          "types": .body([
            "work_plan": "工作计划", "steps": "一万步", "scripture_copy": "练字", "video_diary": "视频日记",
            "chant_audio": "诵读录音", "written_assignment": "笔头作业", "company_philosophy": "企业哲学迭代",
          ]),
        ])
      } else if path == "/social/directory" {
        value = .object(["members": .array(members)])
      } else if path.hasPrefix("/social/directory/") {
        let id = String(path.split(separator: "/").last!)
        if method == "PATCH" {
          phone = b.s("phone")
          address = b.s("address")
          updatedAt = stamp
        }
        value = .object([
          "member": members.first { $0.s("memberId") == id } ?? .null,
          "canEdit": .bool(id == owner),
        ])
      } else if path == "/social/assistants" {
        value = .object(["items": .array(bots)])
      } else if path == "/social/conversations" {
        if method == "POST" {
          value = .body(["conversationId": "synthetic-direct"])
        } else {
          value = .object([
            "items": .array([
              .body([
                "conversationId": "synthetic-group", "name": groupName, "kind": "group",
                "lastText": "合成群聊消息", "updatedAt": stamp,
              ]).adding(["lastSeq": .integer(4), "unreadCount": .integer(1)]),
              .body([
                "conversationId": "synthetic-direct", "peerMemberId": "synthetic-a",
                "name": "合成队友甲", "kind": "direct", "lastText": "点击查看私聊示例", "updatedAt": stamp,
              ]).adding(["lastSeq": .integer(4), "unreadCount": .integer(2)]),
            ])
          ])
        }
      } else if path.hasPrefix("/social/groups/") {
        if method == "PATCH" {
          if b.s("operation") == "update" {
            groupName = b.s("name")
            announcement = b.s("announcement")
          }
          groupRevision += 1
        }
        value = .object([
          "name": .string(groupName), "announcement": .string(announcement),
          "role": .string("owner"), "revision": .integer(Int64(groupRevision)),
          "fixedAllMemberGroup": .bool(path.hasSuffix("synthetic-group")),
          "disbanded": .bool(false), "members": .array(members + bots),
        ])
      } else if path == "/social/favorites" {
        value = .object([
          "items": .array(
            messages.filter { favorites.contains($0.s("messageId")) }.map {
              $0.adding(["conversationId": .string("synthetic-group")])
            })
        ])
      } else if path.hasSuffix("/assistant-context") {
        value = .object(["active": .null])
      } else if path.hasSuffix("/mentions") {
        value = .object([
          "items": .array([
            .body(["messageId": "synthetic-message-1"]),
            .body(["messageId": "synthetic-message-2"]),
          ]), "pendingCount": .integer(2),
        ])
      } else if path.hasSuffix("/message-actions") {
        let ids = Set((b["messageIds"].rows ?? []).compactMap(\.text))
        switch b.s("operation") {
        case "favorite": favorites.formUnion(ids)
        case "unfavorite": favorites.subtract(ids)
        case "hide": messages.removeAll { ids.contains($0.s("messageId")) }
        default: break
        }
        value = .body(["status": "done"])
      } else if path.hasPrefix("/social/conversations/"), path.hasSuffix("/read") {
        value = .body(["status": "done"])
      } else if path.hasSuffix("/messages") || path.hasSuffix("/context")
        || path.hasSuffix("/search")
      {
        if method == "POST" {
          let next = messages.count + 1
          let r = b.adding([
            "messageId": .string("synthetic-sent-\(next)"), "senderId": .string(owner),
            "senderName": .string("合成测试成员"), "createdAt": .string(stamp),
            "seq": .integer(Int64(next)), "readCount": .integer(0),
            "messageCode": .string(String(1000 + next)),
            "attachments": .array(
              (b["attachmentIds"].rows ?? []).compactMap { $0.text }.compactMap { attachments[$0] }),
          ])
          messages.append(r)
          value = r
        } else {
          let term = q["q"] ?? ""
          let code = q["code"] ?? ""
          let kind = q["kind"] ?? "all"
          let filtered = messages.filter {
            let assets = $0["attachments"].rows ?? []
            let haystack =
              ([$0.s("text"), $0.s("senderName")] + assets.map { $0.s("originalName") }).joined(
                separator: " ")
            let matchesKind =
              kind == "all"
              || assets.contains {
                let mime = $0.s("contentType")
                return kind == "document"
                  ? !["image/", "video/", "audio/"].contains(where: mime.hasPrefix)
                  : mime.hasPrefix(kind + "/")
              }
            return (term.isEmpty || haystack.localizedCaseInsensitiveContains(term))
              && matchesKind && (code.isEmpty || $0.s("messageCode") == code)
          }
          value = .object([
            "items": .array(filtered), "nextCursor": .null, "afterCursor": .null,
            "targetSeq": .integer(2),
          ])
        }
      } else if path == "/social/travel-countries" {
        let jp = JSON.object([
          "code": .string("JP"), "name": .string("日本"),
          "timeZones": .array([.body(["id": "Asia/Tokyo", "name": "东京"])]),
        ])
        let us = JSON.object([
          "code": .string("US"), "name": .string("美国"),
          "timeZones": .array([
            .body(["id": "America/New_York", "name": "纽约"]),
            .body(["id": "America/Los_Angeles", "name": "洛杉矶"]),
          ]),
        ])
        value = .object(["items": .array([jp, us])])
      } else if path.contains("/sunday-share") {
        let args = ProcessInfo.processInfo.arguments
        let repeatLeave = args.contains("--sunday-repeat-leave")
        if args.contains("--sunday-sharing-ui") {
          let photo = SyntheticAsset.metadata.adding([
            "attachmentId": .string("synthetic-sunday-photo"), "originalName": .string("合成合照.png"),
          ])
          let video = SyntheticAsset.metadata.adding([
            "attachmentId": .string("synthetic-sunday-video"), "originalName": .string("合成回放.mp4"),
            "contentType": .string("video/mp4"),
          ])
          let files: JSON = args.contains("--sunday-shared-files")
            ? .object(["photo": photo, "video": video]) : .object([:])
          value = .body(["mode":"sharing", "date":"2026-12-06"]).adding([
            "canManage": .bool(!args.contains("--sunday-member-view")), "files": files,
          ])
        } else if !args.contains("--sunday-leave-ui") {
          value = .body(["mode": "hidden"])
        } else {
          if method == "POST" {
            guard path.hasSuffix("/leave"), b.s("date") == "2026-12-06",
              !b.s("remarks").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
              ["other", "family_wedding", "family_funeral"].contains(b.s("reasonCategory")),
              !b.s("clientRequestId").isEmpty
            else { return try response(.body(["code":"INVALID_LEAVE", "message":"请核对专用请假内容"]), url, 400) }
            if repeatLeave && b.s("reasonCategory") == "other" && b["confirmedChargeCents"].int != 100000 {
              return try response(.body(["code":"LEAVE_CHARGE_ACK_REQUIRED", "message":"请确认乐捐金额"]), url, 409)
            }
            sundayLeaveSubmitted = true
            sundayLeaveCategory = b.s("reasonCategory")
          }
          let exempt = sundayLeaveSubmitted && sundayLeaveCategory != "other"
          value = .body(["mode":"leave", "date":"2026-12-06",
            "leaveChargeNotice":repeatLeave && !exempt ? "这将是你连续第二次请假周日分享，提交后需乐捐 1,000 元。" : ""])
            .adding(["hasLeave":.bool(sundayLeaveSubmitted), "leaveChargeExempt":.bool(exempt),
              "leaveChargeCents":.integer(repeatLeave && !exempt ? 100000 : 0)])
        }
      } else if path.contains("/homework-leaves") || path.contains("/travel-requests") {
        let travel = path.contains("travel-requests")
        if path.hasSuffix("/decision") {
          let parts = path.split(separator: "/")
          let id = String(parts[parts.count - 2])
          var rows = travel ? trips : requests
          if let i = rows.firstIndex(where: { $0.s("requestId") == id }) {
            rows[i] = rows[i].adding(["status": b["decision"], "canDecide": .bool(false)])
          }
          if travel { trips = rows } else { requests = rows }
          value = .body(["status": b.s("decision")])
        } else if path.hasSuffix("/preview") {
          value = .object([
            "options": .array(
              [
                "work_plan", "steps", "scripture_copy", "video_diary", "chant_audio",
                "weekly_sharing",
              ].map {
                .body(["type": $0, "deadlineAt": "2026-10-19T14:00:00Z"]).adding([
                  "enabled": .bool($0 != "weekly_sharing" || !ProcessInfo.processInfo.arguments.contains("--sunday-leave-ui"))
                ])
              })
          ])
        } else if method == "POST" {
          let row = b.adding([
            "requestId": .string(UUID().uuidString), "memberId": .string(owner),
            "name": .string("合成测试成员"), "status": .string("pending"),
            "approverName": .string("合成审批人"), "canDecide": .bool(true),
          ])
          if travel { trips.append(row) } else { requests.append(row) }
          value = row
        } else {
          value = .object([
            "serverTime": .string(stamp), "minimumStartsOn": .string(ProcessInfo.processInfo.arguments.contains("--sunday-leave-ui") ? "2026-12-06" : "2026-10-19"),
            "clock": clock(), "approver": .body(["memberId": "synthetic-a", "name": "合成审批人"]),
            "items": .array(travel ? trips : requests),
          ])
        }
      } else if path == "/mobile/submissions" && method == "POST" {
        let id = b.s("clientSubmissionId")
        submissions[id] = b.adding(["submissionId": .string(id)])
        value = .body(["submissionId": id])
      } else if path.hasPrefix("/mobile/submissions/") {
        let parts = path.split(separator: "/")
        let sid = String(parts[2])
        if path.hasSuffix("/attachments/init") {
          let aid = b.s("clientAttachmentId")
          attachments[aid] = b.adding(["attachmentId": .string(aid), "status": .string("pending")])
          if !(submissionAssets[sid] ?? []).contains(aid) {
            submissionAssets[sid, default: []].append(aid)
          }
          value = .body(["attachmentId": aid])
        } else if path.hasSuffix("/sync-group") {
          value = .body(["status": "sent"])
        } else {
          value = (submissions[sid] ?? .null).adding([
            "attachments": .array((submissionAssets[sid] ?? []).compactMap { attachments[$0] })
          ])
        }
      } else if path == "/checkins/team" {
        if ProcessInfo.processInfo.arguments.contains("--team-auto-confirm") { teamCheckinReads += 1; manualCheckinState = teamCheckinReads > 1 ? "passed" : "pending" }
        manualCheckinDate = q["date"] ?? manualCheckinDate
        let kinds = ["work_plan", "video_diary", "chant_audio"]
        let statuses: [String: JSON] = ["work_plan": .string(manualCheckinState), "video_diary": .string("failed"), "chant_audio": .string("passed")]
        value = .object([
          "date": .string(manualCheckinDate), "checkedAt": .string(manualCheckinDate + "T12:00:00.000Z"), "canReview": .bool(true),
          "chargeCents": .integer(0), "assessmentPending": .bool(true), "reviewers": .array([.body(["memberId": owner, "name": "合成纪委", "studentNo": "01"])]),
          "totals": .object(["expected": .integer(3), "passed": .integer(manualCheckinState == "passed" ? 2 : 1), "pending": .integer(manualCheckinState == "pending" ? 1 : 0), "failed": .integer(manualCheckinState == "failed" ? 2 : 1), "leave": .integer(0)]),
          "columns": .array(kinds.map { .body(["type": $0, "title": ["work_plan": "时间管理", "video_diary": "视频日记", "chant_audio": "诵读"][$0]!]) }),
          "rows": .array([.object(["id": .string(owner), "name": .string("合成测试成员"), "studentNo": .string("01"), "statuses": .object(statuses),
            "evidence": .object(Dictionary(uniqueKeysWithValues: kinds.map { ($0, .object(["submissionId": .string("synthetic-assignment"), "displayStatus": statuses[$0]!])) }))])])
        ])
      } else if path == "/checkins/team/item" {
        manualCheckinDetailActive = true
        value = .object(["submissionId": .string("synthetic-assignment"), "name": .string("合成测试成员"), "date": .string(manualCheckinDate), "type": .string(q["type"] ?? "work_plan"), "canReview": .bool(true),
          "sources": .array([.object(["attachmentId": .string("synthetic-asset"), "sourceSha": .string(SyntheticAsset.sha), "status": .string(manualCheckinState), "reason": .string(manualCheckinState == "pending" ? "原图日期待确认" : "纪律委员已复核"), "expectedUpdatedAt": .string(stamp), "canReview": .bool(manualCheckinState == "pending")])])])
      } else if path == "/checkins/review" {
        guard b.s("attachmentId") == "synthetic-asset", b.s("sourceSha") == SyntheticAsset.sha, b.s("expectedUpdatedAt") == stamp, ["passed", "failed"].contains(b.s("decision")) else { throw ClientError.invalidResponse }
        manualCheckinState = b.s("decision")
        value = .object(["ok": .bool(true), "verification": .body(["status": manualCheckinState])])
      } else if path == "/checkins" {
        value = .object([
          "date": .string("2026-10-19"), "deadline": .string("2026-10-19T14:00:00Z"),
          "source": .string("合成数据"), "serverTime": .string(stamp), "assignmentClock": clock(),
          "items": .array(
            ["work_plan", "steps", "scripture_copy", "video_diary", "chant_audio"].map {
              .body([
                "type": $0,
                "typeName": [
                  "work_plan": "工作计划", "steps": "一万步", "scripture_copy": "练字",
                  "video_diary": "视频日记", "chant_audio": "诵读录音",
                ][$0]!, "status": ["steps", "video_diary"].contains($0) ? "invalid" : $0 == "scripture_copy" ? "pending" : "on_time",
              ]).adding([
                "submissionId": .string("synthetic-assignment"),
                "verification": .body([
                  "status": ["steps", "video_diary"].contains($0) ? "failed" : $0 == "scripture_copy" ? "processing" : "passed",
                  "reason": $0 == "steps" ? "截图显示 9,999 步，未达到 10,000 步" : $0 == "video_diary" ? "视频转写文字与本人此前的视频日记高度重复，请上传新的日记" : $0 == "scripture_copy" ? "正在解析并核验" : "当日日期与本人信息核验通过",
                ]),
              ])
            }),
        ])
        let stepMode = ["--steps-health-pass", "--steps-photo-pass", "--steps-pending", "--steps-below"].first { ProcessInfo.processInfo.arguments.contains($0) }
        if let stepMode {
          let passed = ["--steps-health-pass", "--steps-photo-pass"].contains(stepMode)
          let pending = stepMode == "--steps-pending"
          let hasPhoto = ["--steps-photo-pass", "--steps-pending"].contains(stepMode)
          let step = JSON.body(["type": "steps", "typeName": "一万步", "status": passed ? "on_time" : pending ? "pending" : "invalid", "stepsState": passed ? "qualified" : pending ? "review" : "below_target"])
            .adding(["submissionId": hasPhoto ? .string("synthetic-assignment") : .null,
              "verification": .body(["status": passed ? "passed" : pending ? "pending" : "failed", "reason": passed ? "任一来源已达到10,000步" : pending ? "截图步数待人工确认" : "健康步数9,999步，暂无达标截图"]),
              "healthSteps": .object(["source": .string("apple_health"), "steps": .integer(stepMode == "--steps-health-pass" ? 10000 : 9999)])])
          value = value.adding(["items": .array((value["items"].rows ?? []).map { $0.s("type") == "steps" ? step : $0 })])
        }
      } else if path == "/assignments" {
        let preview = "今天完成共学记录与练字。这是合成识别文字，仅用于界面验收。"
        let item = JSON.body([
          "assignmentId": "synthetic-assignment", "memberId": owner,
          "name": "合成测试成员", "studentNo": "01", "submittedAt": stamp,
          "assignmentDate": "2026-10-19", "assignmentType": "work_plan",
        ]).adding([
          "attachmentCount": .integer(1),
          "processing": .object(["items": .array([
            .body(["status": "done", "text": preview, "sourceName": "合成活动.png", "engine": "synthetic-ocr"])
          ])])
        ])
        let keyword = (q["q"] ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let matches = (keyword.isEmpty || (preview + "合成活动.png").localizedCaseInsensitiveContains(keyword))
          && ((q["assignmentType"] ?? "").isEmpty || q["assignmentType"] == "work_plan")
          && ((q["memberId"] ?? "").isEmpty || q["memberId"] == owner)
          && ((q["dateFrom"] ?? "").isEmpty || q["dateFrom"]! <= "2026-10-19")
          && ((q["dateTo"] ?? "").isEmpty || q["dateTo"]! >= "2026-10-19")
        value = .object([
          "items": .array(matches ? [item] : []), "total": .integer(matches ? 1 : 0),
          "serverTime": .string(stamp),
        ])
      } else if path.hasPrefix("/assignments/") {
        value = .body([
          "assignmentId": "synthetic-assignment", "memberId": owner, "name": "合成测试成员",
          "studentNo": "01", "assignmentDate": manualCheckinDetailActive ? manualCheckinDate : "2026-10-19", "assignmentType": "work_plan",
          "submittedAt": stamp, "timeliness": "on_time",
        ]).adding([
          "attachments": .array([
            SyntheticAsset.metadata.adding([
              "attachmentId": .string("synthetic-asset"), "assetKind": .string("photo"),
            ])
          ]),
          "processing": .object([
            "items": .array([
              .body([
                "sourceAttachmentId": "synthetic-asset", "sourceName": "合成活动.png",
                "status": "done", "text": "今天完成共学记录与练字。\n这是合成识别文字，仅用于界面验收。",
              ])
            ])
          ]),
        ])
      } else if path == "/chat-homework" {
        value = .object([
          "pendingCount": .integer(homeworkState == "needs_confirmation" ? 1 : 0),
          "items": .array([
            .body([
              "attachmentId": "synthetic-asset", "status": homeworkState,
              "assignmentType": "work_plan", "assignmentDate": "2026-10-19", "receivedAt": stamp,
              "reason": "日期需要本人确认",
            ])
          ]),
        ])
      } else if path.hasPrefix("/chat-homework/") {
        if method == "POST" {
          homeworkState = b.s("action") == "confirm" ? "archived" : "non_homework"
          homeworkRevision += 1
        }
        value = .body([
          "attachmentId": "synthetic-asset", "status": homeworkState, "assignmentType": "work_plan",
          "assignmentDate": "2026-10-19", "receivedAt": stamp, "reason": "日期需要本人确认",
          "submissionId": "synthetic-assignment", "text": "合成识别结果：今天的工作计划。",
        ]).adding([
          "revision": .integer(Int64(homeworkRevision)), "attempts": .integer(1),
          "source": .object([
            "id": .string("synthetic-asset"), "name": .string("合成活动.png"),
            "mime": .string("image/png"), "bytes": .integer(Int64(SyntheticAsset.bytes.count)),
            "sha256": .string(SyntheticAsset.sha),
          ]),
        ])
      } else if path == "/checkins/steps/photos" {
        let passed=ProcessInfo.processInfo.arguments.contains("--steps-photo-history")
        let photos=passed ? (1...5).map { i in SyntheticAsset.metadata.adding([
          "attachmentId":.string("synthetic-step-\(i)"),"role":.string(i==1 ? "proof" : "workout")]) } : []
        value = .object(["qualified":.bool(passed),"steps":passed ? .integer(10273) : .null,"items":.array(photos)])
      } else if path == "/social/conversations/synthetic-group/finance/expenses/synth-expense/decision" {
        try await Task.sleep(nanoseconds:8_000_000_000)
        financeExpenseStatus=b.s("decision")
        value = .object(["id":.string("synth-expense"),"conversationId":.string("synthetic-group"),"name":.string("合成财务"),"approverName":.string("合成审批人"),"date":.string(FinanceContract.day(Date())),"content":.string("合成资料采购"),"status":.string(financeExpenseStatus),"amountCents":.integer(20000),"canDecide":.bool(false)])
      } else if path == "/social/conversations/synthetic-group/finance/income/synth-pending" {
        value = reviewReceipt
      } else if path == "/social/conversations/synthetic-group/finance" {
        let income:JSON = .object(["id":.string("synth-income"),"name":.string("合成队友甲"),"kind":.string("contribution"),"content":.string("合成乐捐"),"chargeItems":.array([.body(["typeName":"一万步","reason":"当地22:00未按时提交","date":"2026-10-19"])]),"status":.string("confirmed"),"amountCents":.integer(100000),"balanceCents":.integer(100000),"createdAt":.string(stamp),"bookedDate":.string(FinanceContract.day(Date()))])
        let pending = reviewReceipt
        let expense:JSON = .object(["id":.string("synth-expense"),"conversationId":.string("synthetic-group"),"name":.string("合成财务"),"approverName":.string("合成审批人"),"date":.string(FinanceContract.day(Date())),"content":.string("合成资料采购"),"status":.string(financeExpenseStatus),"amountCents":.integer(20000),"canDecide":.bool(financeExpenseStatus=="pending")])
        value = .object(["conversationId":.string("synthetic-group"),"source":.string("合成界面验收，不代表真实财务"),"checkedAt":.string(stamp),"canConfirm":.bool(true),"canExpense":.bool(true),"balanceCents":.integer(100000),"outstandingCents":.integer(100000),"ownOutstandingCents":.integer(100000),"pendingCents":.integer(50000),"day":.object(["openingCents":.integer(0),"incomeCents":.integer(100000),"expenseCents":.integer(0),"balanceCents":.integer(100000)]),"approver":.body(["name":"合成审批人"]),"income":.array([income,pending]),"expenses":.array([expense]),"ownCharges":.array([.object(["id":.string("synth-charge"),"date":.string(FinanceContract.day(Date())),"typeName":.string("一万步"),"status":.string("unpaid"),"amountCents":.integer(100000)])])])
        let day = FinanceContract.day(Date())
        value = value.adding(["startDate":.string(q["startDate"] ?? day),"endDate":.string(q["endDate"] ?? day),"period":value["day"]])
      } else if path == "/ledger/me" {
        value = .object([
          "books": .array([
            .body([
              "conversationId": "synthetic-group", "name": "合成全员群账本", "source": "合成账本 · 不代表真实财务",
              "checkedAt": stamp,
            ]).adding([
              "balanceCents": .integer(0), "receivedCents": .integer(0),
              "outstandingCents": .integer(100000),
              "ownCharges": .array([
                .body([
                  "id": "synthetic-charge", "date": "2026-10-18", "typeName": "一万步",
                  "paymentDeadline": "2026-10-19T04:00:00Z",
                ]).adding(["amountCents": .integer(100000), "paid": .bool(false)])
              ]), "leaveAdjustments": .array([]),
              "automation": .object(["enabled": .integer(1), "startDate": .string("2026-10-01")]),
            ])
          ])
        ])
      } else if path == "/activities/cover-prompts/read" {
        value = .object(["prompt": .string(prompt), "revision": .integer(Int64(promptRevision))])
      } else if path == "/activities/cover-prompts" {
        guard b["revision"].int == promptRevision else {
          return try response(.body(["code": "REVISION_CONFLICT", "message": "合成并发冲突"]), url, 409)
        }
        prompt = b.s("prompt")
        promptRevision += 1
        value = .object(["revision": .integer(Int64(promptRevision)), "prompt": .string(prompt)])
      } else if path == "/activities/cover-jobs" {
        if method == "POST" {
          let r = JSON.object([
            "jobId": .string("synthetic-job"), "status": .string("succeeded"), "fields": b,
            "variant": b["variant"], "cover": activity()["cover"],
          ])
          jobs = [r]
          value = r
        } else {
          value = .object(["items": .array(jobs)])
        }
      } else if path.hasPrefix("/activities/cover-jobs/") {
        value = jobs.first ?? .body(["status": "failed", "message": "合成任务不存在"])
      } else if path.hasSuffix("/prompt") {
        value = .object(["available": .bool(true), "prompt": .string("合成图片原提示词：秋日共学，山林书院。")])
      } else if path == "/activities" {
        value =
          method == "GET"
          ? .object(["items": .array([activity()]), "nextCursor": .null]) : activity()
      } else if path.hasSuffix("/registration") {
        registration = method == "DELETE" ? .null : b
        value = activity()
      } else if path.hasSuffix("/photos") && method == "GET" {
        let selected = photos.filter {
          (q["mine"] != "1" || $0.s("uploaderName") == "合成测试成员")
            && (q["date"] == nil || $0.s("photoDate") == q["date"])
        }
        value = .object(["items": .array(selected), "nextCursor": .null])
      } else if path.hasSuffix("/attachments") || (path.hasSuffix("/photos") && method == "POST") {
        let id = b.s("clientRequestId", UUID().uuidString)
        let asset = b.adding([
          "attachmentId": .string(id), "photoId": .string(id), "status": .string("uploading"),
          "sourceByteSize": b["byteSize"], "sourceSha256": b["sha256"],
          "contentType": .string(b.s("contentType",
            UTType(filenameExtension: URL(fileURLWithPath: b.s("originalName")).pathExtension)?.preferredMIMEType
              ?? "application/octet-stream")),
        ])
        attachments[id] = asset
        value = asset
      } else if path.hasSuffix("/status") || path.hasSuffix("/content") {
        let parts = path.split(separator: "/")
        let id = String(parts[parts.count - 2])
        var a = attachments[id] ?? .null
        if method == "PUT" {
          if let file { await SyntheticBytesStore.shared.set(id, try Data(contentsOf: file)) }
          a = a.adding(["status": .string("archived")])
          attachments[id] = a
          if path.contains("/photos/") {
            photos.append(
              a.adding([
                "uploaderName": .string("合成测试成员"), "uploadedAt": .string(stamp),
                "canDelete": .bool(true),
              ]))
          }
        }
        value = a
      } else if path.hasSuffix("-ticket") {
        let parts = path.split(separator: "/")
        let id = String(parts[parts.count - 2])
        if id == "synthetic-finance-receipt", path.hasSuffix("/preview-ticket"), ProcessInfo.processInfo.arguments.contains("--finance-preview-fails") {
          return try response(.body(["code":"PREVIEW_UNAVAILABLE","message":"合成缩略图失败"]),url,503)
        }
        let bytes = await SyntheticBytesStore.shared.get(id)
        let sha = SHA256.hash(data: bytes).map { String(format: "%02x", $0) }.joined()
        value = .object([
          "downloadUrl": .string(
            "https://goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com/synthetic-only/" + id),
          "byteSize": .integer(Int64(bytes.count)), "sha256": .string(sha),
          "contentType": .string("image/png"),
        ])
      } else if path.contains("/photos/") && method == "DELETE" {
        photos.removeAll { $0.s("photoId") == path.split(separator: "/").last.map(String.init) }
        value = .object([:])
      } else if path == "/activities/synthetic-activity" {
        if method == "PATCH", b.yes("cancelled") { cancelled = true }
        value = activity()
      } else if path == "/ai-memory/members" {
        value = .object(["items": .array(members.map { $0.adding(["id": $0["memberId"]]) })])
      } else if path == "/ai-memory" {
        let other = q["memberId"] != owner
        value = .object([
          "name": .string(other ? "合成队友甲" : "合成测试成员"), "preferences": preferences,
          "privateCount": .integer(2),
          "assignmentTypes": .array(
            ["work_plan", "steps"].map {
              .body(["key": $0, "label": $0 == "steps" ? "一万步" : "工作计划"]).adding([
                "enabled": .bool(true)
              ])
            }), "items": .array(memoryItems.filter { !other || $0.s("visibility") != "private" }),
        ])
      } else if path == "/ai-memory/preferences" {
        if case .object(let fields) = b {
          preferences = preferences.adding(fields).adding([
            "revision": .integer(Int64((preferences["revision"].int ?? 0) + 1))
          ])
        }
        value = preferences
      } else if path == "/ai-memory/items" {
        let item = b.adding([
          "id": .string(UUID().uuidString), "revision": .integer(1),
          "sourceDate": .string("2026-10-19"), "sourceLabel": .string("本人添加"),
        ])
        memoryItems.append(item)
        value = item
      } else if path.hasPrefix("/ai-memory/items/") {
        let id = String(path.split(separator: "/").last!)
        if method == "DELETE" {
          memoryItems.removeAll { $0.s("id") == id }
        } else if let index = memoryItems.firstIndex(where: { $0.s("id") == id }) {
          memoryItems[index] = memoryItems[index].adding([
            "body": b["body"], "edited": .bool(true),
            "revision": .integer(Int64((memoryItems[index]["revision"].int ?? 0) + 1)),
          ])
        }
        value = .object([:])
      } else if path == "/ai-memory/private-clear" {
        value = .object([:])
      } else {
        return try response(
          .body(["code": "SYNTHETIC_UNIMPLEMENTED", "message": "此合成接口尚未覆盖：" + method + " " + path]),
          url, 501)
      }
      if method != "GET", !b.s("clientRequestId").isEmpty { savedResponses[key] = value }
      return try response(value, url)
    }
    private func response(_ value: JSON, _ url: URL, _ status: Int = 200) throws -> (
      Data, HTTPURLResponse
    ) {
      (
        try JSONEncoder().encode(value),
        HTTPURLResponse(url: url, statusCode: status, httpVersion: nil, headerFields: nil)!
      )
    }
  }
#endif
