#if os(iOS)
  import SwiftUI
  import ZzdCore

  struct ChatAvatar: View {
    let name: String
    let mine: Bool
    let bot: Bool
    private var color: Color {
      let colors: [UInt32] = [0x1F4E8C, 0x2E6E4E, 0x8C5A1F, 0x6E2E5A, 0x1F5E8C, 0x5A3A8C]
      let hash = name.utf16.reduce(Int32(0)) { ($0 &* 31) &+ Int32($1) }
      return mine ? Oa.blue : Color(hex: colors[Int(hash & Int32.max) % colors.count])
    }
    var body: some View {
      Group {
        if bot && ["哆啦A梦", "自在DOT"].contains(name) {
          AsyncImage(url:URL(string:"https://zzd.goodsilk.cn/api/v1/dot/avatar")) { image in image.resizable().scaledToFill() } placeholder: { Text("哆") }
            .frame(width:36,height:36).clipShape(RoundedRectangle(cornerRadius:9))
        } else { Text(String(name.prefix(1))) }
      }.font(.system(size: 18)).foregroundStyle(.white).frame(
        width: 36, height: 36
      ).background(color, in: RoundedRectangle(cornerRadius: 9)).overlay(alignment: .topTrailing) {
        if bot {
          Text("AI").font(.system(size: 8)).padding(.horizontal, 2).foregroundStyle(.white)
            .background(Oa.blue, in: RoundedRectangle(cornerRadius: 3)).offset(x: 3, y: -3)
        }
      }.accessibilityLabel("头像：" + name)
    }
  }
  struct ChatReceipt: View {
    let count: Int
    let group: Bool
    var body: some View {
      ZStack {
        Circle().stroke(
          count <= 0 || group ? Color(hex: 0x58A6D3) : Color(hex: 0xBFC7CD), lineWidth: 1)
        if count > 0 {
          if group {
            Text(String(count)).font(.system(size: 10)).foregroundStyle(Color(hex: 0x58A6D3))
          } else {
            Image(systemName: "checkmark").font(.system(size: 9)).foregroundStyle(
              Color(hex: 0xBFC7CD))
          }
        }
      }.frame(width: 14, height: 14).accessibilityLabel(
        count <= 0 ? "对方未读" : group ? "\(count)人已读" : "对方已读")
    }
  }
  struct ChatActionGrid: View {
    var canRecall=false
    var canReport=false
    let action: (String) -> Void
    private var items:[(String,String,String)] { [
      ("copy", "复制", "doc.on.doc"), ("code", "编号", "number"), ("forward", "转发", "paperplane"),
      ("favorite", "收藏", "star"), ("hide", "删除", "trash"), ("select", "多选", "list.bullet"),
      ("quote", "引用", "quote.bubble"),
    ] + (canRecall ? [("recall","撤回","arrow.uturn.backward")] : []) + (canReport ? [("report","举报","flag"),("block","屏蔽成员","hand.raised")] : []) }
    var body: some View {
      LazyVGrid(columns: Array(repeating: GridItem(.fixed(90), spacing: 0), count: 3), spacing: 0) {
        ForEach(items, id: \.0) { key, label, icon in
          Button {
            action(key)
          } label: {
            VStack(spacing: 7) {
              Image(systemName: icon).font(.system(size: 24))
              Text(label).font(.system(size: 14))
            }.frame(width: 90, height: 80).foregroundStyle(.white)
          }.buttonStyle(.plain)
        }
      }.frame(width: 270).padding(.horizontal, 5).padding(.vertical, 8).background(
        Color(hex: 0x474747), in: RoundedRectangle(cornerRadius: 8)
      ).accessibilityElement(children: .contain).accessibilityLabel("消息操作菜单")
    }
  }

  struct ChatAssetCard: View {
    @EnvironmentObject var router: ParityRouter
    let asset: JSON
    var openVideo: ((JSON) -> Void)? = nil
    var openDocumentsInApp = false
    private var media: Bool {
      asset.s("contentType").hasPrefix("image/") || asset.s("contentType").hasPrefix("video/")
    }
    private var size: CGSize {
      let w = Double(asset["width"].int ?? 0)
      let h = Double(asset["height"].int ?? 0)
      guard w > 0, h > 0 else { return CGSize(width: 140, height: 140) }
      let scale = min(176 / w, 184 / h)
      return CGSize(width: w * scale, height: h * scale)
    }
    var body: some View {
      if media {
        Button {
          if asset.s("contentType").hasPrefix("video/"), let openVideo {
            openVideo(asset)
            return
          }
          router.push(
            .media, "", asset.s("originalName"),
            asset.adding(["_scope": .string("chat")]).fingerprint)
        } label: {
          VerifiedThumbnail(asset: asset, scope: "chat", fit: true).frame(
            width: size.width, height: size.height
          ).overlay {
            if asset.s("contentType").hasPrefix("video/") {
              Image(systemName: "play.circle.fill").font(.system(size: 40)).foregroundStyle(.white)
            }
          }.overlay(alignment: .bottomTrailing) {
            if asset.s("contentType").hasPrefix("video/"),
              let duration = asset["durationMillis"].int, duration > 0
            {
              Text(String(format: "%d:%02d", duration / 60000, duration / 1000 % 60)).font(
                .system(size: 13)
              ).foregroundStyle(.white).padding(4).background(.black.opacity(0.4))
            }
          }.clipShape(RoundedRectangle(cornerRadius: 7))
        }.buttonStyle(.plain).accessibilityLabel(asset.s("originalName", "媒体"))
      } else {
        MediaAssetRow(
          asset: asset, scope: "chat",
          openDocumentInApp: openDocumentsInApp && !asset.s("contentType").hasPrefix("audio/"))
      }
    }
  }
  struct ChatSourceLink: View {
    @EnvironmentObject var router: ParityRouter
    let source: JSON
    var body: some View {
      let text =
        "[" + (source["number"].int.map(String.init) ?? "?") + "] " + source.s("date") + " · "
        + source.s("name")
      if source.s("assignmentId").isEmpty {
        Text(text + " · 个人记忆").font(.system(size: 14)).foregroundStyle(Oa.sub)
      } else {
        Button(text + " · 查看原作业") { router.push(.assignment, source.s("assignmentId")) }.font(
          .system(size: 14)
        ).frame(minHeight: 44)
      }
    }
  }
  struct ChatAbsenceCard: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    let row: JSON
    @State private var updated: JSON?
    @State private var decision = ""
    @State private var confirm = false
    @State private var busy = false
    @State private var error = ""
    @State private var identity = RequestIdentity()
    private var travel: Bool { row["travelRequest"] != .null }
    private var data: JSON { updated ?? (travel ? row["travelRequest"] : row["homeworkLeave"]) }
    var body: some View {
      VStack(alignment: .leading, spacing: 8) {
        Divider()
        Text(absenceStatus(data.s("status"))).font(.system(size: 15)).foregroundStyle(
          data.s("status") == "pending" ? Oa.amber : Oa.sub)
        if data.s("status") == "pending" {
          if data.yes("canDecide") {
            HStack {
              Button("通过") {
                decision = "approved"
                confirm = true
              }
              Button("驳回") {
                decision = "rejected"
                confirm = true
              }
            }.frame(minHeight: 44).disabled(busy)
          } else {
            Text("待" + data.s("approverName") + "审批").font(.system(size: 13)).foregroundStyle(
              Oa.sub)
          }
        }
        OaError(error: error)
      }.alert(decision == "approved" ? "通过申请？" : "驳回申请？", isPresented: $confirm) {
        Button("取消", role: .cancel) {}
        Button("确认") { Task { await send() } }
      } message: {
        Text(data.s("name") + "的" + (travel ? "出国" : "请假") + "申请，请核对日期与内容。")
      }
    }
    private func send() async {
      guard !busy, data.yes("canDecide"),
        let cid = router.activeChatID
      else { return }
      busy = true
      defer { busy = false }
      do {
        let path =
          "/social/conversations/\(try safeID(cid))/"
          + (travel ? "travel-requests" : "homework-leaves")
          + "/\(try safeID(data.s("requestId")))/decision"
        let body = JSON.body(["decision": decision])
        _ = try await model.read(
          path, method: "POST",
          body: body.adding(["clientRequestId": .string(identity.key(for: path + body.fingerprint))]
          ))
        let r = try await model.read(
          "/social/conversations/\(try safeID(cid))/messages/\(try safeID(row.s("messageId")))/context"
        )
        updated =
          r["items"].rows?.first { $0.s("messageId") == row.s("messageId") }?[
            travel ? "travelRequest" : "homeworkLeave"]
        error = ""
      } catch { self.error = error.localizedDescription }
    }
  }
#endif
