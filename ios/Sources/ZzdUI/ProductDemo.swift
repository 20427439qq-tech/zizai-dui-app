import Foundation
import SwiftUI
import ZzdCore

private struct DemoVault: SessionVault {
  func read() throws -> Data? { nil }
  func write(_ data: Data?) throws {}
}
/// Product's login-page preview. Read-only, entirely local, and independent of DEBUG write fixtures.
actor ProductDemoTransport: HTTPTransport {
  private let person = JSON.body(["memberId": "demo-self", "name": "合成演示成员", "studentNo": "演示01"])
    .adding([
      "isTest": .bool(true), "active": .bool(true), "phone": .string(""), "address": .string(""),
    ])
  private let peer = JSON.body(["memberId": "demo-peer", "name": "合成队友甲", "studentNo": "演示02"])
    .adding(["active": .bool(true)])
  private let types = [
    "work_plan": "工作计划", "steps": "一万步", "scripture_copy": "练字", "video_diary": "视频日记",
    "chant_audio": "诵读录音", "written_assignment": "笔头作业", "company_philosophy": "企业哲学迭代",
  ]
  func send(_ request: URLRequest, file: URL?) async throws -> (Data, HTTPURLResponse) {
    guard let url = request.url, url.host == "zzd.goodsilk.cn", url.scheme == "https", file == nil
    else { throw ClientError.invalidPath }
    let path = String(url.path.dropFirst("/api/v1".count))
    let method = request.httpMethod ?? "GET"
    let value: JSON
    if method != "GET" {
      if path == "/social/conversations" {
        value = .body(["conversationId": "demo-direct"])
      } else if path == "/auth/logout" {
        value = .object([:])
      } else {
        throw ClientError.notReady("演示不读取真实作业，不生成正式打卡或乐捐")
      }
    } else {
      switch path {
      case "/auth/me": value = person.adding(["csrfToken": .string("local-demo-only")])
      case "/catalog":
        value = .object([
          "today": .string("2026-10-19"), "members": .array([person, peer]), "types": .body(types),
        ])
      case "/mobile/capabilities":
        value = .object([
          "assignmentGroupId": .string("demo-group"), "upload": .bool(false),
          "messages": .bool(false), "activities": .bool(false), "ledger": .bool(false),
        ])
      case "/social/directory": value = .object(["members": .array([person, peer])])
      case "/social/assistants": value = .object(["items": .array([])])
      case "/social/conversations":
        value = .object([
          "items": .array([
            .body(["conversationId": "demo-group", "kind": "group", "name": "自在队全员群 · 合成演示"]),
            .body([
              "conversationId": "demo-direct", "kind": "direct", "name": "合成队友甲",
              "peerMemberId": "demo-peer",
            ]),
          ])
        ])
      case "/checkins":
        value = .object([
          "date": .string("2026-10-19"), "deadline": .string("2026-10-19T14:00:00Z"),
          "source": .string("合成演示"), "serverTime": .string("2026-10-19T02:00:00Z"),
          "items": .array(
            ["work_plan", "steps", "scripture_copy", "video_diary", "chant_audio"].map {
              .body(["type": $0, "typeName": types[$0]!, "status": "missing"])
            }),
        ])
      case "/activities": value = .object(["items": .array([]), "nextCursor": .null])
      case "/assignments":
        value = .object([
          "items": .array([]), "total": .integer(0), "serverTime": .string("2026-10-19T02:00:00Z"),
        ])
      case "/chat-homework": value = .object(["items": .array([]), "pendingCount": .integer(0)])
      case "/ledger/me": value = .object(["books": .array([])])
      case "/social/favorites": value = .object(["items": .array([])])
      default:
        if path.hasPrefix("/social/directory/") {
          value = .object([
            "member": path.hasSuffix("demo-self") ? person : peer, "canEdit": .bool(false),
          ])
        } else if path.hasPrefix("/social/groups/") {
          value = .object([
            "name": .string("自在队全员群 · 合成演示"), "announcement": .string("欢迎来到自在队。这是合成演示，不连接正式服务器。"),
            "role": .string("member"), "revision": .integer(1), "fixedAllMemberGroup": .bool(true),
            "members": .array([person, peer]),
          ])
        } else if path.hasSuffix("/messages") {
          value = .object([
            "items": .array([
              JSON.body([
                "messageId": "demo-message", "senderId": "demo-peer", "senderName": "合成队友甲",
                "text": "欢迎来到自在队。作业通过打卡入口提交，档案可按日期查询。", "createdAt": "2026-10-19T02:00:00Z",
              ]).adding([
                "seq": .integer(1), "senderIsBot": .bool(false), "attachments": .array([]),
              ])
            ]), "nextCursor": .null,
          ])
        } else if path.hasSuffix("/mentions") {
          value = .object(["items": .array([]), "pendingCount": .integer(0)])
        } else if path.hasSuffix("/assistant-context") {
          value = .object(["active": .null])
        } else if path.hasSuffix("/homework-leaves") || path.hasSuffix("/travel-requests") {
          value = .object([
            "serverTime": .string("2026-10-19T02:00:00Z"), "minimumStartsOn": .string("2026-10-19"),
            "clock": .body(["minimumStartsOn": "2026-10-19", "zoneId": "Asia/Shanghai"]),
            "approver": .null, "items": .array([]),
          ])
        } else if path == "/social/travel-countries" {
          value = .object(["items": .array([])])
        } else {
          throw ClientError.notReady("演示不读取真实作业，不生成正式打卡或乐捐")
        }
      }
    }
    return (
      try JSONEncoder().encode(value),
      HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: nil)!
    )
  }
}
#if os(iOS)
  struct ProductDemoView: View {
    @Environment(\.dismiss) var dismiss
    @StateObject private var model = AppModel(
      api: APIClient(transport: ProductDemoTransport(), vault: DemoVault()), isDemo: true)
    var body: some View {
      VStack(spacing: 0) {
        HStack {
          Text("合成演示 · 不计正式打卡").font(.system(size: 13))
          Spacer()
          Button("退出演示") { dismiss() }.frame(minHeight: 44)
        }.padding(.horizontal, 16).background(Oa.soft)
        ParityRoot().environmentObject(model)
      }.task { await model.restore() }
    }
  }
#endif
