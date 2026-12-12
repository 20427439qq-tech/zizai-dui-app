#if os(iOS)
  import SwiftUI
  import ZzdCore

  private struct ChatSearchFilters: Equatable {
    let query: String
    let kind: String
    let date: String?

    var isEmpty: Bool { query.isEmpty && kind == "all" && date == nil }
  }

  struct ParityChatToolsPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    let route: PageRoute
    @State private var query = ""
    @State private var kind: String
    @State private var searchDate: String?
    @State private var dateDraft = Date()
    @State private var showDatePicker = false
    @State private var rows: [JSON] = []
    @State private var peers: [JSON] = []
    @State private var cursor: Int?
    @State private var error = ""
    @State private var busy = false
    @State private var loadGeneration = UUID()
    @State private var loaded = false
    @State private var target: JSON?
    @State private var confirm = false
    @State private var request = RequestIdentity()
    private let kinds = [
      ("all", "全部"), ("image", "图片"), ("video", "视频"), ("audio", "音频"), ("document", "文档"),
    ]
    private let dateZone = TimeZone(identifier: "Asia/Shanghai")!
    private var dateFormatter: DateFormatter {
      let formatter = DateFormat.formatter()
      formatter.timeZone = dateZone
      return formatter
    }
    private var searchFilters: ChatSearchFilters {
      ChatSearchFilters(
        query: query.trimmingCharacters(in: .whitespacesAndNewlines), kind: kind, date: searchDate)
    }

    init(route: PageRoute) {
      self.route = route
      _kind = State(initialValue: route.kind == .search && !route.argument.isEmpty ? route.argument : "all")
    }

    private var title: String {
      switch route.kind {
      case .favorites: return "本会话收藏"
      case .code: return "按编号定位消息"
      case .forward: return "转发消息"
      default: return "查找聊天内容"
      }
    }
    var body: some View {
      OaPage(title: title, actions: { EmptyView() }) {
        VStack(spacing: 0) {
          if route.kind == .code {
            VStack(spacing: 16) {
              OaField(label: "4或5位消息编号", text: $query)
              OaButton("定位", solid: true, enabled: query.count >= 4 && query.count <= 5 && !busy) {
                Task { await code() }
              }
              OaError(error: error)
            }.padding(16)
          } else {
            if route.kind != .favorites {
              OaField(label: route.kind == .forward ? "搜索队友姓名" : "搜索聊天文字、发送人或文件名", text: $query)
                .padding(12)
            }
            if route.kind == .search {
              ScrollView(.horizontal, showsIndicators: false) {
                HStack {
                  ForEach(kinds, id: \.0) { key, label in
                    Button {
                      kind = key
                    } label: {
                      Text(label).font(.system(size: 14)).padding(.horizontal, 14).frame(
                        minHeight: 40
                      ).background(kind == key ? Oa.blue : .white, in: Capsule()).foregroundStyle(
                        kind == key ? .white : Oa.blue)
                    }
                  }
                }.padding(.horizontal, 12)
              }
              HStack(spacing: 12) {
                Button {
                  dateDraft = searchDate.flatMap { dateFormatter.date(from: $0) } ?? Date()
                  showDatePicker = true
                } label: {
                  Label(searchDate ?? "按日期", systemImage: "calendar")
                    .font(.system(size: 14)).padding(.horizontal, 12).frame(minHeight: 44)
                    .foregroundStyle(Oa.blue)
                    .background(.white, in: RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(Oa.line))
                }.buttonStyle(.plain)
                if searchDate != nil {
                  Button("清除日期") { searchDate = nil }
                    .font(.system(size: 14)).foregroundStyle(Oa.blue)
                }
                Spacer()
              }.padding(.horizontal, 12).padding(.top, 6)
            }
            if busy { ProgressView().padding(8) }
            OaError(error: error) { Task { await load() } }.padding(.horizontal, 16)
            ScrollView {
              LazyVStack(spacing: 1) {
                if loaded && rows.isEmpty && route.kind != .forward {
                  Text(
                    searchFilters.isEmpty && route.kind == .search
                      ? "输入关键词或选择日期，查找可见历史消息" : route.kind == .favorites ? "暂无收藏" : "未找到匹配消息"
                  ).font(.system(size: 15)).padding(18)
                }
                if route.kind == .forward {
                  Text("已选 \(route.json.rows?.count ?? 0) 条 · 选择接收会话").font(.system(size: 14))
                    .padding(12)
                  ForEach(
                    rows.filter { query.isEmpty || $0.s("name").contains(query) }, id: \.identity
                  ) { r in
                    Button {
                      target = r
                      confirm = true
                    } label: {
                      HStack {
                        OaAvatar(name: r.s("name"))
                        Text(r.s("name"))
                        Spacer()
                        Image(systemName: "chevron.right")
                      }.padding(14).background(.white)
                    }.buttonStyle(.plain)
                  }
                  ForEach(
                    peers.filter { query.isEmpty || $0.s("name").contains(query) }, id: \.identity
                  ) { p in
                    Button {
                      target = p
                      confirm = true
                    } label: {
                      HStack {
                        OaAvatar(name: p.s("name"), number: p.s("studentNo"))
                        Text(p.s("name"))
                        Spacer()
                      }.padding(14).background(.white)
                    }.buttonStyle(.plain)
                  }
                } else {
                  ForEach(rows, id: \.identity) { r in resultRow(r) }
                }
                if cursor != nil {
                  Button("更多结果") { Task { await load(more: true) } }.padding(14).disabled(busy)
                }
              }
            }
          }
        }
      }.onChange(of: query) { _, v in
        if route.kind == .code {
          let code = String(v.uppercased().prefix(5))
          if code != query { query = code }
        } else if v.utf16.count > 80 {
          query = String(v.prefix(80))
        }
      }.task {
        if route.kind == .favorites || route.kind == .forward { await load() }
      }.task(id: searchFilters) {
        guard route.kind == .search else { return }
        loadGeneration = UUID()
        rows = []
        cursor = nil
        error = ""
        loaded = searchFilters.isEmpty
        busy = !loaded
        guard !loaded else { return }
        do {
          try await Task.sleep(nanoseconds: 300_000_000)
          try Task.checkCancellation()
          await load()
        } catch {}
      }
      .sheet(isPresented: $showDatePicker) {
        VStack(spacing: 10) {
          HStack {
            Button("取消") { showDatePicker = false }
            Spacer()
            Text("选择日期").font(.headline)
            Spacer()
            Button("确定") {
              searchDate = dateFormatter.string(from: dateDraft)
              showDatePicker = false
            }.fontWeight(.semibold)
          }.padding(.horizontal, 16).padding(.top, 16)
          DatePicker("消息日期", selection: $dateDraft, in: ...Date(), displayedComponents: .date)
            .labelsHidden().datePickerStyle(.wheel)
            .environment(\.calendar, Calendar(identifier: .gregorian))
            .environment(\.locale, Locale(identifier: "zh_CN"))
            .environment(\.timeZone, dateZone)
          Text("北京时间").font(.system(size: 13)).foregroundStyle(Oa.sub)
        }.presentationDetents([.height(330)])
      }
      .alert("转发给" + (target?.s("name") ?? ""), isPresented: $confirm) {
        Button("转发") { Task { await forward() } }
        Button("取消", role: .cancel) {}
      } message: {
        Text("将发送\(route.json.rows?.count ?? 0)条消息及其中的图片、视频和文件。")
      }
    }
    private func resultRow(_ r: JSON) -> some View {
      VStack(alignment: .leading, spacing: 7) {
        Button {
          locate(r.s("messageId"))
        } label: {
          VStack(alignment: .leading, spacing: 7) {
            HStack {
              Text(r.s("senderName")).font(.system(size: 15, weight: .semibold))
              Spacer()
              Text(
                (route.kind == .favorites ? "编号 " + r.s("messageCode") + " · " : "")
                  + displayTime(r.s("createdAt"))
              ).font(.system(size: 13)).foregroundStyle(Oa.sub)
            }
            Text(
              markedChatText(
                r.s("text").isEmpty
                  ? (r["attachments"].rows ?? []).map { $0.s("originalName") }.joined(
                    separator: "\n") : r.s("text"), query: route.kind == .search ? query : "")
            ).font(.system(size: 16)).lineLimit(5)
            if !r.s("text").isEmpty {
              ForEach(r["attachments"].rows ?? [], id: \.identity) { a in
                Text(markedChatText(a.s("originalName"), query: query)).font(.system(size: 16))
                  .lineLimit(2)
              }
            }
            Text("定位消息  ›").font(.system(size: 13)).foregroundStyle(Oa.blue)
          }.foregroundStyle(Oa.text)
        }.buttonStyle(.plain)
        if route.kind == .favorites {
          Button("取消收藏") { Task { await unfavorite(r) } }.font(.system(size: 14))
        }
      }.padding(16).background(.white)
    }
    private func locate(_ mid: String) {
      if route.id == router.groupID && router.tab == 0 {
        router.groupLocation = .body([
          "messageId": mid,
          "query": route.kind == .search
            ? query.trimmingCharacters(in: .whitespacesAndNewlines) : "",
        ])
        router.path = []
        return
      }
      let argument =
        route.kind == .search
        ? JSON.body([
          "messageId": mid, "query": query.trimmingCharacters(in: .whitespacesAndNewlines),
        ]).fingerprint : mid
      if router.path.count >= 2, router.path[router.path.count - 2].kind == .chat {
        router.path.removeLast()
        router.path[router.path.count - 1].argument = argument
      } else {
        router.push(.chat, route.id, route.title.isEmpty ? "会话" : route.title, argument)
      }
    }
    private func load(more: Bool = false) async {
      if more && busy { return }
      let generation = UUID()
      loadGeneration = generation
      let filters = searchFilters
      busy = true
      defer { if loadGeneration == generation { busy = false } }
      do {
        var data: JSON
        if route.kind == .favorites {
          data = try await model.read("/social/favorites")
          rows = try data["items"].requiredRows(idKey: "messageId").filter {
            $0.s("conversationId") == route.id
          }
        } else if route.kind == .forward {
          rows = try await model.read("/social/conversations")["items"].requiredRows(
            idKey: "conversationId"
          ).filter { $0.s("kind") != "group" || $0.s("conversationId") == router.groupID }
          peers = try await model.read("/social/directory")["members"].requiredRows(
            idKey: "memberId"
          ).filter { $0.yes("active") && $0.s("memberId") != model.member?.memberId }
        } else if route.kind == .search {
          if filters.isEmpty {
            rows = []
            cursor = nil
            loaded = true
            error = ""
            return
          }
          var qs = ["q": filters.query, "kind": filters.kind]
          if let date = filters.date { qs["date"] = date }
          if more, let cursor { qs["before"] = String(cursor) }
          data = try await model.read(
            "/social/conversations/\(try safeID(route.id))/search", query: qs)
          guard !Task.isCancelled, loadGeneration == generation, filters == searchFilters else { return }
          if let date = filters.date, data.s("date") != date {
            throw ClientError.notReady("服务端暂不支持按日期查找")
          }
          let fresh = try data["items"].requiredRows(idKey: "messageId")
          rows = more ? try ParityContract.mergeMessages(rows, fresh, hidden: []) : fresh
          cursor = data["nextCursor"].int
        }
        loaded = true
        error = ""
      } catch is CancellationError {} catch {
        if loadGeneration == generation, route.kind != .search || filters == searchFilters {
          self.error = error.localizedDescription
        }
      }
    }
    private func code() async {
      do {
        let r = try await model.read(
          "/social/conversations/\(try safeID(route.id))/messages", query: ["code": query])
        guard let mid = r["items"].rows?.first?.s("messageId"), !mid.isEmpty else {
          throw ClientError.notReady("当前会话未找到此编号")
        }
        locate(mid)
      } catch { self.error = error.localizedDescription }
    }
    private func unfavorite(_ r: JSON) async {
      do {
        let body = JSON.object([
          "operation": .string("unfavorite"), "messageIds": .array([.string(r.s("messageId"))]),
        ])
        _ = try await model.read(
          "/social/conversations/\(try safeID(route.id))/message-actions", method: "POST",
          body: body.adding(["clientRequestId": .string(request.key(for: body.fingerprint))]))
        await load()
      } catch { self.error = error.localizedDescription }
    }
    private func forward() async {
      guard let target, !busy else { return }
      busy = true
      defer { busy = false }
      do {
        var cid = target.s("conversationId")
        if cid.isEmpty {
          let c = try await model.read(
            "/social/conversations", method: "POST",
            body: .body([
              "clientRequestId": UUID().uuidString, "memberId": try safeID(target.s("memberId")),
            ]))
          cid = c.s("conversationId")
        }
        let body = JSON.object([
          "operation": .string("forward"), "messageIds": route.json,
          "targetConversationId": .string(try safeID(cid)),
        ])
        _ = try await model.read(
          "/social/conversations/\(try safeID(route.id))/message-actions", method: "POST",
          body: body.adding(["clientRequestId": .string(request.key(for: body.fingerprint))]))
        router.back()
      } catch { self.error = error.localizedDescription }
    }
  }

  struct ParityGroupPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    let route: PageRoute
    @State private var data: JSON = .null
    @State private var peers: [JSON] = []
    @State private var name = ""
    @State private var announcement = ""
    @State private var editing = false
    @State private var adding = false
    @State private var selected: Set<String> = []
    @State private var error = ""
    @State private var busy = false
    @State private var confirm = false
    @State private var pending: JSON = .null
    @State private var direct = false
    @State private var request = RequestIdentity()
    private var owner: Bool { data.s("role") == "owner" }
    private var admin: Bool { ["owner", "admin"].contains(data.s("role")) }
    private var stopped: Bool { data.yes("disbanded") }
    private var fixed: Bool { data.yes("fixedAllMemberGroup") }
    private var members: [JSON] {
      (data["members"].rows ?? []).sorted { a, b in
        if a.yes("isBot") != b.yes("isBot") { return !a.yes("isBot") }
        return (Int(a.s("studentNo")) ?? Int.max) < (Int(b.s("studentNo")) ?? Int.max)
      }
    }
    private var title: String {
      route.kind == .announcement ? "群公告" : route.kind == .groupManage ? "群资料" : "聊天信息"
    }
    var body: some View {
      OaPage(
        title: title,
        actions: {
          if route.kind == .chatInfo && admin {
            Button("群资料") { router.push(.groupManage, route.id) }
          }
        }
      ) {
        ScrollView {
          VStack(spacing: 12) {
            OaError(error: error) { Task { await load() } }
            if data == .null && error.isEmpty { ProgressView("正在读取…") }
            if route.kind == .announcement {
              announcementView
            } else if route.kind == .groupManage {
              managementView
            } else {
              infoView
            }
          }.padding(.vertical, 12)
        }
      }.task { await load() }.alert("确认群操作", isPresented: $confirm) {
        Button("确认", role: .destructive) { Task { await change(pending) } }
        Button("取消", role: .cancel) {}
      } message: {
        Text(pending.s("description") + "；群与消息历史保留。")
      }
    }
    private var announcementView: some View {
      VStack(alignment: .leading, spacing: 16) {
        if editing {
          OaField(label: "群公告", text: $announcement, lines: 8)
        } else {
          Text(data.s("announcement").isEmpty ? "暂无群公告" : data.s("announcement")).font(
            .system(size: 17)
          ).frame(maxWidth: .infinity, alignment: .leading)
        }
        if admin {
          OaButton(editing ? "保存公告" : "编辑公告", solid: editing, enabled: !busy) {
            if editing {
              Task {
                await change(
                  .body([
                    "operation": "update", "name": data.s("name"), "announcement": announcement,
                  ]))
              }
            } else {
              editing = true
            }
          }
        }
      }.padding(16)
    }
    private var infoView: some View {
      VStack(spacing: 0) {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 5), spacing: 14) {
          ForEach(members, id: \.identity) { m in
            Button {
              Task { await open(m) }
            } label: {
              VStack(spacing: 6) {
                OaAvatar(name: m.s("name"), number: m.yes("isBot") ? "AI" : m.s("studentNo"))
                Text(m.s("name")).font(.system(size: 13)).lineLimit(2).foregroundStyle(Oa.text)
              }
            }.buttonStyle(.plain)
          }
        }.padding(16).background(.white)
        Text(
          direct
            ? "私聊"
            : "\(members.filter{!$0.yes("isBot")}.count) 位队友 · \(members.filter{$0.yes("isBot")}.count) 位 AI"
        ).font(.system(size: 13)).foregroundStyle(Oa.sub).padding(12).frame(maxWidth: .infinity)
          .background(.white)
        Spacer().frame(height: 10)
        OaRow(title: direct ? "私聊姓名" : "群聊名称", value: data.s("name"))
        if !direct {
          Divider()
          OaRow(title: "群公告", value: data.s("announcement").isEmpty ? "暂无" : "查看") {
            router.push(.announcement, route.id)
          }
        }
        Spacer().frame(height: 10)
        OaRow(title: "查找聊天内容") { router.push(.search, route.id, route.title, "all") }
        Divider()
        OaRow(title: "图片、视频与文件") { router.push(.search, route.id, route.title, "image") }
        Divider()
        OaRow(title: "按编号定位消息") { router.push(.code, route.id, route.title) }
        Spacer().frame(height: 10)
        OaRow(title: "我的收藏") { router.push(.favorites, route.id, route.title) }
        if route.id == router.groupID {
          Divider()
          OaRow(title: "我的群聊作业") { router.push(.homework) }
          Divider()
          OaRow(title: "请假 / 出国待办") { router.push(.leave) }
        }
      }
    }
    private var managementView: some View {
      VStack(spacing: 14) {
        OaCard(title: "群名称与公告") {
          OaField(label: "群名称", text: $name)
          OaField(label: "群公告", text: $announcement, lines: 4)
          if admin && !stopped {
            OaButton("保存群资料", solid: true, enabled: !busy && !name.isEmpty) {
              Task {
                await change(
                  .body(["operation": "update", "name": name, "announcement": announcement]))
              }
            }
          }
          Text(stopped ? "群已解散" : owner ? "你是群主" : admin ? "你是管理员" : "普通成员").font(.system(size: 14))
        }.disabled(busy || !admin || stopped)
        if admin && !stopped && !fixed { OaButton(adding ? "收起添加成员" : "添加成员") { adding.toggle() } }
        if adding {
          ForEach(
            peers.filter { p in
              p.yes("active") && !members.contains { $0.s("memberId") == p.s("memberId") }
            }, id: \.identity
          ) { p in
            Toggle(
              p.s("name"),
              isOn: Binding(
                get: { selected.contains(p.s("memberId")) },
                set: { v in
                  if v {
                    selected.insert(p.s("memberId"))
                  } else {
                    selected.remove(p.s("memberId"))
                  }
                }))
          }
          OaButton("确认添加 \(selected.count) 人", solid: true, enabled: !busy && !selected.isEmpty) {
            Task {
              await change(
                .object([
                  "operation": .string("add"),
                  "memberIds": .array(selected.sorted().map(JSON.string)),
                ]))
            }
          }
        }
        ForEach(members, id: \.identity) { m in
          OaCard(title: m.s("name")) {
            Text(
              m.yes("isBot")
                ? "AI 助手 · " + m.s("description")
                : "学号 " + m.s("studentNo") + " · "
                  + (["owner": "群主", "admin": "管理员", "member": "成员"][m.s("role")] ?? "成员")
            ).font(.system(size: 14))
            if !stopped, m.s("memberId") != model.member?.memberId, !m.yes("isBot") {
              if owner, m.s("role") != "owner" {
                Button(m.s("role") == "admin" ? "取消管理员" : "设管理员") {
                  Task {
                    await change(
                      .object([
                        "operation": .string("setAdmin"), "memberId": .string(m.s("memberId")),
                        "isAdmin": .bool(m.s("role") != "admin"),
                      ]))
                  }
                }
                Button("转让群主") {
                  ask(
                    .body([
                      "operation": "transfer", "memberId": m.s("memberId"),
                      "description": "将群主转让给" + m.s("name"),
                    ]))
                }
              }
              if !fixed, admin, m.s("role") != "owner", owner || m.s("role") != "admin" {
                Button("移出群聊", role: .destructive) {
                  ask(
                    .body([
                      "operation": "remove", "memberId": m.s("memberId"),
                      "description": "移除" + m.s("name"),
                    ]))
                }
              }
            }
          }
        }
        if !fixed && !stopped {
          OaButton(owner ? "解散群聊" : "退出群聊", ink: .red) {
            ask(
              .body([
                "operation": owner ? "disband" : "leave",
                "description": owner ? "解散本群，所有成员不能再发消息" : "退出群聊，退出后不能读取群消息",
              ]))
          }
        }
      }.padding(.horizontal, 16).disabled(busy)
    }
    private func ask(_ body: JSON) {
      pending = body
      confirm = true
    }
    private func load() async {
      do {
        if route.kind == .chatInfo {
          let chats = try await model.read("/social/conversations")["items"].requiredRows(
            idKey: "conversationId")
          if let chat = chats.first(where: { $0.s("conversationId") == route.id }),
            chat.s("kind") == "direct"
          {
            direct = true
            let peer = chat.s("peerMemberId")
            let directory = try await model.read("/social/directory")["members"].requiredRows(
              idKey: "memberId")
            let person = directory.first { $0.s("memberId") == peer }
            data = chat.adding(["members": .array(person.map { [$0] } ?? [])])
            error = ""
            return
          }
        }
        data = try await model.read("/social/groups/\(try safeID(route.id))")
        name = data.s("name")
        announcement = data.s("announcement")
        if route.kind == .groupManage {
          peers = try await model.read("/social/directory")["members"].requiredRows(
            idKey: "memberId")
        }
        error = ""
      } catch { self.error = error.localizedDescription }
    }
    private func change(_ body: JSON) async {
      guard !busy else { return }
      busy = true
      defer { busy = false }
      do {
        guard let revision = data["revision"].int else { throw ClientError.invalidResponse }
        var fields: [String: JSON] = [:]
        if case .object(let b) = body { fields = b }
        fields.removeValue(forKey: "description")
        fields["revision"] = ParityContract.integer(revision)
        let intent = JSON.object(fields)
        fields["clientRequestId"] = .string(request.key(for: intent.fingerprint))
        _ = try await model.read(
          "/social/groups/\(try safeID(route.id))", method: "PATCH", body: .object(fields))
        editing = false
        adding = false
        selected = []
        if ["leave", "disband"].contains(body.s("operation")) {
          router.path = []
          router.tab = 1
        } else {
          await load()
        }
      } catch { self.error = error.localizedDescription }
    }
    private func open(_ member: JSON) async {
      guard member.s("memberId") != model.member?.memberId, !busy else { return }
      busy = true
      defer { busy = false }
      do {
        let c = try await model.read(
          "/social/conversations", method: "POST",
          body: .body([
            "clientRequestId": UUID().uuidString, "memberId": try safeID(member.s("memberId")),
          ]))
        router.push(.chat, c.s("conversationId"), member.s("name"))
      } catch { self.error = error.localizedDescription }
    }
  }
#endif
