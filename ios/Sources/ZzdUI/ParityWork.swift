#if os(iOS)
  import HealthKit
  import SwiftUI
  import UIKit
  import ZzdCore
  import UniformTypeIdentifiers
  import UIKit
  import PhotosUI

  let workTypeOrder = [
    "work_plan", "steps", "scripture_copy", "video_diary", "chant_audio", "written_assignment",
    "company_philosophy",
  ]
  let workTypeNames = [
    "work_plan": "工作计划", "steps": "一万步", "scripture_copy": "练字", "video_diary": "视频日记",
    "chant_audio": "诵读录音", "written_assignment": "笔头作业", "company_philosophy": "企业哲学迭代",
    "weekly_sharing": "分享会",
  ]
  func typeName(_ type: String, _ catalog: JSON = .null) -> String {
    if ["scripture_copy", "chant_audio"].contains(type), let name = workTypeNames[type] { return name }
    return catalog["types"][type].text ?? workTypeNames[type] ?? type
  }
  func workHint(_ type: String) -> String {
    switch type {
    case "work_plan": return "上传手写工作计划照片"
    case "steps": return "从相册上传当天的运动步数截图"
    case "scripture_copy": return "每天一页，纸上写日期、姓名、学号"
    case "video_diary": return "记录今天工作与生活，注明日期和时间"
    case "chant_audio": return "文件名建议：学号＋主题＋日期"
    case "written_assignment": return "周三、周六各一篇，DOC / DOCX"
    default: return "每周日迭代，学号＋内容＋日期，DOC / DOCX"
    }
  }
  struct SubmissionSeed: Identifiable {
    let id: String
    let data: JSON
  }
  private struct CheckinRecallTarget: Identifiable {
    let id: String
    let revision: String
    let label: String
  }
  struct ParityCheckinPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    @Environment(\.scenePhase) var phase
    @State private var value: JSON = .null
    @State private var homeworkUploadPhases: [String: HomeworkUploadPhase] = [:]
    @State private var error = ""
    @State private var teamList = false
    @State private var dailyDate: SubmissionSeed?
    @State private var quick: SubmissionSeed?
    @State private var recallTarget: CheckinRecallTarget?
    @State private var confirmRecall = false
    @State private var withdrawing = false
    @State private var withdrawError = ""
    @State private var loadRevision = 0
    @AppStorage("appleHealthStepOwner") private var healthOwner = ""
    @State private var healthBusy = false
    @State private var healthError = ""
    @State private var deviceSteps: (owner: String, date: String, count: Int, localOnly: Bool)?
    @State private var nextHealthSync = Date.distantPast
    @State private var appleHealth = AppleHealthSteps()
    private var items: [JSON] { value["items"].rows ?? [] }
    private func submitted(_ r: JSON) -> Bool {
      if r.s("type") == "steps", r.s("status") == "on_time" { return true }
      return r.s("status") != "missing" && !r.s("submissionId").isEmpty
    }
    private var count: Int { items.filter(submitted).count }
    private var qualified: Int { items.filter { $0["verification"].s("status") == "passed" }.count }
    private var failed: Int { items.filter { $0["verification"].s("status") == "failed" }.count }
    private var excused: Int {
      items.filter { !$0.s("homeworkLeave").isEmpty && !submitted($0) }.count
    }
    var body: some View {
      OaPage(
        title: "学习", root: true, background: Oa.cream,
        actions: {
          HStack {
            Button("历史") { router.push(.archive) }
            Button("列表") { teamList = true }
          }.font(.system(size: 16))
        }
      ) {
        ScrollView {
          VStack(spacing: 12) {
            OaCard(color: Oa.paper) {
              HStack {
                Text(DateFormat.display(value.s("date", "正在读取…"))).font(.system(size: 15))
                Spacer()
                Text(
                  value["assignmentClock"].s("zoneId", "Asia/Shanghai") == "Asia/Shanghai"
                    ? "今日22:00截止" : "当地22:00截止"
                ).font(.system(size: 13)).foregroundStyle(Oa.muted)
              }
              HStack {
                Text(value == .null || !error.isEmpty ? "已交 — / —" : "已交 \(count) / \(items.count)")
                  .font(.system(size: 28, design: .serif)).foregroundStyle(Oa.ink)
                Spacer()
                Button("请假") { router.push(.leave) }
                Button("出国") { router.push(.travel) }
              }.tint(Oa.ink)
              if value["assignmentClock"].s("zoneId", "Asia/Shanghai") != "Asia/Shanghai" {
                Text(
                  value["assignmentClock"].s("countryName") + " · "
                    + value["assignmentClock"].s("zoneName") + " · 按当地日期打卡"
                ).font(.system(size: 14)).foregroundStyle(Oa.muted)
              }
              Text(
                value == .null
                  ? "正在读取提交状态…"
                  : !error.isEmpty
                    ? "状态读取失败"
                    : "合格 \(qualified) / \(items.count) · 待更正 \(failed) 项"
                      + (excused > 0 ? " · 请假\(excused)项" : "")
              ).font(.system(size: 14)).foregroundStyle(Oa.muted)
              if !items.isEmpty {
                ProgressView(value: Double(qualified + excused), total: Double(items.count)).tint(
                  Oa.ink)
              }
              OaError(error: error) { Task { await load() } }
            }
            VStack(spacing: 0) {
              Text("今日作业").font(.system(size: 21, design: .serif)).frame(
                maxWidth: .infinity, alignment: .leading
              ).padding(.horizontal, 16).padding(.vertical, 14)
              ForEach(Array(items.enumerated()), id: \.offset) { _, r in
                Divider().padding(.horizontal, 12)
                taskRow(r)
              }
              if !model.isDemo && !router.groupID.isEmpty {
                SundayShareSection(group: router.groupID)
              }
            }.background(Oa.paper, in: RoundedRectangle(cornerRadius: 14))
          }.padding(14)
        }.background(Oa.cream).refreshable { await load() }
      }.task(id: String(describing: phase) + String(router.tab) + (dailyDate?.id ?? "")) {
        guard phase == .active, router.tab == 2, dailyDate == nil else { return }
        while !Task.isCancelled {
          await load()
          let processing = (value["items"].rows ?? []).contains { $0["verification"].s("status") == "processing" }
          do { try await Task.sleep(for: .seconds(processing ? 3 : 15)) } catch { return }
        }
      }.onChange(of: model.uploadMessages) { _, messages in
        Task {
          if messages.values.contains(where: { $0.hasPrefix("作业已归档") }) { await load() }
          else { await loadUploadPhases() }
        }
      }.task(id: "\(phase)-\(healthOwner)-\(model.member?.memberId ?? "")") {
        guard phase == .active, model.member != nil else { return }
        while !Task.isCancelled {
          if Date() >= nextHealthSync { await syncSteps(authorize: false) }
          do { try await Task.sleep(for: .seconds(15)) } catch { return }
        }
      }.alert("撤回今天的\(recallTarget?.label ?? "作业")？", isPresented: $confirmRecall, presenting: recallTarget) { target in
        Button("取消", role: .cancel) { recallTarget = nil }
        Button("确认撤回", role: .destructive) { Task { await withdraw(target) } }
      } message: { _ in
        Text("撤回后，本次提交将失效。请在截止前重新提交。")
      }.alert("撤回未完成", isPresented: Binding(get: { !withdrawError.isEmpty }, set: { if !$0 { withdrawError = "" } })) {
        Button("知道了", role: .cancel) { withdrawError = "" }
      } message: { Text(withdrawError) }
      .sheet(item: $quick, onDismiss: { Task { await load() } }) { seed in
        ParitySubmissionPage(
          route: PageRoute(.submission, seed.id, "", seed.data.fingerprint), modal: true
        ).presentationDetents([.large])
      }.sheet(item: $dailyDate, onDismiss: { Task { await load() } }) { seed in
        DailyNotePage(date: seed.id).presentationDetents([.large])
      }.sheet(isPresented: $teamList, onDismiss: { Task { await load() } }) {
        TeamCheckinList()
      }
    }
    private func taskRow(_ r: JSON) -> some View {
      let type = r.s("type")
      let saved = localDraft(type)
      let hasDraft = saved?.files.isEmpty == false && saved?.archived == false
      let uploadPhase = hasDraft ? saved.flatMap { homeworkUploadPhases[$0.id] } : nil
      let health = r["healthSteps"]
      let verification: CheckinVerification? = r["verification"] == .null ? nil : CheckinVerification(
        status: r["verification"].s("status"), reason: r["verification"].s("reason"))
      let status =
        submitted(r)
        ? (r.s("status") == "late" ? "迟交 · 乐捐保留" : hasDraft ? "已提交 · 另有草稿" : "已提交")
        : !r.s("homeworkLeave").isEmpty
          ? "已请假 · 免打卡" : uploadPhase?.label ?? (hasDraft ? "草稿·未提交" : r.s("status") == "missing" ? "待提交" : "状态待读取")
      let displayStatus = error.isEmpty ? verification?.label ?? status : uploadPhase?.label ?? "状态待确认"
      return HStack(spacing: 12) {
        Image(systemName: icon(type)).font(.system(size: 25)).frame(width: 28).foregroundStyle(
          Oa.ink)
        VStack(alignment: .leading, spacing: 5) {
          Text(type == "steps" ? "万步及锻炼" : typeName(type, router.catalog)).font(.system(size: 17))
          if type == "steps" {
            stepDetails(r)
          }
          if verification != nil || type != "steps" || (hasDraft && !submitted(r) && r.s("homeworkLeave").isEmpty) {
            Text(displayStatus).font(.system(size: 13)).foregroundStyle(
              verification?.failed == true || displayStatus == HomeworkUploadPhase.failed.label ? .red : hasDraft || r.s("status") == "late" ? Oa.amber : Oa.muted)
          }
          if type == "work_plan", submitted(r) {
            HStack(spacing: 8) {
              recallButton(r)
              if verification?.failed == true {Button("重交"){openTask(r, forceSubmit:true)}.font(.system(size:14)).frame(minHeight:44)}
            }
          }
          if type == "steps" && !healthError.isEmpty {
            Text(healthError).font(.footnote).foregroundStyle(Oa.amber)
          }
        }
        Spacer()
        if error.isEmpty, let verification, !verification.symbol.isEmpty {
          Text(verification.symbol).font(.system(size: 24, weight: .bold))
            .foregroundStyle(verification.qualified ? Color.green : verification.pending ? Color(hex: 0xB27A00) : Color.red)
            .accessibilityLabel(verification.qualified ? "核验通过" : verification.pending ? "待人工确认" : "核验未通过")
            .accessibilityIdentifier("checkin-verdict-" + type)
        }
        if type == "steps" {
          VStack(spacing: 2) {
            if HKHealthStore.isHealthDataAvailable() && !model.isDemo {
              Button(healthBusy ? "同步中" : "同步步数") {
                Task { await syncSteps(authorize: true) }
              }.disabled(healthBusy).frame(minHeight: 44)
            }
            Button("上传照片") { router.push(.stepsPhotos, value.s("date"), "", "choose") }
              .disabled(model.isDemo || withdrawing).frame(minHeight: 44)
              .accessibilityIdentifier("steps-upload-photo")
            if !submitted(r) {
              if r.s("stepsState") == "below_target", health.yes("contribution") {
                Button("查看乐捐") { router.push(.ledger) }.frame(minHeight: 44)
              }
            } else if !r.s("submissionId").isEmpty {
              HStack {
                Button("查看") { router.push(.stepsPhotos, value.s("date")) }.frame(minHeight: 44)
                recallButton(r)
              }
            }
          }.font(.system(size: 14))
        } else if type == "work_plan" {
          VStack(spacing: 6) {
            Button("日日新"){dailyDate=SubmissionSeed(id:value.s("date"),data:.null)}
              .font(.system(size:14,weight:.semibold)).frame(width:72).frame(minHeight:36).foregroundStyle(.white)
              .background(Oa.ink,in:RoundedRectangle(cornerRadius:7)).disabled(model.isDemo || withdrawing || !ParityContract.validDate(value.s("date"))).accessibilityIdentifier("dailyNoteEntry")
            Button(submitted(r) ? "查看" : "上传"){openTask(r)}
              .font(.system(size:14)).frame(width:72).frame(minHeight:36).foregroundStyle(Oa.ink)
              .background(Oa.ink.opacity(0.07),in:RoundedRectangle(cornerRadius:7)).disabled(model.isDemo || withdrawing).accessibilityIdentifier("workPlanUpload")
          }
        } else {
          HStack(spacing: 4) {
            Button(submitted(r) ? "查看" : "提交") { openTask(r) }
              .disabled(model.isDemo || withdrawing).font(.system(size: 14)).frame(width: submitted(r) ? 52 : 72, height: 44)
              .foregroundStyle(submitted(r) ? Oa.ink : .white)
              .background(submitted(r) ? Color.clear : Oa.ink, in: RoundedRectangle(cornerRadius: 7))
            recallButton(r)
            if verification?.failed == true { Button("重交") { openTask(r, forceSubmit: true) }.font(.system(size: 14)).frame(minWidth: 44, minHeight: 44) }
          }
        }
      }.padding(.horizontal, 16).padding(.vertical, 10).frame(minHeight: 70)
    }
    @ViewBuilder private func recallButton(_ row: JSON) -> some View {
      if !model.isDemo, error.isEmpty, submitted(row), row.yes("canWithdraw"),
         !row.s("withdrawRevision").isEmpty, !row.s("submissionId").isEmpty {
        let id = row.s("submissionId")
        Button(withdrawing && recallTarget?.id == id ? "撤回中…" : "撤回") {
          recallTarget = CheckinRecallTarget(id: id, revision: row.s("withdrawRevision"), label: typeName(row.s("type"), router.catalog))
          confirmRecall = true
        }.font(.system(size: 14)).frame(minWidth: 48, minHeight: 44)
          .foregroundStyle(withdrawing ? Oa.muted : Color.red).disabled(withdrawing)
      }
    }
    private func withdraw(_ target: CheckinRecallTarget) async {
      guard !withdrawing, !model.isDemo else { return }
      withdrawing = true
      loadRevision += 1
      defer { withdrawing = false; recallTarget = nil }
      do {
        let result = try await model.read("/checkins/withdraw", method: "POST", body: .body([
          "submissionId": target.id, "revision": target.revision,
        ]))
        if value.s("date") == result.s("date") {
          let retired = result["withdrawnDraftIds"].rows?.compactMap(\.text) ?? []
          if let draft = localDraft(result.s("type")), retired.contains(draft.id) {
            _ = try? model.drafts.clear(draft)
          }
          value = value.adding(["items": .array(items.map { row in
            row.s("type") == result.s("type") ? row.adding([
              "status": .string("missing"), "submissionId": .null, "submittedAt": .null, "canWithdraw": .bool(false),
            ]) : row
          })])
        }
      } catch is CancellationError {} catch {
        withdrawError = error.localizedDescription
      }
    }
    @ViewBuilder private func stepDetails(_ row: JSON) -> some View {
      let health = row["healthSteps"]
      let device = deviceSteps.flatMap { reading in
        reading.owner == model.member?.memberId && reading.date == value.s("date") ? reading : nil
      }
      let cutoffSteps = health["steps"].int
      let count = device?.count ?? cutoffSteps
      if let steps = count {
        let beforeCutoff = !value.s("serverTime").isEmpty && value.s("serverTime") < value.s("deadline")
        let shortfall = beforeCutoff && steps < AppleHealthSteps.goal
        let provider = device != nil ? "apple_health" : health.s("source")
        let source = ["apple_health": "苹果健康", "huawei_health": "华为运动健康"][provider] ?? "健康步数"
        let count = Text("\(steps.formatted()) 步").fontWeight(shortfall ? .bold : .regular)
          .foregroundStyle(shortfall ? Color.red : Oa.muted)
        Text("\(count) · \(source)").font(.system(size: 13)).foregroundStyle(Oa.muted)
        if device?.localOnly == true {
          Text("仅本机显示").font(.system(size: 13)).foregroundStyle(Oa.muted)
        }
      } else {
        Text(healthBusy ? "正在读取步数…"
          : !HKHealthStore.isHealthDataAvailable() ? "此设备暂无法读取健康步数"
          : health == .null && healthOwner != model.member?.memberId ? "授权「健康」读取步数"
          : "健康步数待读取")
          .font(.system(size: 13)).foregroundStyle(Oa.muted)
      }
      if !row.s("homeworkLeave").isEmpty {
        Text("已请假 · 免打卡").font(.system(size: 13)).foregroundStyle(Oa.muted)
      } else if row["verification"].s("status") == "passed" {
        Text("已达标 · 健康或截图达到 10,000 步").font(.system(size: 13)).foregroundStyle(.green)
      } else if row["verification"] == .null && submitted(row) {
        Text(row.s("status") == "late" ? "截图迟交" : "已打卡")
          .font(.system(size: 13)).foregroundStyle(row.s("status") == "late" ? Oa.amber : Oa.muted)
      } else if row.s("stepsState") == "review" {
        Text("截图步数待核").font(.system(size: 13)).foregroundStyle(Oa.amber)
      } else if row.s("stepsState") == "below_target" || (count ?? AppleHealthSteps.goal) < AppleHealthSteps.goal {
        Text("未达标，可上传步数截图").font(.system(size: 13)).foregroundStyle(.red)
      }
    }
    private func openTask(_ r: JSON, choosePhotos: Bool = false, forceSubmit: Bool = false) {
      if submitted(r) && !forceSubmit {
        if !r.s("submissionId").isEmpty { router.push(.assignment, r.s("submissionId")) }
      } else {
        quick = SubmissionSeed(
          id: r.s("type"), data: r.adding([
            "date": .string(value.s("date")), "_quick": .bool(true), "_choosePhotos": .bool(choosePhotos),
          ]))
      }
    }
    private func syncSteps(authorize: Bool) async {
      guard !healthBusy, !model.isDemo, HKHealthStore.isHealthDataAvailable(),
        let owner = model.member?.memberId else { return }
      healthBusy = true
      defer {
        healthBusy = false
        nextHealthSync = Date().addingTimeInterval(60)
      }
      do {
        let path = "/checkins/health-steps"
        let source = "apple_health"
        let settings: JSON
        let localOnly: Bool
        do {
          settings = try await model.read(path, query: ["source": source])
          localOnly = false
        } catch let error as APIError where error.status == 404 {
          let checkins = try await model.read("/checkins", query: ["steps": "apple_health"])
          settings = .object(["displayWindow": try AppleHealthSteps.displayWindow(checkins)])
          localOnly = true
        }
        if authorize { try await appleHealth.authorize() }
        let display = settings["displayWindow"]
        let displayedSteps = display == .null ? nil : try await appleHealth.read(display, forAssessment: false)
        try Task.checkCancellation()
        guard model.member?.memberId == owner else { return }
        deviceSteps = displayedSteps.map { (owner, display.s("date"), $0, localOnly) }
        if displayedSteps != nil { healthOwner = owner }
        var synced = false
        let linkedSource = settings.s("linkedSource")
        let windows = authorize || linkedSource.isEmpty || linkedSource == source ? settings["windows"].rows ?? [] : []
        for window in windows {
          let isDisplayWindow = window.s("date") == display.s("date")
            && window.s("throughAt") == display.s("throughAt") && window.s("throughAt") != window.s("deadline")
          let steps = isDisplayWindow ? displayedSteps : try await appleHealth.read(window)
          guard let steps else { continue }
          try Task.checkCancellation()
          guard model.member?.memberId == owner else { return }
          _ = try await model.read(path, method: "POST", body: JSON.body([
            "source": source, "date": window.s("date"), "startAt": window.s("startAt"),
            "throughAt": window.s("throughAt"),
          ]).adding(["steps": .integer(Int64(steps))]))
          synced = true
          healthOwner = owner
        }
        healthError = display != .null && displayedSteps == nil ? "请检查「健康」中的步数数据和读取权限。" : ""
        if synced { await load() }
      } catch is CancellationError {} catch { healthError = error.localizedDescription }
    }
    private func icon(_ type: String) -> String {
      switch type {
      case "work_plan": return "calendar"
      case "steps": return "heart"
      case "scripture_copy": return "pencil"
      case "video_diary": return "play.fill"
      case "chant_audio": return "phone"
      default: return "list.bullet"
      }
    }
    private func localDraft(_ type: String) -> UploadDraft? {
      guard let owner = model.member?.memberId, !value.s("date").isEmpty else { return nil }
      return try? model.drafts.loadOrCreate(owner: owner, date: value.s("date"), type: type)
    }
    private func loadUploadPhases() async {
      let owner = model.member?.memberId
      let date = value.s("date")
      let drafts = items.compactMap { localDraft($0.s("type")) }
      let phases = await model.uploads.checkinPhases(for: drafts)
      guard model.member?.memberId == owner, value.s("date") == date else { return }
      homeworkUploadPhases = phases
    }
    private func load() async {
      guard !withdrawing, dailyDate == nil else { return }
      loadRevision += 1
      let attempt = loadRevision
      do {
        let data = try await model.read("/checkins", query: ["steps": "apple_health"])
        try Task.checkCancellation()
        guard attempt == loadRevision, !withdrawing, dailyDate == nil else { return }
        _ = try data.decode(Checkins.self)
        guard ParityContract.validDate(data.s("date")),
          !(try data["items"].requiredRows(idKey: "type")).isEmpty
        else { throw ClientError.invalidResponse }
        value = data
        error = ""
        await loadUploadPhases()
      } catch is CancellationError {} catch { if attempt == loadRevision, !withdrawing { self.error = error.localizedDescription } }
    }
  }

  private struct TeamCheckinList: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var phase
    @State private var date = Date()
    @State private var report = JSON.null
    @State private var error = ""
    @State private var retry = 0
    @State private var selectedReview: TeamCheckinTarget?
    @State private var leaderboard: LeaderboardSelection?

    private var zone: TimeZone { TimeZone(identifier: "Asia/Shanghai") ?? .current }
    private var calendar: Calendar {
      var value = Calendar(identifier: .gregorian)
      value.timeZone = zone
      return value
    }
    private var day: String {
      let formatter = DateFormatter()
      formatter.calendar = calendar
      formatter.timeZone = zone
      formatter.locale = Locale(identifier: "en_US_POSIX")
      formatter.dateFormat = "yyyy-MM-dd"
      return formatter.string(from: date)
    }
    var body: some View {
      NavigationStack {
        VStack(alignment: .leading, spacing: 12) {
          ViewThatFits(in: .horizontal) {
            HStack {
              dateControls.fixedSize(horizontal: true, vertical: false)
              Spacer()
              leaderboardButton.fixedSize(horizontal: true, vertical: false)
            }
            VStack(alignment: .trailing, spacing: 4) {
              dateControls.frame(maxWidth: .infinity, alignment: .leading)
              leaderboardButton
            }
          }.font(.system(size: 14)).tint(Oa.ink)
          if model.isDemo {
            Text("登录后查看全员作业核对")
          } else if !error.isEmpty {
            OaError(error: error) { retry += 1 }
          } else if report == .null {
            ProgressView("正在读取…")
          } else {
            ScrollView { table }
          }
          Spacer(minLength: 0)
        }.padding(14).background(Oa.cream)
          .navigationTitle("作业核对").navigationBarTitleDisplayMode(.inline)
          .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("关闭") { dismiss() } } }
      }.environment(\.timeZone, zone).environment(\.calendar, calendar)
        .task(id: "\(day)-\(retry)-\(phase)-\(selectedReview?.id ?? "")") {
          guard phase == .active, selectedReview == nil, !model.isDemo else { return }
          report = .null
          while !Task.isCancelled {
            await load()
            do { try await Task.sleep(for: .seconds(5)) } catch { return }
          }
        }
        .fullScreenCover(item: $selectedReview, onDismiss: { retry += 1 }) { target in
          TeamCheckinReviewPage(target: target, queue:reviewQueue, close: { selectedReview = nil })
        }
        .fullScreenCover(item: $leaderboard) { selection in
          DailyStepsLeaderboardPage(date: selection.id)
        }
    }

    private var dateControls: some View {
      HStack {
        DatePicker("作业日期", selection: $date, in: ...Date(), displayedComponents: .date)
          .labelsHidden()
        Button("昨天") { select(daysAgo: 1) }
        Button("前天") { select(daysAgo: 2) }
      }
    }

    private var leaderboardButton: some View {
      Button("每日步数") { leaderboard = LeaderboardSelection(id: day) }
        .disabled(model.isDemo)
        .accessibilityIdentifier("team-daily-steps-leaderboard")
    }

    private var reviewQueue:[TeamCheckinTarget] {(report["rows"].rows ?? []).flatMap{row in (report["columns"].rows ?? []).compactMap{column in let type=column.s("type");return row["evidence"][type].s("submissionId").isEmpty ? nil : TeamCheckinTarget(memberID:row.s("id"),name:row.s("name"),date:day,type:type)}}}

    private func select(daysAgo: Int) {
      date = calendar.date(byAdding: .day, value: -daysAgo, to: Date()) ?? Date()
    }

    private func load() async {
      let selected = day
      guard !model.isDemo else { return }
      do {
        let fresh = try await model.read("/checkins/team", query: ["date": selected])
        try Task.checkCancellation()
        guard fresh.s("date") == day else { return }
        report = fresh
        error = ""
      } catch is CancellationError {} catch {
        if selected == day { self.error = error.localizedDescription }
      }
    }

    private var table: some View {
      let rows = report["rows"].rows ?? []
      let columns = report["columns"].rows ?? []
      let totals = report["totals"]
      return VStack(alignment: .leading, spacing: 7) {
        Text("\(rows.count) 人 · 应交 \(totals["expected"].int ?? 0) 项")
          .font(.system(size: 16, weight: .semibold))
        Text("合格 \(totals["passed"].int ?? 0) · 待核 \(totals["pending"].int ?? 0) · 不符合 \(totals["failed"].int ?? 0) · 请假 \(totals["leave"].int ?? 0)")
          .font(.system(size: 14))
        Text("✓ 合格　✕ 错误　? 待确认 · 点击符号查看原作业")
          .font(.system(size: 14)).foregroundStyle(Oa.muted)
        let reviewers = (report["reviewers"].rows ?? []).map { $0.s("name") }.joined(separator: "、")
        Text(reviewers.isEmpty ? "人工确认人员尚未设置" : "人工确认：" + reviewers).font(.system(size: 13)).foregroundStyle(Oa.ink)
        if !report.s("checkedAt").isEmpty {
          Text("截至 \(checkedTime(report.s("checkedAt")))（北京时间）").font(.system(size: 13)).foregroundStyle(Oa.muted)
        }
        if rows.isEmpty {
          Text("该日暂无应交成员").font(.system(size: 14)).padding(.vertical, 8)
        } else {
          ScrollView(.horizontal) {
            VStack(alignment: .leading, spacing: 0) {
              HStack(spacing: 0) {
                cell("姓名", width: 92, bold: true)
                ForEach(Array(columns.enumerated()), id: \.offset) { _, c in
                  cell(c.s("title"), width: 61, bold: true)
                }
              }
              ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                Divider()
                HStack(spacing: 0) {
                  cell(row.s("studentNo") + " " + row.s("name"), width: 92)
                  ForEach(Array(columns.enumerated()), id: \.offset) { _, c in
                    statusCell(row, c.s("type"))
                  }
                }
              }
            }.background(Oa.paper)
          }
        }
        let cents = report["chargeCents"].int ?? 0
        let amount = String(format: "%.2f", Double(cents) / 100)
        Text("账本已记录应乐捐 \(amount) 元" + (report.yes("assessmentPending") ? " · 最终金额待核" : ""))
          .font(.system(size: 13)).padding(.top, 5)
        Text("来源：作业归档、请假与乐捐账本").font(.system(size: 13)).foregroundStyle(Oa.muted)
      }.frame(maxWidth: .infinity, alignment: .leading)
    }

    private func checkedTime(_ value: String) -> String {
      let input = ISO8601DateFormatter()
      input.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
      guard let stamp = input.date(from: value) else { return value }
      let output = DateFormatter()
      output.timeZone = zone
      output.dateFormat = "HH:mm:ss"
      return output.string(from: stamp)
    }

    private func cell(_ label: String, width: CGFloat, color: Color = Oa.ink, bold: Bool = false, size: CGFloat = 13) -> some View {
      Text(label).font(.system(size: size, weight: bold ? .semibold : .regular))
        .foregroundStyle(color).padding(.horizontal, 5).frame(width: width, alignment: .leading)
        .frame(minHeight: 48)
    }

    @ViewBuilder private func statusCell(_ row: JSON, _ type: String) -> some View {
      let link = row["evidence"][type]
      let status = link.s("displayStatus", row["statuses"].s(type))
      let label = status == "passed" ? "✓" : status == "failed" ? "✕" : status == "leave" ? "请假" : status == "not_due" ? "—" : status == "missing" ? "未交" : "?"
      let spoken = status == "passed" ? "合格" : status == "failed" ? "错误" : label == "?" ? "待确认" : label
      let color: Color = status == "passed" ? .green : status == "failed" ? .red : label == "?" ? Color(hex: 0xB27A00) : Oa.muted
      if !link.s("submissionId").isEmpty {
        Button {
          selectedReview = TeamCheckinTarget(memberID: row.s("id"), name: row.s("name"), date: day, type: type)
        } label: {
          cell(label, width: 61, color: color, bold: true, size: label.count == 1 ? 22 : 13)
        }.buttonStyle(.plain).accessibilityLabel(row.s("name") + " " + typeName(type, .null) + " " + spoken + "，查看原作业")
      } else { cell(label, width: 61, color: color, bold: true, size: label.count == 1 ? 22 : 13).accessibilityLabel(spoken) }
    }
  }

  private struct LeaderboardSelection: Identifiable {
    let id: String
  }

  private struct DailyStepsLeaderboardPage: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let date: String
    @State private var image: UIImage?
    @State private var status = ""
    @State private var error = ""
    @State private var retry = 0

    var body: some View {
      NavigationStack {
        Group {
          if let image {
            ScrollView {
              Image(uiImage: image).resizable().scaledToFit()
                .frame(maxWidth: .infinity)
                .accessibilityLabel("\(date) 的每日步数榜")
            }
          } else if !error.isEmpty {
            OaError(error: error) { retry += 1 }
          } else if !status.isEmpty {
            VStack(alignment: .leading, spacing: 14) {
              Text(date).font(.headline)
              Text(status).foregroundStyle(Oa.muted)
              Button("刷新") { retry += 1 }
            }
          } else {
            ProgressView("正在读取…")
          }
        }
        .padding(14).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(Oa.cream)
        .navigationTitle("每日步数榜").navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("关闭") { dismiss() } } }
      }.task(id: retry) { await load() }
    }

    private func load() async {
      error = ""
      status = ""
      image = nil
      do {
        let reply = try await model.read("/checkins/team/steps-leaderboard", query: ["date": date])
        try Task.checkCancellation()
        guard reply.s("date") == date else { throw ClientError.invalidResponse }
        switch reply.s("status") {
        case "pending": status = "每日北京时间 22:00 生成"
        case "missing": status = "该日步数榜暂未生成"
        case "ready":
          guard let base64 = reply["pngBase64"].text, base64.utf8.count <= 2_796_204,
            let bytes = Data(base64Encoded: base64), let picture = UIImage(data: bytes)
          else { throw ClientError.invalidResponse }
          image = picture
        default: throw ClientError.invalidResponse
        }
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
  }

  struct ParitySubmissionPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    @Environment(\.dismiss) var dismiss
    let route: PageRoute
    var modal = false
    @State private var draft: UploadDraft?
    @State private var stage = ""
    @State private var error = ""
    @State private var backgroundActive=false
    @State private var busy = false
    @State private var photos = false
    @State private var importing = false
    @State private var camera = false
    @State private var recording = false
    @State private var clear = false
    @State private var local: LocalPreview?
    @State private var task: Task<Void, Never>?
    private var type: String { route.id }
    private var date: String { route.json.s("date", router.catalog.s("today")) }
    var body: some View {
      Group {
        if modal {
          ScrollView { content.padding(20) }.background(Oa.paper)
        } else {
          OaPage(
            title: typeName(type, router.catalog), background: Oa.cream, actions: { EmptyView() }
          ) { ScrollView { content.padding(16) } }
        }
      }.task {
        do {
          guard let owner = model.member?.memberId, ParityContract.validDate(date) else {
            throw ClientError.invalidResponse
          }
          var saved = try model.drafts.loadOrCreate(owner: owner, date: date, type: type)
          if saved.archived,let sid=saved.submissionId {do{
            let current = try await model.read("/assignments/"+safeID(sid))
            if current["verification"].s("status") == "failed" { saved=try model.drafts.clear(saved) }
          }catch let e as APIError where e.status==404{saved=try model.drafts.clear(saved)}}
          if !saved.archived, !saved.files.isEmpty, !model.isDemo {
            do {
              let stale = try await model.read("/mobile/submissions", query: ["clientSubmissionId": saved.id])
              if stale.yes("withdrawn") { saved = try model.drafts.clear(saved) }
            } catch let e as APIError where e.status == 404 { /* Unsynced local draft. */ }
          }
          draft=saved
          backgroundActive = await model.uploads.isActive(saved.id)
          if type == "steps", route.json.yes("_choosePhotos"), saved.files.isEmpty,
             !saved.archived, !backgroundActive, !Task.isCancelled {
            photos = true
          }
          while !Task.isCancelled {
            backgroundActive=await model.uploads.isActive(saved.id)
            if !backgroundActive{draft=(try? model.drafts.loadOrCreate(owner:owner,date:date,type:type)) ?? draft}
            try await Task.sleep(nanoseconds:1_000_000_000)
          }
        } catch { self.error = error.localizedDescription }
      }.sheet(isPresented: $photos) {
        NativePhotoPicker(
          limit: max(1, 20 - (draft?.files.count ?? 0)),
          filter: type == "video_diary" ? .videos : .images,
          kind: type == "video_diary" ? "视频" : "照片"
        ) { urls in
          photos = false
          prepare(urls, remove: true)
        }
      }.fileImporter(
        isPresented: $importing, allowedContentTypes: allowedTypes, allowsMultipleSelection: true
      ) { result in
        switch result {
        case .success(let urls): prepare(urls)
        case .failure(let e): error = e.localizedDescription
        }
      }.sheet(isPresented: $camera) {
        CameraCapture(video: type == "video_diary") { url in
          camera = false
          if let url { prepare([url], remove: true) }
        }
      }.sheet(item: $local) { LocalPreviewSheet(url: $0.url) }.alert("清除本地草稿？", isPresented: $clear)
      {
        Button("清除", role: .destructive) {
          if let draft {
            do { self.draft = try model.drafts.clear(draft) } catch {
              self.error = error.localizedDescription
            }
          }
        }
        Button("取消", role: .cancel) {}
      } message: {
        Text("仅清除本机这项作业的附件，不影响网站已归档资料。")
      }.onDisappear { task?.cancel() }
    }
    private var allowedTypes: [UTType] {
      switch type {
      case "chant_audio": return [.audio]
      case "written_assignment", "company_philosophy":
        return [
          UTType(filenameExtension: "doc") ?? .data, UTType(filenameExtension: "docx") ?? .data,
        ]
      default: return [.data]
      }
    }
    private var content: some View {
      VStack(alignment: .leading, spacing: 14) {
        Text(typeName(type, router.catalog)).font(.system(size: 22, weight: .semibold))
        Text((model.member?.name ?? "待确认") + " · " + date).font(.system(size: 16))
        Text(workHint(type)).font(.system(size: 14)).foregroundStyle(Oa.muted)
        if !busy {
          if ["work_plan", "scripture_copy"].contains(type) {
            OaButton("拍照", ink: Oa.ink) { camera = true }
          }
          if ["work_plan", "steps", "scripture_copy", "video_diary"].contains(type) {
            OaButton(type == "video_diary" ? "视频上传" : type == "steps" ? "上传照片" : "照片上传",
                     ink: Oa.ink, enabled: !backgroundActive) { photos = true }
          }
          if type == "video_diary" { OaButton("录像", ink: Oa.ink) { camera = true } }
          if type == "chant_audio" {
            OaButton("音频上传", ink: Oa.ink) { importing = true }
            OaButton(recording ? "收起录音" : "录音", ink: Oa.ink) { recording.toggle() }
            if recording {
              HoldToRecord {
                recording = false
                prepare([$0], remove: true)
              }
            }
          }
          if ["written_assignment", "company_philosophy"].contains(type) {
            OaButton("文档上传", ink: Oa.ink) { importing = true }
          }
        }
        if let draft, !draft.files.isEmpty {
          Text(draft.archived ? "服务器已核对归档" : "本机有\(draft.files.count)份素材，尚未确认全部提交。").font(
            .system(size: 14))
          ForEach(draft.files) { f in
            HStack {
              Button {
                do {
                  let file = try model.drafts.fileURL(f, draft: draft)
                  local = LocalPreview(url: try namedPreview(file, name: f.name))
                } catch { self.error = error.localizedDescription }
              } label: {
                VStack(alignment: .leading, spacing: 4) {
                  Text(f.name).font(.system(size: 16))
                  Text(ByteCountFormatter.string(fromByteCount: f.byteSize, countStyle: .file))
                    .font(.system(size: 13)).foregroundStyle(Oa.sub)
                }
              }.buttonStyle(.plain)
              Spacer()
              if !draft.archived {
                Button("移除") {
                  do { self.draft = try model.drafts.remove(fileID: f.id, from: draft) } catch {
                    self.error = error.localizedDescription
                  }
                }.font(.system(size: 14)).disabled(busy || backgroundActive)
              }
            }.padding(10).background(.white, in: RoundedRectangle(cornerRadius: 10))
          }
          OaError(error: error)
          if !stage.isEmpty { Text(stage).font(.system(size: 15)).foregroundStyle(Oa.ink) }
          OaButton(draft.archived ? "再次确认群同步" : "提交", solid: true, ink: Oa.ink, enabled: !busy && !backgroundActive) {
            submit()
          }
          OaButton("清除这项本地草稿", ink: Oa.ink, enabled: !busy && !backgroundActive) { clear = true }
        }
        if draft?.files.isEmpty != false {
          OaError(error: error)
          if !stage.isEmpty { Text(stage).font(.system(size: 15)).foregroundStyle(Oa.ink) }
        }
        if backgroundActive{Text("这项作业正在后台上传，进度见群聊提示。").font(.system(size:14))}
        if busy {
          ProgressView()
          Text("素材已保留在本机，服务器归档完成后才算提交。").font(.system(size: 13)).foregroundStyle(Oa.muted)
        }
        OaButton(busy ? "停止等待" : "取消", ink: Oa.ink) {
          if busy {
            task?.cancel()
            stage = "已停止等待，素材保留在本机。再次提交会先核对状态。"
          } else if modal {
            dismiss()
          } else {
            router.back()
          }
        }
      }
    }
    private func namedPreview(_ source: URL, name: String) throws -> URL {
      let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
      try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
      let dest = folder.appendingPathComponent(URL(fileURLWithPath: name).lastPathComponent)
      try FileManager.default.copyItem(at: source, to: dest)
      return dest
    }
    private func prepare(_ urls: [URL], remove: Bool = false) {
      guard !busy && !backgroundActive, let original = draft else { return }
      busy = true
      error = ""
      task = Task { @MainActor in
        var readyToSubmit = false
        defer {
          busy = false
          if remove { urls.forEach(cleanPickedFile) }
          if readyToSubmit && !Task.isCancelled { submit() }
        }
        do {
          var next = original
          for url in urls {
            try Task.checkCancellation()
            let access = url.startAccessingSecurityScopedResource()
            defer { if access { url.stopAccessingSecurityScopedResource() } }
            stage = "正在本地压缩"
            let p = try await MediaPreparation.prepare(url, homeworkType: type)
            guard
              (type == "video_diary" && p.mime.hasPrefix("video/"))
                || (type == "chant_audio" && p.mime.hasPrefix("audio/"))
                || (["work_plan", "steps", "scripture_copy"].contains(type)
                  && p.mime.hasPrefix("image/"))
                || (["written_assignment", "company_philosophy"].contains(type)
                  && ["doc", "docx"].contains(p.url.pathExtension.lowercased()))
            else {
              if p.temporary { try? FileManager.default.removeItem(at: p.url) }
              throw ClientError.notReady("请按本项要求选择素材：" + workHint(type))
            }
            defer { if p.temporary { try? FileManager.default.removeItem(at: p.url) } }
            let localStore=model.drafts,prior=next
            next = try await Task.detached(priority:.userInitiated){try localStore.add(source:p.url,name:p.name,contentType:p.mime,to:prior,homeworkPrepared:true)}.value
            draft = next
          }
          readyToSubmit = true
        } catch is CancellationError { stage = "已停止等待，素材保留在本机" } catch {
          self.error = error.localizedDescription
        }
      }
    }
    private func submit() {
      guard !busy && !backgroundActive, let original = draft else { return }
      busy = true
      error = ""
      task = Task { @MainActor in
        defer {busy=false}
        do {
          try await model.uploads.enqueue(original)
          stage="已加入后台上传，可切换页面或锁屏。进度会显示在群聊中。"
          if modal{dismiss()}
        }catch{self.error=error.localizedDescription}
      }

    }
  }

  struct OaChoice: View {
    let label: String
    @Binding var value: String
    let options: [(String, String)]
    var body: some View {
      Menu {
        ForEach(options, id: \.0) { key, title in Button(title) { value = key } }
      } label: {
        VStack(alignment: .leading, spacing: 4) {
          Text(label).font(.system(size: 13)).foregroundStyle(Oa.sub)
          HStack {
            Text(options.first { $0.0 == value }?.1 ?? "待确认").font(.system(size: 14))
            Spacer()
            Image(systemName: "chevron.down").font(.system(size: 13))
          }
        }.foregroundStyle(Oa.blue).padding(12).frame(maxWidth: .infinity, minHeight: 48).background(
          .white, in: RoundedRectangle(cornerRadius: 10)
        ).overlay(RoundedRectangle(cornerRadius: 10).stroke(Oa.blue.opacity(0.6)))
      }
    }
  }
  struct ParityArchivePage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    @State private var start = ""
    @State private var end = ""
    @State private var preset = "30"
    @State private var member = ""
    @State private var type = ""
    @State private var search = ""
    @State private var page = 1
    @State private var rows: [JSON] = []
    @State private var total: Int?
    @State private var error = ""
    @State private var busy = false
    @State private var revision = 0
    @State private var filters = false
    @State private var draftStart = ""
    @State private var draftEnd = ""
    @State private var draftMember = ""
    private let ranges = [("today", "当日"), ("yesterday", "昨日"), ("7", "近7天"), ("30", "近30天"), ("90", "近90天"), ("year", "今年"), ("all", "全部历史"), ("custom", "自定义")]
    private var filterIntent: String { [start, end, member, type, search].joined(separator: "|") }
    private var intent: String { filterIntent + "|\(page)|\(revision)" }
    private var scope: String {
      if member == model.member?.memberId { return (model.member?.name ?? "本人") + "的作业" }
      if member.isEmpty { return "全队作业" }
      return ((router.catalog["members"].rows ?? []).first { $0.s("memberId") == member }?.s("name") ?? "所选成员") + "的作业"
    }
    var body: some View {
      OaPage(title: "作业档案", actions: { OaWebsiteButton() }) {
        VStack(spacing: 0) {
          VStack(spacing: 10) {
            HStack { Text(scope).font(.system(size: 14)).foregroundStyle(Oa.sub); Spacer(); if model.isDemo { Text("示例数据").font(.system(size: 13)).foregroundStyle(Oa.sub) } }
            HStack(spacing: 10) { Image(systemName: "magnifyingglass").foregroundStyle(Oa.sub); TextField("搜索文字、文件名", text: $search).font(.system(size: 15)).textInputAutocapitalization(.never).autocorrectionDisabled().accessibilityIdentifier("archiveSearch") }.padding(12).background(.white, in: RoundedRectangle(cornerRadius: 12))
              .overlay(RoundedRectangle(cornerRadius: 12).stroke(Oa.line))
            HStack(spacing: 8) {
              Menu { ForEach(ranges, id: \.0) { p in Button(p.1) { if p.0 == "custom" { showFilters() } else { preset = p.0; applyRange() } } } } label: { filterLabel(ranges.first { $0.0 == preset }?.1 ?? "近30天") }
              Menu { Button("全部作业") { type = "" }; ForEach(workTypeOrder, id: \.self) { v in Button(typeName(v, router.catalog)) { type = v } } } label: { filterLabel(type.isEmpty ? "全部作业" : typeName(type, router.catalog)) }
              Spacer(minLength: 0)
              Button { showFilters() } label: { Label("筛选", systemImage: "line.3.horizontal.decrease") }.font(.system(size: 14)).accessibilityIdentifier("archiveFilters")
            }
            if preset == "custom" { Text(start + " — " + end).font(.system(size: 13)).foregroundStyle(Oa.sub).frame(maxWidth: .infinity, alignment: .leading) }
          }.padding(.horizontal, 16).padding(.vertical, 10)
          ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
              OaError(error: error) { revision += 1 }
              if rows.isEmpty && !busy && error.isEmpty && total != nil { OaCard(title: "暂无作业") { Text(search.isEmpty ? "可调整日期或作业类型。" : "未找到匹配的文字或文件名，试试其他关键词。").font(.system(size: 15)).foregroundStyle(Oa.sub) } }
              ForEach(Array(rows.enumerated()), id: \.element.identity) { index, a in
                if index == 0 || rows[index-1].s("assignmentDate") != a.s("assignmentDate") { Text(dateLabel(a.s("assignmentDate"))).font(.system(size: 19, weight: .semibold)).padding(.top, 8) }
                Button { router.push(.assignment, a.s("assignmentId")) } label: {
                  OaCard {
                    HStack(spacing: 12) {
                      Image(systemName: icon(a.s("assignmentType"))).font(.system(size: 26)).foregroundStyle(Oa.blue).frame(width: 30)
                      VStack(alignment: .leading, spacing: 3) {
                        Text(typeName(a.s("assignmentType"), router.catalog)).font(.system(size: 18, weight: .semibold)).foregroundStyle(Oa.text)
                        Text((member != model.member?.memberId ? a.s("name") + " · " : "") + (a.s("submittedAt").isEmpty ? "提交时间待确认" : String(displayTime(a.s("submittedAt")).suffix(8).prefix(5)))).font(.system(size: 13)).foregroundStyle(Oa.sub)
                      }; Spacer(minLength: 0)
                    }
                    Text(ArchivePresentation.preview(a)).font(.system(size: 15)).foregroundStyle(Oa.sub).lineLimit(2)
                    HStack { Text(a["attachmentCount"].int.map { "\($0)份附件" } ?? "附件待读取").foregroundStyle(Oa.sub); Spacer(); Text("查看文字 ›").foregroundStyle(Oa.blue) }.font(.system(size: 14))
                  }
                }.buttonStyle(.plain).accessibilityIdentifier("archive-record-" + a.s("assignmentId"))
              }
              if busy { ProgressView("正在读取档案…").frame(maxWidth: .infinity).padding(10) }
              if let total, !rows.isEmpty { VStack(spacing: 6) {
                if rows.count < total { Button("加载更多") { page += 1 }.disabled(busy || !error.isEmpty).frame(minHeight: 44) }
                Text("已显示 \(rows.count) / \(total) 项").font(.system(size: 13)).foregroundStyle(Oa.sub)
              }.frame(maxWidth: .infinity) }
            }.padding(.horizontal, 16).padding(.bottom, 16)
          }
        }
      }.task {
        if router.catalog == .null { do { router.catalog = try await model.read("/catalog") } catch { self.error = error.localizedDescription; return } }
        member = model.member?.memberId ?? ""; applyRange()
      }.task(id: intent) { if !start.isEmpty { await load() } }
        .onChange(of: filterIntent) { _, _ in page = 1; rows = []; total = nil }
        .onChange(of: search) { _, value in if value.count > 200 { search = String(value.prefix(200)) } }
        .fullScreenCover(isPresented: $filters) {
          ArchiveFilterSheet(start: $draftStart, end: $draftEnd, member: $draftMember,
            options: [(model.member?.memberId ?? "", "仅看本人"), ("", "全队成员")] + (router.catalog["members"].rows ?? []).filter { $0.s("memberId") != model.member?.memberId }.map { ($0.s("memberId"), $0.s("name") + " · " + $0.s("studentNo")) },
            close: { filters = false }, apply: { start = draftStart; end = draftEnd; member = draftMember; preset = "custom"; filters = false })
        }
    }
    private func filterLabel(_ title: String) -> some View { HStack(spacing: 8) { Text(title).lineLimit(1); Image(systemName: "chevron.down").font(.system(size: 11)) }.font(.system(size: 14)).padding(.horizontal, 12).frame(minHeight: 42).background(.white, in: RoundedRectangle(cornerRadius: 10)).overlay(RoundedRectangle(cornerRadius: 10).stroke(Oa.line)) }
    private func showFilters() { draftStart = start; draftEnd = end; draftMember = member; filters = true }
    private func dateLabel(_ raw: String) -> String { guard let date = DateFormat.parse(raw) else { return raw }; let f = DateFormatter(); f.locale = Locale(identifier: "zh_CN"); f.timeZone = TimeZone(secondsFromGMT: 0); f.dateFormat = "M月d日  EEEE"; return f.string(from: date) }
    private func icon(_ type: String) -> String { switch type { case "chant_audio": return "waveform"; case "video_diary": return "video"; case "scripture_copy", "steps": return "photo"; default: return "doc.text" } }
    private func applyRange() {
      let today = router.catalog.s("today"); guard ParityContract.validDate(today), preset != "custom" else { return }
      end = preset == "yesterday" ? DateFormat.shift(today, -1) : today
      switch preset { case "today", "yesterday": start = end; case "7": start = DateFormat.shift(end, -6); case "90": start = DateFormat.shift(end, -89); case "year": start = String(today.prefix(4)) + "-01-01"; case "all": start = "0001-01-01"; default: start = DateFormat.shift(end, -29) }; page = 1
    }
    private func load() async {
      let snapshot = intent; busy = true; defer { if snapshot == intent { busy = false } }
      do {
        try await Task.sleep(nanoseconds: 300_000_000)
        var query = try ParityContract.archiveQuery(start: start, end: end, member: member, type: type, page: page); query["q"] = search.trimmingCharacters(in: .whitespacesAndNewlines)
        let r = try await model.read("/assignments", query: query)
        guard !Task.isCancelled, snapshot == intent else { return }
        let fresh = try r["items"].requiredRows(idKey: "assignmentId"); let oldIDs = Set(rows.map { $0.s("assignmentId") }); rows = page == 1 ? fresh : rows + fresh.filter { !oldIDs.contains($0.s("assignmentId")) }; total = r["total"].int; error = ""
      } catch is CancellationError {} catch { if snapshot == intent { self.error = error.localizedDescription } }
    }
  }

  private struct ArchiveFilterSheet: View {
    @Binding var start: String
    @Binding var end: String
    @Binding var member: String
    let options: [(String, String)]
    let close: () -> Void
    let apply: () -> Void
    var body: some View {
      VStack(spacing: 0) {
        OaHeader(title: "筛选作业", back: close, actions: { EmptyView() })
        ScrollView { VStack(spacing: 16) {
          HStack { OaDateField(label: "开始日期", value: $start); OaDateField(label: "结束日期", value: $end) }
          OaChoice(label: "成员", value: $member, options: options)
          OaButton("应用筛选", solid: true, enabled: ParityContract.validDate(start) && ParityContract.validDate(end) && start <= end, action: apply)
        }.padding(16) }
      }.background(Oa.page).tint(Oa.blue)
    }
  }

  struct ParityAssignmentPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    let id: String
    var close: (() -> Void)? = nil
    var showOriginal = false
    var review: JSON? = nil
    var onReviewed: (() -> Void)? = nil
    var navigation:AnyView?=nil
    @State private var data: JSON = .null
    @State private var expandedText = false
    @State private var seekMillis:Int?
    @State private var currentReview = JSON.null
    @State private var healthReading = JSON.null
    @State private var source = 0
    @State private var error = ""
    @State private var revision = 0
    @State private var busy = false
    private var originals: [JSON] {
      (data["attachments"].rows ?? []).filter {
        !["extracted_text", "compressed_video"].contains($0.s("assetKind"))
      }
    }
    private var processing: [JSON] { data["processing"]["items"].rows ?? [] }
    private var selected: JSON { originals.indices.contains(source) ? originals[source] : .null }
    private var work: JSON { HomeworkDetailPresentation.processing(for:selected,originals:originals,items:processing) }
    private var evidence:JSON { ((review ?? currentReview)["sources"].rows ?? []).first{$0.s("attachmentId")==selected.s("attachmentId")} ?? .null }
    var body: some View {
      OaPage(title: "作业详情", background:Oa.cream, backAction: close, actions: { EmptyView() }) {
        ScrollView {
          VStack(alignment: .leading, spacing: 14) {
            if let navigation{navigation}
            Text(
              typeName(data.s("assignmentType"), router.catalog) + " · " + data.s("assignmentDate")
            ).font(.system(size: 23, weight: .semibold))
            Text(data.s("studentNo") + " " + data.s("name")).font(.system(size:16,weight:.medium)).foregroundStyle(Oa.ink)
            if data != .null {
              let uploaded = displayTime(data["submittedAt"].text)
              let status = data.s("timeliness") == "late" ? "迟交" : "已按时提交"
              Text(uploaded == "待确认" ? "上传时间待确认" : "\(status) · 上传时间 \(uploaded)")
                .font(.system(size: 14)).foregroundStyle(Oa.blue)
                .accessibilityIdentifier("assignmentUploadTime")
            }
            if originals.count > 1 {
              ScrollView(.horizontal) {
                HStack {
                  ForEach(originals.indices, id: \.self) { i in
                    Button("第\(i+1)份") { source = i }.padding(10).background(
                      i == source ? Oa.soft : .white, in: Capsule())
                  }
                }
              }
            }
            OaError(error: error) { revision += 1 }
            if data == .null && error.isEmpty { ProgressView() }
            if selected != .null {HomeworkOriginal(asset:selected,seekMillis:seekMillis).id(selected.s("attachmentId"))}
            if data.s("assignmentType")=="steps" {
              if data.s("memberId")==model.member?.memberId && !model.isDemo {
                Button("查看当天照片") { router.push(.stepsPhotos, data.s("assignmentDate")) }.frame(minHeight:44)
              }
              OaCard(title:"万步达标") {
                let reason=evidence.s("reason")
                let count=reason.range(of:"[0-9][0-9,]*\\s*步",options:.regularExpression).map{String(reason[$0])}
                Text(count ?? "图片步数待确认").font(.system(size:28,weight:.semibold)).foregroundStyle(Oa.ink)
                Text("达标线 10,000 步 · 图片或 Health 任一达标即成功").font(.system(size:14))
                Text(healthReading["steps"].int.map{"Health：\($0) 步"} ?? "Health：当前详情未读取该日记录").font(.system(size:14)).foregroundStyle(Oa.sub)
              }
            }
            OaCard(title:data.s("assignmentType")=="chant_audio" ? "文件名核验" : "解析文字") {
              if ["queued", "running", "retry"].contains(work.s("status")) {
                Text("作业已提交，文字识别中…").font(.system(size: 14))
              } else if ["failed", "blocked"].contains(work.s("status")) {
                Text(work.s("errorMessage","作业已提交，文字暂未识别成功。")).font(.system(size: 14))
                if data.s("memberId") == model.member?.memberId
                  || model.member?.isSuperadmin == true
                {
                  OaButton("重新识别", enabled: !busy) { Task { await retryOCR() } }
                }
              }
              if ["queued","running"].contains(work.s("editionStatus")){Text("转写已完成，正在整理文字；可先查看原始转写。").font(.system(size:14))}
              if ["failed","blocked"].contains(work.s("editionStatus")) || (work.s("editionStatus").isEmpty && data.s("assignmentType")=="video_diary" && work.s("kind")=="transcription" && work.s("status")=="done"){
                Text(work.s("editionStatus").isEmpty ? "原始转写已保留，可生成整理稿。" : "文字整理暂未完成，原始转写已保留。").font(.system(size:14))
                if data.s("memberId")==model.member?.memberId || model.member?.isSuperadmin==true{OaButton(work.s("editionStatus").isEmpty ? "整理文字" : "重新整理文字",enabled:!busy){Task{await retryOCR()}}}
              }
              if work.s("text").isEmpty {
                Text(data.s("assignmentType")=="chant_audio" ? "仅按文件名核验日期、学号，不转写录音。" : "暂无识别文字，请结合上方原作业核对。").font(.system(size:14)).foregroundStyle(Oa.sub)
              } else {
                Text(work.s("editedText").isEmpty ? work.s("text") : work.s("editedText")).font(.system(size:17)).lineSpacing(6).lineLimit(expandedText ? nil : 7).textSelection(.enabled)
                Button(expandedText ? "收起全文" : "展开全文"){expandedText.toggle()}.frame(minHeight:44)
                Button("复制识别文字") { UIPasteboard.general.string = work.s("editedText",work.s("text")) }.frame(
                  minHeight: 44)
              }
              if !work.s("editedText").isEmpty {
                Text("整理稿 · 请结合视频核对原意").font(.system(size:13)).foregroundStyle(Oa.sub)
                DisclosureGroup("查看原始转写"){Text(work.s("rawText",work.s("text"))).font(.system(size:15)).lineSpacing(6).textSelection(.enabled)}
                ForEach(Array((work["editionUncertain"].rows ?? []).enumerated()),id:\.offset){_,note in Text("待核："+(note.text ?? "")).font(.system(size:13)).foregroundStyle(Oa.sub)}
              }
              if data.s("assignmentType")=="chant_audio" {Text("文件名："+selected.s("originalName")).font(.system(size:14)).textSelection(.enabled)}
              if let segments=work["segments"].rows,!segments.isEmpty {
                DisclosureGroup("按时间核对原始转写") {ForEach(Array(segments.enumerated()),id:\.offset){_,segment in if let start=HomeworkDetailPresentation.segmentStart(segment) {Button{seekMillis=start}label:{HStack(alignment:.top){Text(String(format:"%02d:%02d",start/60000,start/1000%60)).monospacedDigit();Text(segment.s("text")).multilineTextAlignment(.leading)}}.font(.system(size:14)).frame(minHeight:44)}}}
              }
              if data.s("assignmentType") != "chant_audio"{Text("机器识别，可能有误。").font(.system(size:13)).foregroundStyle(Oa.sub)}
            }
            if evidence != .null {
              OaCard(title:"核验依据") {Text(evidence.s("reason","等待核验")).font(.system(size:15)).foregroundStyle(Oa.ink);Text("作业日期："+data.s("assignmentDate")).font(.system(size:14));if !work["fields"].s("observedDate").isEmpty{Text("读出日期："+work["fields"].s("observedDate")).font(.system(size:14))} }
            }
          }.padding(16)
        }
      }.safeAreaInset(edge: .bottom) {
        if evidence != .null {CheckinReviewPanel(source:evidence,onReviewed:{revision += 1;onReviewed?()}).id(evidence.s("attachmentId"))}
      }.onChange(of:source){_,_ in expandedText=false;seekMillis=nil}.task(id: revision) {
        while !Task.isCancelled {
          do {
            data = try await model.read("/assignments/\(try safeID(id))")
            if data.s("assignmentType")=="steps",data.s("memberId")==model.member?.memberId {
              if let checkins=try? await model.read("/checkins",query:["steps":"apple_health"]),checkins.s("date")==data.s("assignmentDate"){healthReading=(checkins["items"].rows ?? []).first{$0.s("type")=="steps"}?["healthSteps"] ?? .null}
            }
            if review == nil {let item=try? await model.read("/checkins/team/item",query:["memberId":data.s("memberId"),"date":data.s("assignmentDate"),"type":data.s("assignmentType")]);currentReview=item?.s("submissionId")==id ? item! : .null}
            error = ""
            if !processing.contains(where: {
              ["queued", "running", "retry"].contains($0.s("status")) || ["queued","running"].contains($0.s("editionStatus"))
            }) {
              return
            }
            try await Task.sleep(nanoseconds: 5_000_000_000)
          } catch is CancellationError { return } catch {
            self.error = error.localizedDescription
            return
          }
        }
      }
    }
    private func retryOCR() async {
      guard !busy else { return }
      busy = true
      defer { busy = false }
      do {
        _ = try await model.read(
          "/assignments/\(try safeID(id))/processing/retry", method: "POST",
          body: .body(["clientRequestId": UUID().uuidString]))
        revision += 1
      } catch { self.error = error.localizedDescription }
    }
  }
#endif
