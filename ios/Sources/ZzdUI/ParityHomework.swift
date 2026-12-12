#if os(iOS)
  import SwiftUI
  import ZzdCore
  import UniformTypeIdentifiers

  struct ParityHomeworkPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    let route: PageRoute
    @State private var data: JSON = .null
    @State private var type = ""
    @State private var date = ""
    @State private var error = ""
    @State private var busy = false
    @State private var revision = 0
    @State private var identity = RequestIdentity()
    private var review: Bool { route.kind == .homeworkReview }
    private var types: [String] {
      let mime = data["source"].s("mime")
      if mime.hasPrefix("image/") { return ["work_plan", "steps", "scripture_copy"] }
      if mime.hasPrefix("video/") { return ["video_diary"] }
      if mime.hasPrefix("audio/") { return ["chant_audio"] }
      return ["written_assignment", "company_philosophy"]
    }
    var body: some View {
      OaPage(title: review ? "作业确认" : "我的群聊作业", background: Oa.cream, actions: { EmptyView() }) {
        ScrollView {
          VStack(alignment: .leading, spacing: 14) {
            OaError(error: error) { revision += 1 }
            if data == .null && error.isEmpty { ProgressView() }
            if review { reviewBody } else { inbox }
          }.padding(16)
        }
      }.task(id: revision) { await load() }
    }
    private var inbox: some View {
      VStack(alignment: .leading, spacing: 12) {
        Text("仅处理本人在自在队全员群发送的作业文件。待核确认后，按群消息原始接收时间计算打卡。").font(.system(size: 14))
        if data != .null && data["items"].rows?.isEmpty == true { Text("暂无作业识别记录") }
        ForEach(data["items"].rows ?? [], id: \.identity) { r in
          Button {
            router.push(.homeworkReview, r.s("attachmentId"))
          } label: {
            OaCard(color: Oa.paper) {
              Text(status(r)).font(.system(size: 18)).foregroundStyle(Oa.ink)
              Text("接收时间 " + displayTime(r.s("receivedAt"))).font(.system(size: 13))
              Text(r.s("assignmentDate", "日期待确认")).font(.system(size: 14))
              if r.s("status") == "needs_confirmation" {
                Text(r.s("reason")).font(.system(size: 14))
              }
            }
          }.buttonStyle(.plain)
        }
      }
    }
    private func status(_ r: JSON) -> String {
      switch r.s("status") {
      case "queued", "running": return "正在识别…"
      case "needs_confirmation": return "待本人确认"
      case "archived": return "已归档 · " + typeName(r.s("assignmentType"), router.catalog)
      default: return "非作业文件"
      }
    }
    private var reviewBody: some View {
      VStack(alignment: .leading, spacing: 14) {
        Text("归属：" + (model.member?.name ?? "")).font(.system(size: 21)).foregroundStyle(Oa.ink)
        Text("归属固定为上传账号，图片中的姓名仅供核对。").font(.system(size: 14))
        if data != .null {
          Text("群消息接收：" + displayTime(data.s("receivedAt"))).font(.system(size: 14))
          Text(data.s("reason")).font(.system(size: 14))
          if data["source"] != .null {
            let source = data["source"]
            MediaAssetRow(
              asset: .object([
                "attachmentId": source["id"], "originalName": source["name"],
                "contentType": source["mime"], "byteSize": source["bytes"],
                "sha256": source["sha256"], "hasPreview": .bool(true),
              ]), scope: "chat")
          }
          if ["needs_confirmation", "non_homework"].contains(data.s("status")) {
            OaChoice(
              label: "作业类型", value: $type,
              options: [("", "请选择")] + types.map { ($0, typeName($0, router.catalog)) })
            OaDateField(label: "作业日期 · 请核对后确认", value: $date)
            Text("未完整识别日期时，暂显示接收日供你选择，不会自动计入打卡。").font(.system(size: 13))
            OaButton(
              "确认归档", solid: true, ink: Oa.ink,
              enabled: !busy && types.contains(type) && ParityContract.validDate(date)
            ) { Task { await send("confirm") } }
            OaButton("不是作业", ink: Oa.ink, enabled: !busy) { Task { await send("ignore") } }
            if let attempts = data["attempts"].int, attempts < 3 {
              Button("重新识别") { Task { await send("retry") } }.frame(minHeight: 44).disabled(busy)
            }
          } else if data.s("status") == "archived" {
            Text(
              typeName(data.s("assignmentType"), router.catalog) + " · " + data.s("assignmentDate"))
            OaButton("查看", solid: true, ink: Oa.ink) {
              router.push(.assignment, data.s("submissionId"))
            }
          } else {
            Text("文件正在识别，请稍后重新打开。").font(.system(size: 15))
            Button("刷新") { revision += 1 }.frame(minHeight: 44)
          }
          if busy { ProgressView() }
          Text("识别文字").font(.system(size: 21)).foregroundStyle(Oa.ink)
          Text(data.s("text").isEmpty ? "文字尚未提取；自动识别失败时仍可本人确认归档。" : data.s("text")).font(
            .system(size: 16)
          ).textSelection(.enabled)
        }
      }
    }
    private func load() async {
      do {
        data = try await model.read(
          review ? "/chat-homework/" + (try safeID(route.id)) : "/chat-homework")
        error = ""
        if review {
          type = data.s("assignmentType")
          date = data.s("assignmentDate")
          if !ParityContract.validDate(date) {
            let f = ISO8601DateFormatter()
            let day = f.date(from: data.s("receivedAt")) ?? Date()
            let df = DateFormat.formatter()
            df.timeZone = TimeZone(identifier: "Asia/Shanghai")
            date = df.string(from: day)
          }
        }
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
    private func send(_ action: String) async {
      guard !busy, let r = data["revision"].int else { return }
      busy = true
      defer { busy = false }
      do {
        var body = JSON.object(["action": .string(action), "revision": ParityContract.integer(r)])
        if action == "confirm" {
          body = body.adding(["type": .string(type), "date": .string(date)])
        }
        body = body.adding([
          "clientRequestId": .string(identity.key(for: route.id + body.fingerprint))
        ])
        _ = try await model.read(
          "/chat-homework/\(try safeID(route.id))", method: "POST", body: body)
        router.back()
      } catch { self.error = error.localizedDescription }
    }
  }

  struct ParityLedgerPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    @State private var books: [JSON] = []
    @State private var loaded = false
    @State private var error = ""
    @State private var revision = 0
    private func amount(_ r: JSON) -> String { ParityContract.amount(r) }
    var body: some View {
      OaPage(title: "我的乐捐", actions: { EmptyView() }) {
        ScrollView {
          VStack(alignment: .leading, spacing: 16) {
            OaButton("刷新账本") { revision += 1 }
            if !loaded && error.isEmpty { ProgressView() }
            OaError(error: error) { revision += 1 }
            if loaded && books.isEmpty { Text("当前所在群尚未启用自在账房。") }
            ForEach(books, id: \.identity) { book in ledgerBook(book) }
            OaCard(title: "已确认规则") {
              Text("每人、每个违规项目1,000元；同一天三项共3,000元。")
              Text("作业当日22:00截止，乐捐次日12:00截止；请假通过后所选日期和项目免算乐捐，待审批或驳回不免算。")
              Text("群内 @自在账房 乐捐 日期 作业名称，附付款截图后由财务核实到账并确认；不能替其他队友记账。")
              Text("初始余额0元；仅登记应收不增加余额。自动逾期以本群启用日期为起点，不追溯更早历史；补交不取消乐捐。").font(.system(size: 14))
            }
          }.padding(16)
        }
      }.task(id: revision) { await load() }
    }
    private func ledgerBook(_ book: JSON) -> some View {
      let own = book["ownCharges"].rows ?? []
      let unpaid = Dictionary(grouping: own.filter { $0.s("status")=="unpaid" }, by: { $0.s("date") })
      return OaCard(title: book.s("name")) {
        Text("余额 " + amount(book["balanceCents"])).font(.system(size: 24))
        Text("已收 " + amount(book["receivedCents"]) + " · 待乐捐 " + amount(book["outstandingCents"]))
        Text("收款二维码：待配置，请向管理员确认付款方式。").font(.system(size: 14))
        Text(
          book["automation"].yes("enabled")
            ? "自动查漏已启用：" + book["automation"].s("startDate") + "起，22:00查漏，次日12:00催缴。"
            : "自动查漏尚未在本群启用。"
        ).font(.system(size: 14))
        Text("本人记录").font(.system(size: 18))
        ForEach(book["leaveAdjustments"].rows ?? [], id: \.fingerprint) { r in
          Text(
            r.s("date") + " " + typeName(r.s("type"), router.catalog) + " · "
              + (r.s("kind") == "waived" ? "请假免算" : "请假涉及已缴款，保留流水待核")
          ).font(.system(size: 14))
        }
        if own.isEmpty { Text("本人暂无乐捐记录") }
        ForEach(own, id: \.identity) { r in
          Text(
            r.s("date") + " " + r.s("typeName") + " · " + amount(r["amountCents"]) + " · "
              + (r.yes("paid") ? "已乐捐" : r.s("status")=="pending" ? "待财务确认":"待乐捐")
          ).font(.system(size: 14))
        }
        ForEach(unpaid.keys.sorted(), id: \.self) { day in
          let charges = unpaid[day] ?? []
          let knownAmount = charges.allSatisfy { $0["amountCents"].int != nil }
          Text(day + " 乐捐截止 " + displayTime(charges.first?.s("paymentDeadline") ?? "")).font(
            .system(size: 14))
          OaButton(
            "上传付款截图 · "
              + (knownAmount
                ? amount(
                  ParityContract.integer(charges.compactMap { $0["amountCents"].int }.reduce(0, +)))
                : "待查询"),
            solid: true, enabled: knownAmount && !model.isDemo
          ) {
            router.push(.financeForm,"contribution:" + day)
          }
        }
        Text("来源：" + book.s("source") + "\n截至 " + displayTime(book.s("checkedAt"))).font(
          .system(size: 13)
        ).foregroundStyle(Oa.sub)
      }
    }
    private func load() async {
      do {
        books = try await model.read("/ledger/me")["books"].requiredRows(idKey: "conversationId")
        loaded = true
        error = ""
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
  }
#endif
