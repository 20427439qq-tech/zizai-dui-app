#if os(iOS)
  import SwiftUI
  import ZzdCore
  import UniformTypeIdentifiers
  import UIKit
  import PhotosUI

  struct ParityDirectoryPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    @Environment(\.scenePhase) var phase
    @State private var people: [JSON] = []
    @State private var chats: [JSON] = []
    @State private var query = ""
    @State private var error = ""
    @State private var loaded = false
    @State private var opening = false
    var adminHome = false
    @State private var policy: JSON = .null
    @State private var policyBusy = false
    @State private var resetTarget: JSON?
    @State private var resettingID = ""
    @State private var resetKeys: [String: String] = [:]
    @State private var notice = ""
    private var canManagePasswords: Bool { model.member?.canManagePasswords == true }
    private func conversation(_ p: JSON) -> JSON? {
      chats.first { $0.s("peerMemberId") == p.s("memberId") && ($0["lastSeq"].int ?? 0) > 0 }
    }
    private var filtered: [JSON] {
      people.filter {
        query.isEmpty || $0.s("name").contains(query) || $0.s("studentNo").contains(query)
      }.sorted { a, b in
        let ca = conversation(a)
        let cb = conversation(b)
        if ca?.yes("pinned") != cb?.yes("pinned") { return ca?.yes("pinned") == true }
        if a.yes("isBot") != b.yes("isBot") { return a.yes("isBot") }
        return (ca?.s("updatedAt") ?? "") > (cb?.s("updatedAt") ?? "")
      }
    }
    var body: some View {
      OaPage(
        title: "私聊", root: adminHome,
        actions: {
          if canManagePasswords {
            if policyBusy {
              Text("提交中").font(.system(size: 14)).foregroundStyle(.gray)
            } else {
              Toggle("二次改密", isOn: Binding(
                get: { policy.yes("requirePasswordChange") },
                set: { value in Task { await updatePolicy(value) } }
              )).font(.system(size: 13)).toggleStyle(.switch).fixedSize()
                .disabled(policy["revision"].int == nil || !resettingID.isEmpty)
            }
          }
        }
      ) {
        VStack(spacing: 0) {
          if adminHome {
            HStack {
              Text("密码管理").font(.system(size: 14)).foregroundStyle(Oa.sub)
              Spacer()
              Button("退出") { Task { await model.logout() } }.disabled(model.busy || policyBusy || !resettingID.isEmpty)
            }.padding(.horizontal, 16).padding(.top, 12)
          }
          HStack {
            Image(systemName: "magnifyingglass").foregroundStyle(Oa.sub)
            TextField("搜索姓名、学号", text: $query).font(.system(size: 16))
          }.padding(12).background(.white, in: RoundedRectangle(cornerRadius: 10)).overlay(
            RoundedRectangle(cornerRadius: 10).stroke(Oa.line)
          ).padding(12)
          Text((adminHome ? "成员密码管理 · " : "点击队友姓名私聊 · ") + "\(loaded ? String(people.filter{!$0.yes("isBot")}.count):"待查询") 位联系人")
            .font(.system(size: 14)).foregroundStyle(Oa.sub).frame(
              maxWidth: .infinity, alignment: .leading
            ).padding(.horizontal, 16).padding(.bottom, 6)
          OaError(error: error) { Task { await load() } }.padding(.horizontal, 16)
          if !notice.isEmpty {
            Text(notice).font(.system(size: 14)).foregroundStyle(Oa.blue).padding(.horizontal, 16)
          }
          if opening { ProgressView().padding(4) }
          ScrollView {
            LazyVStack(spacing: 0) {
              if loaded && filtered.isEmpty { Text("未找到匹配的队友").padding(20) }
              ForEach(filtered, id: \.identity) { p in
                directoryRow(p)
                Divider().overlay(Oa.line).padding(.leading, 72)
              }
            }
          }.refreshable { await load() }
        }
      }.confirmationDialog(
        "重置“\(resetTarget?.s("name") ?? "")”的密码？", isPresented: Binding(
          get: { resetTarget != nil }, set: { if !$0 { resetTarget = nil } }
        ), titleVisibility: .visible
      ) {
        if let target = resetTarget {
          Button("重置为默认密码 2026", role: .destructive) { Task { await resetPassword(target) } }
        }
        Button("取消", role: .cancel) { resetTarget = nil }
      } message: {
        Text("确认后该成员原有登录会话将退出。默认密码为 2026；是否必须修改由二次改密开关决定。")
      }.task(id: String(describing: phase) + String(router.path.last?.kind == .directory || (adminHome && router.path.isEmpty))) {
        guard phase == .active,
          router.path.last?.kind == .directory || (adminHome && router.path.isEmpty) else { return }
        while !Task.isCancelled {
          await load()
          do { try await Task.sleep(nanoseconds: 5_000_000_000) } catch { return }
        }
      }
    }
    private func directoryRow(_ p: JSON) -> some View {
      let c = conversation(p)
      return HStack(spacing: 12) {
        Button {
          Task { await open(p) }
        } label: {
          HStack(spacing: 12) {
            OaAvatar(name: p.s("name"), number: p.yes("isBot") ? "AI" : p.s("studentNo")).overlay(
              alignment: .topTrailing
            ) {
              if let n = c?["unreadCount"].int, n > 0 {
                Text(String(min(n, 99))).font(.system(size: 13)).foregroundStyle(.white).padding(4)
                  .background(.red, in: Capsule()).offset(x: 5, y: -4)
              }
            }
            VStack(alignment: .leading, spacing: 6) {
              HStack {
                Text(p.s("name") + (p.yes("isBot") ? " · AI" : "")).font(
                  .system(size: 17, weight: .medium))
                Spacer()
                if let c {
                  Text(String(displayTime(c.s("updatedAt")).suffix(8).prefix(5))).font(
                    .system(size: 13)
                  ).foregroundStyle(Oa.sub)
                }
              }
              Text(adminHome ? "学号 " + p.s("studentNo") : (c?.s("lastText", "点击开始私聊") ?? "点击开始私聊")).font(.system(size: 14)).foregroundStyle(
                Oa.sub
              ).lineLimit(1)
            }
          }.foregroundStyle(Oa.text)
        }.buttonStyle(.plain).disabled(adminHome || opening || !p.yes("active"))
        if !p.yes("isBot") && canManagePasswords {
          Button(resettingID == p.s("memberId") ? "提交中" : "重置") { resetTarget = p }
            .font(.system(size: 14)).foregroundStyle(resettingID.isEmpty ? Oa.blue : .gray)
            .frame(minWidth: 44, minHeight: 44).disabled(!resettingID.isEmpty || policyBusy)
        }
        if !p.yes("isBot") && !adminHome {
          Button("资料") { router.push(.contact, p.s("memberId")) }.font(.system(size: 14))
            .foregroundStyle(p.s("phone").isEmpty || p.s("address").isEmpty ? .red : Oa.blue).frame(
              minWidth: 44, minHeight: 44)
        }
      }.padding(.horizontal, 16).padding(.vertical, 14).background(.white)
    }
    private func load() async {
      do {
        let members = try await model.read("/social/directory")["members"].requiredRows(
          idKey: "memberId")
        if adminHome {
          people = members.filter { !$0.yes("isBot") && $0.s("memberId") != model.member?.memberId }
        } else {
          let bots = try await model.read("/social/assistants")["items"].requiredRows(idKey: "memberId")
          people = (bots + members).filter { $0.s("memberId") != model.member?.memberId }
          chats = try await model.read("/social/conversations")["items"].requiredRows(idKey: "conversationId")
        }
        if canManagePasswords && !policyBusy {
          let latest = try await model.read("/admin/password-policy")
          if !policyBusy { try acceptPolicy(latest) }
        }
        loaded = true
        error = ""
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
    private func acceptPolicy(_ latest: JSON) throws {
      guard let revision = latest["revision"].int,
        latest["requirePasswordChange"].flag != nil else { throw ClientError.invalidResponse }
      if revision >= (policy["revision"].int ?? -1) { policy = latest }
    }
    private func updatePolicy(_ enabled: Bool) async {
      guard canManagePasswords, !policyBusy, resettingID.isEmpty,
        let revision = policy["revision"].int else { return }
      policyBusy = true
      error = ""
      notice = ""
      defer { policyBusy = false }
      do {
        let updated = try await model.read("/admin/password-policy", method: "PATCH", body: .object([
          "requirePasswordChange": .bool(enabled), "revision": .integer(Int64(revision)),
        ]))
        try acceptPolicy(updated)
        notice = policy.yes("requirePasswordChange") ? "已开启二次改密" : "已关闭二次改密"
      } catch let failure as APIError where failure.status == 409 {
        do { try acceptPolicy(try await model.read("/admin/password-policy")) }
        catch { self.error = error.localizedDescription; return }
        error = "设置已被更新，已重新读取，请核对后再提交"
      } catch { self.error = error.localizedDescription }
    }
    private func resetPassword(_ target: JSON) async {
      guard canManagePasswords, resettingID.isEmpty, !policyBusy else { return }
      let id = target.s("memberId")
      resettingID = id
      resetTarget = nil
      error = ""
      notice = ""
      defer { resettingID = "" }
      let key = resetKeys[id] ?? UUID().uuidString
      resetKeys[id] = key
      do {
        _ = try await model.read("/admin/users/\(try safeID(id))/reset-password", method: "POST",
          body: .body(["clientRequestId": key]))
        resetKeys[id] = nil
        notice = "已将“\(target.s("name"))”的密码重置为 2026"
      } catch { self.error = error.localizedDescription }
    }
    private func open(_ p: JSON) async {
      guard !opening else { return }
      opening = true
      defer { opening = false }
      do {
        let r = try await model.read(
          "/social/conversations", method: "POST",
          body: .body([
            "clientRequestId": UUID().uuidString, "memberId": try safeID(p.s("memberId")),
          ]))
        router.push(.chat, try safeID(r.s("conversationId")), p.s("name"))
      } catch { self.error = error.localizedDescription }
    }
  }

  struct ChatBubble: View {
    @Environment(\.openURL) private var systemOpenURL
    @State private var openingArticle=false
    @State private var webDestination:ChatWebDestination?
    @State private var articleError=""
    private func openArticle(_ url: URL) -> OpenURLAction.Result {
      guard let target=OaArticleLink.target(url) else{if ["http","https"].contains(url.scheme ?? ""){webDestination=ChatWebDestination(url:url);return .handled};return .discarded}
      guard !openingArticle else{return .handled};openingArticle=true
      Task { defer {openingArticle=false};do{let r=try await model.read("/auth/web-handoff",method:"POST",body:.object(["returnTo":.string(target)]));guard let destination=OaArticleLink.handoff(r.s("url")) else{throw ClientError.invalidResponse};webDestination=ChatWebDestination(url:destination)}catch{articleError=error.localizedDescription}}
      return .handled
    }

    @EnvironmentObject var model: AppModel
    let row: JSON
    let mine: Bool
    let selected: Bool
    var highlight = ""
    var showTime = true
    var group = true
    var selectionMode = false
    var choose: () -> Void
    var menu: () -> Void
    var peer: () -> Void
    var locateReply: (String) -> Void
    var openVideo: ((JSON) -> Void)? = nil
    private var bot: Bool { row.yes("senderIsBot") }
    private var assets: [JSON] { row["attachments"].rows ?? [] }
    private var onlyMedia: Bool {
      !assets.isEmpty
        && assets.allSatisfy {
          $0.s("contentType").hasPrefix("image/") || $0.s("contentType").hasPrefix("video/")
        }
    }
    private var color: Color {
      onlyMedia
        ? .clear
        : selected ? Oa.soft : !assets.isEmpty || standaloneChatLink(row.s("text")) ? .white : mine ? Color(hex: 0xCBE8FC) : .white
    }
    var body: some View {
      VStack(spacing: 10) {
        if showTime {
          TimelineView(.periodic(from:.now,by:60)){clock in
            Text(chatTime(row.s("createdAt"),now:clock.date)).font(.system(size:13)).foregroundStyle(Oa.sub).frame(maxWidth:.infinity)
          }
        }
        if !row.s("recalledAt").isEmpty{Text(row.s("text")).font(.system(size:13)).foregroundStyle(Oa.sub).frame(maxWidth:.infinity).onLongPressGesture(perform:menu)}else {HStack(alignment: .top, spacing: 8) {
          if mine {
            Spacer(minLength: 36)
          } else {
            Button {if !selectionMode {peer()}} label: {
              ChatAvatar(name:row.s("senderName","队友"),mine:false,bot:bot)
            }.buttonStyle(.plain).accessibilityLabel("与"+row.s("senderName","队友")+"私聊")
          }
          HStack(alignment: .bottom, spacing: 8) {
            if mine, let count = row["readCount"].int {
              ChatReceipt(count: count, group: group)
            }
            VStack(alignment: mine ? .trailing : .leading, spacing: 4) {
              if !mine {
                Text(row.s("senderName", "队友") + (bot ? " · AI" : "")).font(.system(size: 13))
                  .foregroundStyle(Color(hex: 0x343A40))
              }
              messageBody.allowsHitTesting(!selectionMode)
            }
          }
          if mine {
            ChatAvatar(name: row.s("senderName", "本人"), mine: true, bot: false)
          } else {
            Spacer(minLength: 36)
          }
        }.contentShape(Rectangle()).onTapGesture(perform: choose).onLongPressGesture(perform: menu)
          .accessibilityAction(named: Text("消息操作"), menu)
        }
      }.padding(.horizontal, 10).padding(.vertical, 9)
       .sheet(item:$webDestination){ChatWebPage(url:$0.url).ignoresSafeArea()}
       .alert("无法打开文章",isPresented:Binding(get:{!articleError.isEmpty},set:{if !$0{articleError=""}})){Button("确定"){articleError=""}}message:{Text(articleError)}
    }
    private var messageBody: some View {
      VStack(alignment: .leading, spacing: 8) {
        if !row.s("recalledAt").isEmpty {
          Text("消息已撤回").foregroundStyle(Oa.sub)
        } else {
          if row["reply"] != .null {
            let quote = row["reply"]
            Button {
              locateReply(quote.s("messageId"))
            } label: {
              VStack(alignment: .leading, spacing: 4) {
                Text("引用 " + quote.s("senderName") + " · " + quote.s("messageCode")).font(
                  .system(size: 13))
                Text(
                  quote.s("text").isEmpty
                    ? (quote["attachmentNames"].rows ?? []).compactMap(\.text).joined(
                      separator: "、") : quote.s("text")
                ).font(.system(size: 14)).lineLimit(3)
              }.foregroundStyle(Oa.sub).padding(8).background(.black.opacity(0.04))
            }.buttonStyle(.plain)
          }
          if !row.s("text").isEmpty && !standaloneChatLink(row.s("text")) && (row["assignmentSubmission"] == .null || assets.isEmpty) {
            if row["markdown"].s("format") == "markdown" {
              AssistantMarkdownText(document: row["markdown"], member: model.member?.memberId ?? "", query: highlight)
                .environment(\.openURL,OpenURLAction(handler:openArticle))
            } else {
            Text(
              markedChatText(
                row.s("text"), query: highlight, mentions: row["mentions"].rows ?? [],
                member: model.member?.memberId ?? "")
            ).font(.system(size: 16)).lineSpacing(4)
            }
          }
          ChatLinkCards(row:row){url in _ = openArticle(url)}
          ForEach(assets, id: \.identity) { asset in
            ChatAssetCard(asset: asset, openVideo: openVideo, openDocumentsInApp: group)
          }
        }
        if row["homeworkLeave"] != .null || row["travelRequest"] != .null {
          ChatAbsenceCard(row: row)
        }
        if row["financeExpense"] != .null {FinanceExpenseCard(initial:row["financeExpense"])}
        if let notice = try? ReleaseAnnouncement(message: row) { ChatReleaseNotice(notice: notice) }
        ForEach(row["sources"].rows ?? [], id: \.fingerprint) { source in
          ChatSourceLink(source: source)
        }
      }.padding(onlyMedia || standaloneChatLink(row.s("text")) ? 0 : 12).background(
        color,
        in: UnevenRoundedRectangle(
          topLeadingRadius: mine ? 12 : 3, bottomLeadingRadius: 12, bottomTrailingRadius: 12,
          topTrailingRadius: mine ? 3 : 12))
    }
  }

  private struct ChatVideoPreview: Identifiable {
    let asset: JSON
    var id: String { asset.s("attachmentId") }
  }

  struct ParityChatPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    @Environment(\.scenePhase) var phase
    let id: String
    let title: String
    var root = false
    var locateID = ""
    var locateQuery = ""
    @State private var rows: [JSON] = []
    @State private var text = ""
    @FocusState private var composerFocused: Bool
    @State private var error = ""
    @State private var stage = ""
    @State private var before: Int?
    @State private var after: Int?
    @State private var history = false
    @State private var chromeScroll = ChatChromeScroll()
    @State private var loaded = false
    @State private var busy = false
    @State private var draft: UploadDraft?
    @State private var cameraDraft: UploadDraft?
    @State private var sharedRecording: VoiceShareInbox.Recording?
    @State private var confirmRemoveRecording = false
    @State private var reply: JSON?
    @State private var selected: Set<String> = []
    @State private var selecting = false
    @State private var confirmHide = false
    @State private var request = RequestIdentity()
    @State private var panel = ""
    @State private var voice = false
    @State private var photos = false
    @State private var files = false
    @State private var mediaKind = "image"
    @State private var camera = false
    @State private var captureVideo = false
    @State private var mentionPicker = false
    @State private var videoPreview: ChatVideoPreview?
    @State private var videoReturnMessageID: String?
    @State private var groupMembers: [JSON] = []
    @State private var mentionCount = 0
    @State private var mentionSnapshot = ""
    @State private var lastRead = 0
    @State private var visibleMessages: Set<String> = []
    @State private var pendingMention: String?
    @State private var absence: [JSON] = []
    @State private var travels: [JSON] = []
    @State private var finance:JSON = .null
    @State private var openingPeer=false
    @State private var loadingOlder=false
    @State private var checkins: JSON = .null
    @State private var menuRow: JSON?
    @State private var reportRow: JSON?
    @State private var blockRow: JSON?
    @State private var recallRow: JSON?
    @State private var isGroup = false
    @State private var jump = ""
    @State private var task: Task<Void, Never>?
    @State private var generation: JSON = .null
    @State private var progressReceivedAt = ProcessInfo.processInfo.systemUptime
    @State private var context: JSON = .null
    private var groupChat: Bool { id == router.groupID || isGroup }
    private var activeChat: Bool {
      phase == .active
        && (root
          ? router.tab == 0 && router.path.isEmpty
          : router.path.last?.kind == .chat && router.path.last?.id == id)
    }
    private let emojis = [
      "😊", "😄", "🎉", "👍", "🙏", "❤️", "☀️", "💪", "👏", "🌹", "🤝", "🤔", "😁", "😉", "🥹", "😍", "😂", "😅", "🤗",
      "👌", "✌️", "🎂", "🎁", "🌙",
    ]
    var body: some View {
      OaPage(
        title: title, root: root,
        actions: {
          Button {
            router.push(.chatInfo, id, title)
          } label: {
            Image(systemName: "ellipsis").font(.system(size: 23)).frame(width: 44, height: 44)
          }
        }
      ) {
        VStack(spacing: 0) {
          if chromeScroll.visible {
          Button {
            router.push(.search, id, "", "all")
          } label: {
            HStack {
              Image(systemName: "magnifyingglass")
              Text("搜索").font(.system(size: 16))
            }.foregroundStyle(.gray).frame(maxWidth: .infinity, minHeight: 36).background(
              .white, in: RoundedRectangle(cornerRadius: 7)
            ).padding(.horizontal, 8).padding(.vertical, 7)
          }.buttonStyle(.plain).background(Oa.bar)
          }
          if mentionCount > 0 && router.dismissedMentions[id] != mentionSnapshot {
            HStack(spacing: 0) {
              Button("有\(mentionCount)条@我的消息 · 点击定位") { Task { await locateMention() } }
                .font(.system(size: 14)).frame(maxWidth: .infinity, minHeight: 44)
              Button {
                router.dismissedMentions[id] = mentionSnapshot
              } label: {
                Image(systemName: "xmark").font(.system(size: 15)).frame(width: 44, height: 44)
              }.accessibilityLabel("关闭@消息提示")
            }.background(Oa.soft).buttonStyle(.plain)
          }
          if id == router.groupID {
            if chromeScroll.visible {
            HStack(spacing:0){
            ScrollView(.horizontal, showsIndicators: false) {
              HStack(spacing: 6) {
                if (finance["ownOutstandingCents"].int ?? 0)>0 {Button("乐捐"){router.push(.financeForm,"contribution")}.font(.system(size:14,weight:.bold)).foregroundStyle(.red).frame(minHeight:44)}
                ForEach(checkins["items"].rows ?? [], id: \.identity) { r in
                  let done =
                    ["on_time", "late"].contains(r.s("status")) && !r.s("submissionId").isEmpty
                    || r["healthSteps"].s("state") == "qualified"
                    || !r.s("homeworkLeave").isEmpty
                  Button(
                    [
                      "work_plan": "计划", "steps": "万步", "scripture_copy": "练字", "video_diary": "视频",
                      "chant_audio": "诵读", "written_assignment": "作业", "company_philosophy": "哲学",
                    ][r.s("type")] ?? r.s("typeName")
                  ) {
                    if r.s("type") == "steps" {
                      router.path = []
                      router.tab = 2
                      return
                    }
                    router.push(
                      .submission, r.s("type"), "", r.adding(["date": checkins["date"]]).fingerprint
                    )
                  }.font(.system(size: 14)).frame(minWidth: 36, minHeight: 44).foregroundStyle(
                    done ? .gray : Oa.blue
                  ).disabled(done || busy)
                }
              }.padding(.horizontal, 8)
            }
            Button("私聊"){router.push(.directory)}.font(.system(size:14)).frame(minWidth:48,minHeight:44).padding(.trailing,8)
            }
            }
            ForEach(absence + travels, id: \.identity) { r in
              Button(r.s("name") + (r["segments"].rows != nil ? "申请出国，待审批" : "申请，待审批")) {
                Task { await locate(r.s("messageId")) }
              }.font(.system(size: 14)).frame(maxWidth: .infinity, minHeight: 44).background(
                Color(hex: 0xFFF1BA))
            }
          }
          if context != .null || !(generation["items"].rows ?? []).isEmpty {
            AssistantGenerationBar(context:context,generation:generation,receivedAt:progressReceivedAt) {
              Task {
                do {
                  _ = try await model.read(base + "/assistant-context", method: "DELETE",body: .body(["clientRequestId": UUID().uuidString]))
                  context = .null
                } catch { self.error = error.localizedDescription }
              }
            }
          }
          if !model.uploadMessages.isEmpty {
            VStack(alignment:.leading,spacing:4){ForEach(model.uploadMessages.keys.sorted(),id:\.self){key in Text(model.uploadMessages[key] ?? "").font(.system(size:13)).frame(maxWidth:.infinity,alignment:.leading)}}.padding(8).background(Oa.soft)
          }
          OaError(error: error).padding(.horizontal, 12)
          ScrollViewReader { proxy in
            GeometryReader { viewport in
              ScrollView {
                // Measure the loaded message window exactly before seeking its tail.
                // Lazy height estimates can leave the initial offset beyond long messages.
                VStack(spacing: 0) {
                  if before != nil {
                    Color.clear.frame(height:1).modifier(MessageVisibility(visible:{visible in if visible && history {Task{await loadOlder()}}}))
                    if loadingOlder {ProgressView()}
                  }
                  if !loaded { ProgressView("正在读取消息…").padding() }
                  if loaded && rows.isEmpty { Text("暂无消息").padding(30) }
                  ForEach(rows, id: \.identity) { r in
                    HStack(spacing: 2) {
                      if selecting {
                        Image(
                          systemName: selected.contains(r.s("messageId"))
                            ? "checkmark.circle.fill" : "circle"
                        ).foregroundStyle(Oa.blue).padding(.leading, 8)
                      }
                      ChatBubble(
                        row: r, mine: r.s("senderId") == model.member?.memberId,
                        selected: selected.contains(r.s("messageId")),
                        highlight: r.s("messageId") == locateID ? locateQuery : "",
                        showTime: showTime(r),
                        group: groupChat, selectionMode: selecting,
                        choose: {
                          hideKeyboard()
                          if selecting { toggle(r.s("messageId")) }
                        },
                        menu: {
                          menuRow = r
                          hideKeyboard()
                        }, peer: { Task { await openPeer(r) } },
                        locateReply: { mid in Task { await locate(mid) } },
                        openVideo: { asset in
                          history = true
                          videoReturnMessageID = r.s("messageId")
                          hideKeyboard()
                          videoPreview = ChatVideoPreview(asset: asset)
                        })
                    }.id(r.s("messageId")).modifier(
                      MessageVisibility(visible: { seen in
                        let mid = r.s("messageId")
                        if seen {
                          visibleMessages.insert(mid)
                          Task { await acknowledge(r) }
                        } else {
                          visibleMessages.remove(mid)
                        }
                      }))
                  }
                  if after != nil { Button("加载后续消息") { Task { await loadAfter() } } }
                  Color.clear.frame(height: 1).id("tail")
                }.padding(.bottom, 10)
                  // Short conversations start at the top; overflow still scrolls to the tail.
                  .frame(minHeight: viewport.size.height, alignment: .top)
              }.scrollDismissesKeyboard(.immediately)
                .simultaneousGesture(TapGesture().onEnded { hideKeyboard() })
                .simultaneousGesture(DragGesture().onChanged { value in
                  guard abs(value.translation.height) > abs(value.translation.width) else { return }
                  if abs(value.translation.height) > 12 { history = true }
                  withAnimation(.easeInOut(duration: 0.16)) {
                    chromeScroll.drag(to: Double(value.translation.height))
                  }
                }.onEnded { _ in chromeScroll.endDrag() })
                .defaultScrollAnchor(.bottom).background(Oa.bar).onChange(of: jump) { _, value in
                if !value.isEmpty { withAnimation { proxy.scrollTo(value, anchor: .bottom) } }
              }.onChange(of: rows.last?.s("messageId")) { _, _ in
                if !history { DispatchQueue.main.async { proxy.scrollTo("tail", anchor: .bottom) } }
              }.onChange(of: viewport.size.height) { _, _ in
                if !history { DispatchQueue.main.async { proxy.scrollTo("tail", anchor: .bottom) } }
              }.onAppear {
                if !history { DispatchQueue.main.async { proxy.scrollTo("tail", anchor: .bottom) } }
              }
            }
            .fullScreenCover(item: $videoPreview, onDismiss: {
              if let mid = videoReturnMessageID, !visibleMessages.contains(mid) {
                proxy.scrollTo(mid, anchor: .center)
              }
              videoReturnMessageID = nil
            }) { preview in
              let asset = preview.asset
              let chatAsset = asset.adding(["_scope": .string("chat")])
              ParityMediaPage(route: PageRoute(.media, "", asset.s("originalName"), chatAsset.fingerprint),
                close: { videoPreview = nil })
            }
          }
          if history {
            Button("回到最新消息") {
              history = false
              Task {
                await load()
                jump = "tail"
              }
            }.frame(maxWidth: .infinity, minHeight: 44).background(.white)
          }
          if selecting {
            selectionBar.disabled(model.isDemo)
          } else {
            composer.disabled(model.isDemo)
          }
        }
      }.task(id: "\(activeChat)-\(root ? router.groupEntryRevision : 0)-\(locateID)-\(locateQuery)")
      {
        guard activeChat else { return }
        if root && locateID.isEmpty {
          history = false
          jump = ""
        }
        await initial()
        if !locateID.isEmpty { await locate(locateID) }
        var first = true
        while !Task.isCancelled {
          await load()
          if first && !history { jump = "tail" }
          first = false
          do { try await Task.sleep(nanoseconds: 4_000_000_000) } catch { return }
        }
      }
      .sheet(isPresented: $photos) {
        NativePhotoPicker(
          limit: max(1, 9 - (draft?.files.count ?? 0)),
          filter: mediaKind == "video" ? .videos : .images, kind: mediaKind == "video" ? "视频" : "图片"
        ) { urls in
          photos = false
          prepare(urls, remove: true)
        }
      }
      .fileImporter(
        isPresented: $files, allowedContentTypes: mediaKind == "audio" ? [.audio] : [.data],
        allowsMultipleSelection: true
      ) { r in
        if case .success(let urls) = r {
          prepare(urls)
        } else if case .failure(let e) = r {
          error = e.localizedDescription
        }
      }
      .sheet(isPresented: $camera) {
        CameraCapture(video: captureVideo) { url in
          camera = false
          if let url {
            if captureVideo { prepare([url], remove: true) }
            else { sendCamera(url) }
          }
        }
      }
      .sheet(isPresented: $mentionPicker) { mentionSheet }
      .sheet(isPresented:Binding(get:{reportRow != nil},set:{if !$0{reportRow=nil}})){if let row=reportRow{ContentReportSheet(row:row)}}
      .alert("屏蔽这个成员？",isPresented:Binding(get:{blockRow != nil},set:{if !$0{blockRow=nil}})){
        Button("屏蔽",role:.destructive){if let row=blockRow{Task{await blockPerson(row)}};blockRow=nil}
        Button("取消",role:.cancel){blockRow=nil}
      }message:{Text("不再显示该成员的消息和引用，双方不能继续私聊。可在“我的→内容与安全”解除。")}
      .alert("撤回这条消息？",isPresented:Binding(get:{recallRow != nil},set:{if !$0{recallRow=nil}})){Button("撤回",role:.destructive){if let row=recallRow{Task{await runAction("recall",ids:[row.s("messageId")])};recallRow=nil}};Button("取消",role:.cancel){recallRow=nil}}message:{Text("所有人将不再看到原内容。若关联打卡作业，本次上传会从有效作业中移除，可重新上传；重新上传按新的提交时间计算。 ")}
      .alert("删除\(selected.count)条消息？", isPresented: $confirmHide) {
        Button("删除", role: .destructive) { Task { await runAction("hide", ids: Array(selected)) } }
        Button("取消", role: .cancel) {}
      } message: {
        Text("仅从你自己的会话中隐藏，其他队友仍可查看，服务器保留原始消息和作业档案。")
      }
      .alert("移除这条待添加录音？", isPresented: $confirmRemoveRecording) {
        Button("移除", role: .destructive) {
          if let inbox = VoiceShareInbox.shared(), let recording = sharedRecording {
            do { try inbox.remove(recording); refreshSharedRecording() }
            catch { self.error = error.localizedDescription }
          }
        }
        Button("取消", role: .cancel) {}
      } message: {
        Text("原录音仍保留在语音备忘录。")
      }
      .onChange(of: reply) { _, value in
        guard var current = draft else { return }
        current.quotedMessage = value
        do {
          try model.drafts.save(current)
          draft = current
        } catch { self.error = error.localizedDescription }
      }
      .overlay {
        if let row = menuRow {
          ZStack {
            Color.black.opacity(0.18).ignoresSafeArea().onTapGesture { menuRow = nil }
            ChatActionGrid(canRecall:ChatRecall.canRecall(row),canReport:row.s("senderId") != model.member?.memberId && !model.isDemo) { op in
              menuRow = nil
              if op == "quote" {
                reply = row
                panel = ""
              } else {
                menu(op, row)
              }
            }
          }
        }
      }
      .onChange(of: activeChat) { _, active in
        if !active && composerFocused { hideKeyboard() }
      }
      .onChange(of: composerFocused) { _, focused in
        if focused { panel = "" }
      }
      .toolbar {
        ToolbarItemGroup(placement: .keyboard) {
          if composerFocused {
            if groupChat {
              Button("提醒群成员", systemImage: "at") { showMentions() }
                .accessibilityIdentifier("chat-open-mentions")
            }
            Spacer()
            Button("收起键盘", systemImage: "keyboard.chevron.compact.down") { hideKeyboard() }
              .accessibilityIdentifier("chat-dismiss-keyboard")
          }
        }
      }
      .onDisappear {
        composerFocused = false
        task?.cancel()
      }
    }
    private var base: String { "/social/conversations/" + id }
    private var selectionBar: some View {
      HStack {
        Button("取消") {
          selecting = false
          selected = []
        }
        Text("\(selected.count)/50").font(.system(size: 14))
        Spacer()
        Button("转发") { forward() }
        Button("收藏") { Task { await runAction("favorite", ids: Array(selected)) } }
        Button("删除") { confirmHide = true }
      }.font(.system(size: 14)).padding(12).background(.white).disabled(busy)
    }
    private var composer: some View {
      VStack(spacing: 6) {
        if let recording = sharedRecording {
          HStack {
            Label(recording.name, systemImage: "waveform").lineLimit(1)
            Spacer()
            Button("添加到草稿") { attachSharedRecording(recording) }
              .disabled(busy || draft == nil)
            Button { confirmRemoveRecording = true } label: {
              Image(systemName: "xmark.circle")
            }.accessibilityLabel("移除待添加录音").disabled(busy)
          }.font(.system(size: 14)).padding(.horizontal, 12).frame(minHeight: 44)
        }
        if cameraDraft?.files.isEmpty == false && !busy {
          HStack {
            Label("照片发送未完成", systemImage: "exclamationmark.circle")
            Spacer()
            Button("重试发送") { sendCamera() }
          }.font(.system(size: 14)).padding(8)
        }
        if let reply {
          HStack {
            Text("引用 " + reply.s("senderName") + "：" + reply.s("text")).lineLimit(2).font(
              .system(size: 14))
            Spacer()
            Button("取消引用") { self.reply = nil }
          }.padding(8)
        }
        if let draft, !draft.files.isEmpty {
          ScrollView(.horizontal) {
            HStack {
              ForEach(draft.files) { f in
                HStack {
                  Image(systemName: "doc")
                  Text(f.name).font(.system(size: 13)).lineLimit(1)
                  Button {
                    do { self.draft = try model.drafts.remove(fileID: f.id, from: draft) } catch {
                      self.error = error.localizedDescription
                    }
                  } label: {
                    Image(systemName: "xmark.circle")
                  }
                }.padding(8).background(.white, in: RoundedRectangle(cornerRadius: 8))
              }
            }.padding(.horizontal, 8)
          }
        }
        if !stage.isEmpty { Text(stage).font(.system(size: 13)).foregroundStyle(Oa.sub) }
        HStack(spacing: 5) {
          Button {
            if !voice { hideKeyboard() }
            voice.toggle()
            panel = ""
            if !voice { composerFocused = true }
          } label: {
            Image(systemName: voice ? "keyboard" : "waveform.circle").font(.system(size: 27)).frame(
              width: 40, height: 44)
          }
          if voice {
            HoldToRecord { prepare([$0], remove: true) }
          } else {
            TextField("输入消息", text: $text, axis: .vertical).font(.system(size: 17)).lineLimit(1...4)
              .focused($composerFocused)
              .accessibilityIdentifier("chat-message-input")
              .padding(.horizontal, 10).padding(.vertical, 8).background(
                .white, in: RoundedRectangle(cornerRadius: 4)
              ).onChange(of: text) { _, v in
                persistText(v)
                if (v.hasSuffix("@") || v.hasSuffix("＠")) && groupChat { showMentions() }
              }
          }
          Button {
            panel = panel == "emoji" ? "" : "emoji"
            voice = false
            hideKeyboard()
          } label: {
            Image(systemName: "face.smiling").font(.system(size: 27)).frame(width: 40, height: 44)
          }
          if !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            || draft?.files.isEmpty == false
          {
            Button {
              send()
            } label: {
              Text(busy ? "发送中" : "发送").font(.system(size: 14)).foregroundStyle(.white).padding(
                .horizontal, 12
              ).frame(minHeight: 36).background(Oa.blue, in: RoundedRectangle(cornerRadius: 4))
            }
          } else {
            Button {
              panel = panel == "more" ? "" : "more"
              voice = false
              hideKeyboard()
            } label: {
              Image(systemName: "plus.circle").font(.system(size: 27)).frame(width: 40, height: 44)
            }
          }
        }.padding(.horizontal, 4).padding(.vertical, 5)
        if panel == "emoji" {
          LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 6), spacing: 8) {
            ForEach(emojis, id: \.self) { e in
              Button(e) { if (text + e).utf16.count <= 4000 { text += e } }.font(.system(size: 28))
                .frame(height: 40)
            }
          }.padding(10)
          Button("删除前一个表情") { if !text.isEmpty { text.removeLast() } }.font(.system(size: 14))
        }
        if panel == "more" { attachmentPanel }
      }.background(Color(hex: 0xF5F6F8)).disabled(busy)
    }
    private var attachmentPanel: some View {
      LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 4), spacing: 16) {
        tool("图片", "photo") {
          mediaKind = "image"
          photos = true
        }
        tool("视频", "video") {
          mediaKind = "video"
          photos = true
        }
        tool("音频", "waveform") {
          mediaKind = "audio"
          files = true
        }
        tool("文件", "doc") {
          mediaKind = "file"
          files = true
        }
        tool("拍照", "camera") {
          captureVideo = false
          camera = true
        }
        tool("录像", "video.badge.plus") {
          captureVideo = true
          camera = true
        }
        if groupChat { tool("@队友", "at") { showMentions() } }
        if id == router.groupID {
          tool("提交作业", "checkmark.circle") {
            router.tab = 2
            router.path = []
          }
        }
      }.padding(12)
    }
    private func tool(_ name: String, _ icon: String, _ action: @escaping () -> Void) -> some View {
      Button {
        panel = ""
        action()
      } label: {
        VStack(spacing: 8) {
          Image(systemName: icon).font(.system(size: 27)).frame(width: 56, height: 56).background(
            .white, in: RoundedRectangle(cornerRadius: 12))
          Text(name).font(.system(size: 14)).foregroundStyle(Oa.sub)
        }
      }
    }
    private var mentionSheet: some View {
      NavigationStack {
        List {
          Button { insertMention("所有人") } label: {
            Label("所有人", systemImage: "person.2.fill")
          }.accessibilityIdentifier("chat-mention-everyone")
          ForEach(groupMembers, id: \.identity) { m in
            Button { insertMention(m.s("name")) } label: {
              HStack {
                OaAvatar(name: m.s("name"), number: m.yes("isBot") ? "AI" : m.s("studentNo"))
                Text(m.s("name"))
              }
            }
          }
        }.navigationTitle("选择提醒的队友").toolbar { Button("取消") { mentionPicker = false } }
      }
    }
    private func insertMention(_ name: String) {
      var prefix = (text.hasSuffix("@") || text.hasSuffix("＠")) ? String(text.dropLast()) : text
      if let last = prefix.last, !last.isWhitespace { prefix.append(" ") }
      let updated = prefix + "@" + name + " "
      guard updated.utf16.count <= 4000 else {
        error = "超过单条消息长度，请删减后再选择"
        mentionPicker = false
        return
      }
      text = updated
      mentionPicker = false
    }
    private func hideKeyboard() {
      composerFocused = false
      UIApplication.shared.sendAction(
        #selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
    }
    private func toggle(_ mid: String) {
      if selected.contains(mid) {
        selected.remove(mid)
      } else if selected.count < 50 {
        selected.insert(mid)
      }
    }
    private func menu(_ op: String, _ row: JSON) {
      let mid = row.s("messageId")
      switch op {
      case "report": hideKeyboard();reportRow=row
      case "block": hideKeyboard();blockRow=row
      case "copy":
        UIPasteboard.general.string =
          row.s("text").isEmpty
          ? (row["attachments"].rows ?? []).map { $0.s("originalName") }.joined(separator: "\n")
          : row.s("text")
      case "code":
        if row.s("messageCode").isEmpty {
          stage = "此消息编号待读取，请刷新后重试"
        } else {
          UIPasteboard.general.string = row.s("messageCode")
          stage = "已复制编号 " + row.s("messageCode")
        }
      case "select":
        selecting = true
        selected = [mid]
      case "forward":
        selected = [mid]
        forward()
      case "recall": recallRow=row
      case "hide":
        selected = [mid]
        confirmHide = true
      default: Task { await runAction(op, ids: [mid]) }
      }
    }
    private func forward() {
      guard !selected.isEmpty else { return }
      router.push(.forward, id, "转发消息", JSON.array(selected.sorted().map(JSON.string)).fingerprint)
    }
    private func blockPerson(_ row:JSON)async{
      do{
        _=try await model.read("/social/safety/blocks",method:"POST",body:.object(["clientRequestId":.string(UUID().uuidString),"memberId":.string(row.s("senderId")),"blocked":.bool(true)]))
        rows=[];reply=nil;stage="已屏蔽该成员";await load()
      }catch{self.error=error.localizedDescription}
    }
    private func runAction(_ op: String, ids: [String]) async {
      guard !busy, !ids.isEmpty else { return }
      busy = true
      defer { busy = false }
      do {
        var body = JSON.object([
          "operation": .string(op), "messageIds": .array(ids.sorted().map(JSON.string)),
        ])
        let key = request.key(for: body.fingerprint)
        body = body.adding(["clientRequestId": .string(key)])
        let result = try await model.read(base + "/message-actions", method: "POST", body: body)
        if op == "recall" {rows=ChatRecall.apply(rows,updates:result["recalled"].rows ?? []);reply=nil}
        if op == "hide" { rows.removeAll { ids.contains($0.s("messageId")) } }
        selected = []
        selecting = false
        stage = op == "recall" ? "已撤回，对应作业已同步更新" : op == "hide" ? "已从自己的会话中删除" : op == "favorite" ? "已收藏" : "操作完成"
      } catch { self.error = error.localizedDescription }
    }
    private func initial() async {
      refreshSharedRecording()
      if let chats = (try? await model.read("/social/conversations"))?["items"].rows,
        let chat = chats.first(where: { $0.s("conversationId") == id })
      {
        isGroup = chat.s("kind") == "group"
      }
      if draft == nil, let owner = model.member?.memberId {
        do {
          draft = try model.drafts.loadOrCreate(owner: owner, date: "chat", type: "chat-" + id)
          text = draft?.title ?? ""
          reply = draft?.quotedMessage
        } catch { self.error = error.localizedDescription }
      }
      if let owner = model.member?.memberId {
        do {
          cameraDraft = try model.drafts.loadOrCreate(owner: owner, date: "chat", type: "camera-" + id)
        } catch { self.error = error.localizedDescription }
      }
    }
    private func refreshSharedRecording() {
      guard !model.isDemo, model.member != nil, let inbox = VoiceShareInbox.shared() else {
        sharedRecording = nil
        return
      }
      do { sharedRecording = try inbox.first() }
      catch { self.error = "读取待添加录音失败，请稍后再试。" }
    }
    private func attachSharedRecording(_ recording: VoiceShareInbox.Recording) {
      guard !busy, let current = draft, current.owner == model.member?.memberId,
        let inbox = VoiceShareInbox.shared() else { return }
      let identifier = recording.id.uuidString.lowercased()
      guard current.files.count < 9 || current.files.contains(where: { $0.id == identifier }) else {
        error = "单条消息最多9份附件，请先发送或移除部分附件"
        return
      }
      busy = true
      error = ""
      let store = model.drafts
      task = Task { @MainActor in
        defer { busy = false }
        do {
          let next = try await Task.detached(priority: .userInitiated) {
            try store.add(source: recording.url, name: recording.name, contentType: "audio/mp4",
              to: current, identifier: recording.id)
          }.value
          draft = next
          try inbox.remove(recording)
          refreshSharedRecording()
          stage = "录音已添加到草稿"
        } catch { self.error = error.localizedDescription }
      }
    }
    private func clearRecalledQuote(_ updates:[JSON]){let ids=Set(updates.map{$0.s("messageId")});if let current=reply,ids.contains(current.s("messageId")){reply=nil};if let current=menuRow,ids.contains(current.s("messageId")){menuRow=nil}}
    private func load() async {
      guard !busy else { return }
      do {
        if history {let updates=try await model.read(base+"/recalls");rows=ChatRecall.apply(rows,updates:updates["recalledMessages"].rows ?? []);clearRecalledQuote(updates["recalledMessages"].rows ?? [])}
        else {
          let r = try await model.read(base + "/messages")
          let fresh = try r["items"].requiredRows(idKey: "messageId")
          if !history {
            rows = ChatRecall.apply(try ParityContract.mergeMessages([], fresh, hidden: []),updates:r["recalledMessages"].rows ?? []);clearRecalledQuote(r["recalledMessages"].rows ?? [])
            before = r["nextCursor"].int
            loaded = true
          }
        }
        error = ""
        if groupChat {
          let alerts = try await model.read(base + "/mentions")
          mentionCount = alerts["pendingCount"].int ?? 0
          mentionSnapshot =
            String(mentionCount) + ":"
            + (alerts["items"].rows ?? [])
            .map { $0.s("messageId") }.sorted().joined(separator: "|")
        }
        if id == router.groupID {
          finance = (try? await model.read(base+"/finance")) ?? .null
          checkins = (try? await model.read("/checkins")) ?? .null
          absence = ((try? await model.read(base + "/homework-leaves"))?["items"].rows ?? []).filter
          { $0.yes("canDecide") }
          travels = ((try? await model.read(base + "/travel-requests"))?["items"].rows ?? []).filter
          { $0.yes("canDecide") }
        }
        if let progress = try? await model.read(base + "/assistant-context") {
          context = progress["active"]
          generation = progress["generation"]
          progressReceivedAt = ProcessInfo.processInfo.systemUptime
        }
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
    private func loadOlder() async {
      guard let before, !busy, !loadingOlder, videoPreview == nil else { return }
      loadingOlder=true
      defer{loadingOlder=false}
      history = true
      do {
        let r = try await model.read(base + "/messages", query: ["before": String(before)])
        rows = try ParityContract.mergeMessages(
          rows, r["items"].requiredRows(idKey: "messageId"), hidden: [])
        self.before = r["nextCursor"].int
      } catch { self.error = error.localizedDescription }
    }
    private func loadAfter() async {
      guard let after else { return }
      do {
        let r = try await model.read(base + "/messages", query: ["after": String(after)])
        rows = try ParityContract.mergeMessages(
          rows, r["items"].requiredRows(idKey: "messageId"), hidden: [])
        self.after = r["afterCursor"].int
      } catch { self.error = error.localizedDescription }
    }
    private func locate(_ mid: String) async {
      do {
        let r = try await model.read(base + "/messages/\(try safeID(mid))/context")
        rows = try ParityContract.mergeMessages([], r["items"].requiredRows(idKey: "messageId"), hidden: [])
        history = true
        loaded = true
        before = r["nextCursor"].int
        after = r["afterCursor"].int
        jump = mid
      } catch { self.error = error.localizedDescription }
    }
    private func locateMention() async {
      do {
        let r = try await model.read(base + "/mentions")
        if let first = r["items"].rows?.first {
          pendingMention = first.s("messageId")
          await locate(first.s("messageId"))
          if visibleMessages.contains(first.s("messageId")),
            let row = rows.first(where: { $0.s("messageId") == first.s("messageId") })
          {
            await acknowledge(row)
          }
        }
      } catch { self.error = error.localizedDescription }
    }
    private func showTime(_ row: JSON) -> Bool {
      guard let i = rows.firstIndex(where: { $0.s("messageId") == row.s("messageId") }), i > 0
      else { return true }
      let f = ISO8601DateFormatter()
      f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
      func parse(_ s: String) -> Date? { f.date(from: s) ?? ISO8601DateFormatter().date(from: s) }
      guard let a = parse(rows[i - 1].s("createdAt")), let b = parse(row.s("createdAt")) else {
        return false
      }
      return b.timeIntervalSince(a) >= 300
    }
    private func acknowledge(_ row: JSON) async {
      guard !model.isDemo, activeChat, videoPreview == nil,
        let seq = row["seq"].int, visibleMessages.contains(row.s("messageId"))
      else { return }
      do {
        if seq > lastRead {
          _ = try await model.read(
            base + "/read", method: "POST",
            body: .object([
              "clientRequestId": .string(UUID().uuidString),
              "lastReadSeq": ParityContract.integer(seq),
            ]))
          lastRead = max(lastRead, seq)
        }
        if pendingMention == row.s("messageId") {
          _ = try await model.read(
            base + "/mentions/\(try safeID(row.s("messageId")))/read", method: "POST",
            body: .object([
              "clientRequestId": .string(UUID().uuidString),
              "visibleSeq": ParityContract.integer(seq),
            ]))
          pendingMention = nil
          mentionCount = max(0, mentionCount - 1)
        }
      } catch { self.error = error.localizedDescription }
    }
    private func showMentions() {
      guard !mentionPicker else { return }
      hideKeyboard()
      mentionPicker = true
      Task { await loadMentionMembers() }
    }
    private func loadMentionMembers() async {
      do {
        let r = try await model.read("/social/groups/\(try safeID(id))")
        groupMembers = try r["members"].requiredRows(idKey: "memberId")
      } catch { self.error = error.localizedDescription }
    }
    private func openPeer(_ r: JSON) async {
      guard !openingPeer,r.s("senderId") != model.member?.memberId, !r.s("senderId").isEmpty else { return }
      openingPeer=true;defer{openingPeer=false}
      let originPath=router.path,originTab=router.tab
      do {
        let c = try await model.read(
          "/social/conversations", method: "POST",
          body: .body(["clientRequestId": UUID().uuidString, "memberId": r.s("senderId")]))
        guard activeChat,router.path==originPath,router.tab==originTab else{return}
        if c.s("conversationId") != id {router.push(.chat,c.s("conversationId"),r.s("senderName"))}
      } catch { self.error = error.localizedDescription }
    }
    private func persistText(_ value: String) {
      guard !busy, var draft else { return }
      draft.title = value
      do {
        try model.drafts.save(draft)
        self.draft = draft
      } catch { self.error = error.localizedDescription }
    }
    private func prepare(_ urls: [URL], remove: Bool = false) {
      guard !busy, let original = draft else { return }
      guard original.files.count + urls.count <= 9 else {
        error = "单条消息最多9份附件"
        if remove { urls.forEach(cleanPickedFile) }
        return
      }
      busy = true
      error = ""
      task = Task { @MainActor in
        defer {
          busy = false
          if remove { urls.forEach(cleanPickedFile) }
        }
        do {
          var current = original
          for url in urls {
            try Task.checkCancellation()
            let access = url.startAccessingSecurityScopedResource()
            defer { if access { url.stopAccessingSecurityScopedResource() } }
            let p = try await MediaPreparation.prepare(url)
            defer { if p.temporary { try? FileManager.default.removeItem(at: p.url) } }
            current = try model.drafts.add(
              source: p.url, name: p.name, contentType: p.mime, to: current)
            draft = current
          }
          stage = "素材已保存，尚未发送"
        } catch { self.error = error.localizedDescription }
      }
    }
    // The camera confirmation is the send action; unrelated composer drafts stay untouched.
    private func sendCamera(_ source: URL? = nil) {
      guard !busy, let owner = model.member?.memberId else { return }
      if source != nil && cameraDraft?.files.isEmpty == false {
        error = "上张照片尚未确认发送，请先点重试发送"
        if let source { try? FileManager.default.removeItem(at: source) }
        return
      }
      busy = true
      error = ""
      stage = "正在发送照片…"
      panel = ""
      task = Task { @MainActor in
        var released = false
        defer {
          if !released { busy = false }
          if let source { try? FileManager.default.removeItem(at: source) }
          cameraDraft = try? model.drafts.loadOrCreate(owner: owner, date: "chat", type: "camera-" + id)
        }
        do {
          let progress: @Sendable (String) -> Void = { message in
            Task { @MainActor in stage = message }
          }
          if let source {
            let p = try await MediaPreparation.prepare(source)
            defer { if p.temporary { try? FileManager.default.removeItem(at: p.url) } }
            try await model.cameraSender.capture(
              source: p.url, name: p.name, owner: owner, conversation: id, stage: progress)
          } else {
            try await model.cameraSender.retry(owner: owner, conversation: id, stage: progress)
          }
          stage = ""
          cameraDraft = try model.drafts.loadOrCreate(owner: owner, date: "chat", type: "camera-" + id)
          history = false
          released = true
          busy = false
          await load()
          jump = "tail"
        } catch is CancellationError {
          stage = "照片尚未确认发送，可重试发送"
        } catch {
          self.error = error.localizedDescription
          stage = "照片发送未完成，请重试发送"
        }
      }
    }
    private func send() {
      guard !busy, let original = draft else { return }
      // Sending ends editing. Re-enabling the composer after the request must not restore focus.
      hideKeyboard()
      panel = ""
      busy = true
      error = ""
      task = Task { @MainActor in
        defer { busy = false }
        do {
          let ctx = try await model.api.context(for: original.owner)
          var ids: [String] = []
          for file in original.files {
            let url = try model.drafts.fileURL(file, draft: original)
            let r = try await model.assets.upload(
              file: file, url: url, scope: base + "/attachments", owner: original.owner
            ) { message in Task { @MainActor in stage = message } }
            ids.append(r.s("attachmentId"))
          }
          let intent = try ParityContract.message(
            text: text, attachments: ids, reply: reply?.s("messageId"), requestID: "")
          let saved = try model.drafts.bindAction(intent, to: original)
          draft = saved
          guard let action = saved.actionID else { throw ClientError.invalidResponse }
          let body = intent.adding(["clientRequestId": .string(action)])
          _ = try await model.api.request(
            base + "/messages", method: "POST", body: body, session: ctx)
          try await model.api.requireContext(ctx)
          draft = try model.drafts.clear(saved)
          text = ""
          reply = nil
          stage = ""
          history = false
          busy = false
          await load()
          jump = "tail"
        } catch is CancellationError { stage = "已暂停，素材仍保留在本机" } catch {
          self.error = error.localizedDescription
          stage = "未确认发送成功，素材已保留；重试将使用同一请求"
        }
      }
    }
  }
  struct MessageVisibility: ViewModifier {
    let visible: (Bool) -> Void
    @ViewBuilder func body(content: Content) -> some View {
      if #available(iOS 18.0, *) {
        content.onScrollVisibilityChange(threshold: 0.8, visible)
      } else {
        content
      }
    }
  }
#endif
