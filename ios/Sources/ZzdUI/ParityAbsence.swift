#if os(iOS)
  import SwiftUI
  import ZzdCore

  struct TravelLeg: Identifiable {
    let id = UUID()
    var start: String
    var end: String
    var country = ""
    var zone = ""
    var json: JSON {
      .object([
        "startsOn": .string(start), "endsOn": .string(end), "countryCode": .string(country),
        "timeZone": .string(zone),
      ])
    }
  }
  func absenceStatus(_ raw: String) -> String {
    ["pending": "待审批", "approved": "已通过", "rejected": "已驳回", "cancelled": "已取消"][raw] ?? "状态待确认"
  }
  struct OaSelector: View {
    let title: String
    let options: [(String, String)]
    var picked: (String) -> Void
    @Environment(\.dismiss) var dismiss
    @State private var query = ""
    var body: some View {
      NavigationStack {
        VStack {
          OaField(label: "搜索", text: $query).padding(.horizontal, 16)
          List {
            ForEach(
              options.filter {
                query.isEmpty || $0.0.localizedCaseInsensitiveContains(query)
                  || $0.1.localizedCaseInsensitiveContains(query)
              }, id: \.0
            ) { key, label in
              Button(label) {
                picked(key)
                dismiss()
              }.font(.system(size: 16)).frame(minHeight: 44)
            }
          }
        }.navigationTitle(title).navigationBarTitleDisplayMode(.inline)
          .toolbar { Button("取消") { dismiss() } }
      }
    }
  }
  struct AbsenceChoice: Identifiable {
    let id = UUID()
    let index: Int
    let country: Bool
  }
  struct AbsenceDecision: Identifiable {
    let id = UUID()
    let row: JSON
    let value: String
  }
  struct ParityAbsencePage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    @Environment(\.scenePhase) var phase
    let travel: Bool
    @State private var form = true
    @State private var data: JSON = .null
    @State private var policy: JSON = .null
    @State private var policyRange = ""
    @State private var countries: [JSON] = []
    @State private var start = ""
    @State private var end = ""
    @State private var reason = ""
    @State private var chosen: Set<String> = []
    @State private var legs: [TravelLeg] = []
    @State private var error = ""
    @State private var notice = ""
    @State private var busy = false
    @State private var revision = 0
    @State private var identity = RequestIdentity()
    @State private var selector: AbsenceChoice?
    @State private var decision: AbsenceDecision?
    private var path: String {
      "/social/conversations/" + router.groupID + (travel ? "/travel-requests" : "/homework-leaves")
    }
    private var minimum: String {
      travel ? data["clock"].s("minimumStartsOn") : data.s("minimumStartsOn")
    }
    // Weekly attendance uses the Sunday-share API, including reason categories
    // and consecutive-leave charges, rather than the legacy homework policy.
    private var options: [JSON] {
      (policy["options"].rows ?? []).filter { $0.s("type") != "weekly_sharing" }
    }
    private var valid: Bool {
      guard data != .null, !data["approver"].s("memberId").isEmpty, !busy else { return false }
      if travel {
        guard !legs.isEmpty, legs.count <= 20 else { return false }
        var previous = ""
        var days = 0
        for leg in legs {
          guard ParityContract.validDate(leg.start), ParityContract.validDate(leg.end),
            leg.start >= minimum, leg.end >= leg.start, leg.start > previous,
            let country = countries.first(where: { $0.s("code") == leg.country }),
            (country["timeZones"].rows ?? []).contains(where: { $0.s("id") == leg.zone }),
            let a = DateFormat.parse(leg.start), let b = DateFormat.parse(leg.end)
          else { return false }
          days += Int(b.timeIntervalSince(a) / 86400) + 1
          previous = leg.end
        }
        return days <= 366
      }
      return policyRange == start + "/" + end && start >= minimum && !chosen.isEmpty
        && !reason.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        && reason.utf16.count <= 1000
    }
    var body: some View {
      OaPage(
        title: travel ? "出国" : "请假", background: Oa.cream,
        actions: {
          Button(form ? "申请记录" : travel ? "出国申请" : "申请请假") {
            form.toggle()
            notice = ""
          }.disabled(busy)
        }
      ) {
        VStack(spacing: 0) {
          ScrollView {
            VStack(alignment: .leading, spacing: 14) {
              Text((travel ? "申请人：" : "请假人：") + (model.member?.name ?? "")).font(.system(size: 18))
              OaError(error: error) { revision += 1 }
              if !notice.isEmpty { Text(notice).foregroundStyle(Oa.ink) }
              if form { if travel { travelForm } else { leaveForm } } else { records }
            }.padding(16)
          }
          if form {
            OaButton(
              busy ? "正在提交…" : travel ? "提交出国申请" : "提交请假", solid: true, ink: Oa.ink, enabled: valid
            ) { Task { await submit() } }.padding(16)
          }
        }
      }
      .task(id: String(describing: phase) + String(revision) + String(form)) {
        guard phase == .active else { return }
        while !Task.isCancelled {
          await load()
          do { try await Task.sleep(nanoseconds: 8_000_000_000) } catch { return }
        }
      }
      .task(id: start + "/" + end) {
        guard !travel, ParityContract.validDate(start), ParityContract.validDate(end), start <= end
        else {
          policy = .null
          policyRange = ""
          return
        }
        await preview()
      }
      .onChange(of: reason) { _, s in if s.utf16.count > 1000 { reason = String(s.prefix(1000)) } }
      .sheet(item: $selector) { choice in
        OaSelector(title: choice.country ? "选择国家/地区" : "选择城市/时区", options: selectionOptions(choice))
        { select(choice, $0) }
      }
      .alert(
        decision?.value == "approved" ? "通过申请？" : "驳回申请？",
        isPresented: Binding(get: { decision != nil }, set: { if !$0 { decision = nil } })
      ) {
        Button("取消", role: .cancel) { decision = nil }
        Button("确认") { if let decision { Task { await decide(decision) } } }
      } message: {
        Text("请核对申请人、日期与项目后由指定审批人处理。")
      }
    }
    private var leaveForm: some View {
      VStack(alignment: .leading, spacing: 14) {
        if !model.isDemo && !router.groupID.isEmpty {
          SundayShareSection(group: router.groupID, leaveOnly: true)
        }
        Text("作业请假").font(.system(size: 18, weight: .semibold))
        HStack {
          OaDateField(label: "起始日期", value: $start)
          OaDateField(label: "截止日期", value: $end)
        }
        Text("作业请假须在所选首日22:00前申请。").font(.system(size: 14)).foregroundStyle(Oa.muted)
        Text("作业请假项目").font(.system(size: 18))
        if policy == .null { Text("请选择正确的日期，一次最多366天").font(.system(size: 14)) }
        ForEach(options, id: \.identity) { option in
          let type = option.s("type")
          Toggle(
            typeName(type, router.catalog),
            isOn: Binding(
              get: { chosen.contains(type) },
              set: { if $0 { chosen.insert(type) } else { chosen.remove(type) } })
          )
          .toggleStyle(.checkboxLike).disabled(!option.yes("enabled") || busy)
        }
        OaField(label: "请假原因（必填）", text: $reason, lines: 3).disabled(busy)
        Text(
          data["approver"].s("name").isEmpty
            ? "审批人不可用，请联系管理员" : "由" + data["approver"].s("name") + "审批，通过后所选日期和项目免算乐捐。"
        ).font(.system(size: 14)).foregroundStyle(Oa.muted)
      }
    }
    private var travelForm: some View {
      VStack(alignment: .leading, spacing: 14) {
        Text("按当地日期填写，每一天选择当晚所在地。行程结束后自动恢复北京时间。").font(.system(size: 14)).foregroundStyle(Oa.muted)
        ForEach(legs.indices, id: \.self) { i in
          OaCard(title: "第\(i+1)段", color: Oa.paper) {
            if legs.count > 1 { Button("移除") { legs.remove(at: i) }.disabled(busy) }
            HStack {
              OaDateField(label: "起始日期", value: $legs[i].start)
              OaDateField(label: "截止日期", value: $legs[i].end)
            }
            OaButton(
              countries.first { $0.s("code") == legs[i].country }?.s("name") ?? "选择国家/地区",
              ink: Oa.ink, enabled: !busy && !countries.isEmpty
            ) { selector = AbsenceChoice(index: i, country: true) }
            if !legs[i].country.isEmpty {
              OaButton(zoneLabel(legs[i]), ink: Oa.ink, enabled: !busy) {
                selector = AbsenceChoice(index: i, country: false)
              }
            }
          }
        }
        if legs.count < 20 {
          OaButton("＋ 添加行程", ink: Oa.ink, enabled: !busy) {
            let day = DateFormat.shift(legs.last?.end ?? minimum, 1)
            legs.append(TravelLeg(start: day, end: day))
          }
        }
        Text(
          data["approver"].s("name").isEmpty
            ? "正在读取审批人…" : "提交后在全员群@" + data["approver"].s("name") + "审批；通过后自在账房确认，并按当地22:00判断打卡。"
        ).font(.system(size: 14)).foregroundStyle(Oa.muted)
        Text("须在当前适用时区的起始日22:00前申请。已有乐捐保留，不能追溯修改。").font(.system(size: 14)).foregroundStyle(
          Oa.muted)
      }
    }
    private var records: some View {
      VStack(alignment: .leading, spacing: 14) {
        if data != .null && data["items"].rows?.isEmpty == true {
          Text(travel ? "暂无出国申请" : "暂无请假记录")
        }
        ForEach(data["items"].rows ?? [], id: \.identity) { r in
          OaCard(color: Oa.paper) {
            Text(r.s("name") + " · " + absenceStatus(r.s("status"))).font(.system(size: 17))
            if travel {
              ForEach(r["segments"].rows ?? [], id: \.fingerprint) { leg in
                Text(
                  leg.s("startsOn") + "—" + leg.s("endsOn") + "\n" + leg.s("countryName") + "·"
                    + leg.s("zoneName") + "\n" + leg.s("difference")
                ).font(.system(size: 14))
              }
            } else {
              Text(r.s("startsOn") + "—" + r.s("endsOn")).font(.system(size: 14))
              Text(
                (r["types"].rows ?? []).compactMap { $0.text }.map { typeName($0, router.catalog) }
                  .joined(separator: "、")
              ).font(.system(size: 14))
              Text(r.s("reason")).font(.system(size: 14))
            }
            if r.s("status") == "pending" {
              if r.yes("canDecide") {
                HStack {
                  Button("通过") { decision = AbsenceDecision(row: r, value: "approved") }
                  Button("驳回") { decision = AbsenceDecision(row: r, value: "rejected") }
                }.frame(minHeight: 44).disabled(busy)
              } else {
                Text("待" + r.s("approverName", data["approver"].s("name")) + "审批").font(
                  .system(size: 13)
                ).foregroundStyle(Oa.sub)
              }
            }
          }
        }
      }
    }
    private func zoneLabel(_ leg: TravelLeg) -> String {
      guard !leg.zone.isEmpty else { return "选择城市/时区（必填）" }
      let zones = countries.first { $0.s("code") == leg.country }?["timeZones"].rows ?? []
      return (zones.first { $0.s("id") == leg.zone }.map { $0.s("name") + " · " } ?? "") + leg.zone
    }
    private func selectionOptions(_ c: AbsenceChoice) -> [(String, String)] {
      guard legs.indices.contains(c.index) else { return [] }
      if c.country { return countries.map { ($0.s("code"), $0.s("name")) } }
      return (countries.first { $0.s("code") == legs[c.index].country }?["timeZones"].rows ?? [])
        .map { ($0.s("id"), $0.s("name") + " · " + $0.s("id")) }
    }
    private func select(_ c: AbsenceChoice, _ id: String) {
      guard legs.indices.contains(c.index) else { return }
      if c.country {
        legs[c.index].country = id
        let zones = countries.first { $0.s("code") == id }?["timeZones"].rows ?? []
        legs[c.index].zone = zones.count == 1 ? zones[0].s("id") : ""
      } else {
        legs[c.index].zone = id
      }
    }
    private func load() async {
      do {
        _ = try safeID(router.groupID)
        if travel && countries.isEmpty {
          countries = try await model.read("/social/travel-countries")["items"].requiredRows(
            idKey: "code")
        }
        data = try await model.read(path)
        error = ""
        let day = minimum.isEmpty ? router.catalog.s("today") : minimum
        if start.isEmpty || start < day { start = day }
        if end.isEmpty || end < start { end = start }
        if legs.isEmpty { legs = [TravelLeg(start: day, end: day)] }
        if !travel && form { await preview() }
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
    private func preview() async {
      let range = start + "/" + end
      do {
        let r = try await model.read(
          path + "/preview", method: "POST", body: .body(["startsOn": start, "endsOn": end]))
        guard !Task.isCancelled, range == start + "/" + end else { return }
        policy = r
        policyRange = range
        let enabled = Set(options.filter { $0.yes("enabled") }.map { $0.s("type") })
        chosen.formIntersection(enabled)
      } catch is CancellationError {} catch {
        if range == start + "/" + end {
          policy = .null
          policyRange = ""
          self.error = error.localizedDescription
        }
      }
    }
    private func submit() async {
      guard valid else { return }
      busy = true
      defer { busy = false }
      do {
        var body: JSON =
          travel
          ? .object(["segments": .array(legs.map(\.json))])
          : .object([
            "startsOn": .string(start), "endsOn": .string(end),
            "types": .array(chosen.sorted().map(JSON.string)), "reason": .string(reason),
          ])
        body = body.adding(["clientRequestId": .string(identity.key(for: body.fingerprint))])
        _ = try await model.read(path, method: "POST", body: body)
        notice = travel ? "待审批 · 出国申请已发送到全员群" : "待审批 · 申请已发送到全员群"
        form = false
        revision += 1
      } catch { self.error = error.localizedDescription }
    }
    private func decide(_ d: AbsenceDecision) async {
      guard !busy, d.row.yes("canDecide") else { return }
      busy = true
      defer {
        busy = false
        decision = nil
      }
      do {
        let id = try safeID(d.row.s("requestId", d.row.s("id")))
        var body = JSON.body(["decision": d.value])
        body = body.adding([
          "clientRequestId": .string(
            identity.key(for: body.adding(["id": .string(id)]).fingerprint))
        ])
        _ = try await model.read(path + "/" + id + "/decision", method: "POST", body: body)
        revision += 1
      } catch { self.error = error.localizedDescription }
    }
  }
  struct CheckboxLike: ToggleStyle {
    func makeBody(configuration: Configuration) -> some View {
      Button {
        configuration.isOn.toggle()
      } label: {
        HStack(spacing: 12) {
          Image(systemName: configuration.isOn ? "checkmark.square.fill" : "square").font(
            .system(size: 22)
          ).foregroundStyle(Oa.ink)
          configuration.label.foregroundStyle(Oa.text)
          Spacer()
        }.frame(minHeight: 44)
      }.buttonStyle(.plain)
    }
  }
  extension ToggleStyle where Self == CheckboxLike {
    static var checkboxLike: CheckboxLike { CheckboxLike() }
  }
#endif
