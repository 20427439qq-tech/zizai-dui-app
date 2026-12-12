#if os(iOS)
  import SwiftUI
  import ZzdCore

  struct ParityActivityEditorPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    let route: PageRoute
    @State private var title = ""
    @State private var description = ""
    @State private var location = ""
    @State private var arrivalAt: Date?
    @State private var arrivalAddress = ""
    @State private var start = ""
    @State private var end = ""
    @State private var deadline = ""
    @State private var capacity = ""
    @State private var advanced = false
    @State private var chosen: JSON = .null
    @State private var generated: JSON = .null
    @State private var job = ""
    @State private var variant = 0
    @State private var busy = false
    @State private var generating = false
    @State private var error = ""
    @State private var prompt = false
    @State private var ready = false
    @State private var identity = RequestIdentity()
    @State private var generationIdentity = RequestIdentity()
    @State private var poll = 0
    private var existing: JSON { route.json }
    private var fields: JSON {
      .body([
        "title": title.trimmingCharacters(in: .whitespacesAndNewlines),
        "description": description.trimmingCharacters(in: .whitespacesAndNewlines),
        "location": location.trimmingCharacters(in: .whitespacesAndNewlines), "startDate": start,
        "endDate": end,
      ])
    }
    private var valid: Bool {
      !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && title.utf16.count <= 100
        && !location.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        && location.utf16.count <= 1000 && description.utf16.count <= 10000
        && arrivalAddress.utf16.count <= 1000
        && ParityContract.validDate(start) && ParityContract.validDate(end) && start <= end
    }
    private var shown: JSON { generated == .null ? chosen : generated }
    private var defaultArrivalTime: Date {
      let formatter = DateFormatter()
      formatter.locale = Locale(identifier: "en_US_POSIX")
      formatter.timeZone = activityTimeZone
      formatter.dateFormat = "yyyy-MM-dd HH:mm"
      return formatter.date(from: start + " 12:00") ?? Date()
    }
    var body: some View {
      OaPage(title: route.id.isEmpty ? "发布活动" : "编辑活动", actions: { EmptyView() }) {
        ScrollView {
          VStack(alignment: .leading, spacing: 14) {
            OaField(label: "活动名称", text: $title).disabled(busy)
            Text("活动日期（必填）")
            HStack {
              OaDateField(label: "起始日期", value: $start)
              OaDateField(label: "截止日期", value: $end)
            }.disabled(busy)
            OaField(label: "活动介绍", text: $description, lines: 4).disabled(busy)
            OaField(label: "活动地点（必填）", text: $location).disabled(busy)
            Text("填写城市或具体景区，封面将结合日期与当地季节生成").font(.system(size: 13)).foregroundStyle(Oa.sub)
            VStack(alignment: .leading, spacing: 8) {
              Toggle("设置报到时间（选填）", isOn: Binding(
                get: { arrivalAt != nil },
                set: { arrivalAt = $0 ? defaultArrivalTime : nil }
              ))
              if let time = arrivalAt {
                DatePicker("报到时间（北京时间）", selection: Binding(
                  get: { arrivalAt ?? time },
                  set: { arrivalAt = $0 }
                ), displayedComponents: [.date, .hourAndMinute])
                .environment(\.timeZone, activityTimeZone)
                .environment(\.locale, Locale(identifier: "zh_CN"))
              }
              OaField(label: "报到地址（选填）", text: $arrivalAddress)
            }.disabled(busy)
            Button(advanced ? "收起报名设置" : "报名设置") { advanced.toggle() }.frame(minHeight: 44)
              .disabled(busy)
            if advanced {
              OaField(label: "报名截止（选填）yyyy-MM-dd HH:mm", text: $deadline)
              Text("北京时间，留空则在活动首日零点截止").font(.system(size: 13)).foregroundStyle(Oa.sub)
              OaField(label: "队友名额上限（留空不限）", text: $capacity).keyboardType(.numberPad)
            }
            HStack {
              Text("活动封面").font(.system(size: 18, weight: .semibold))
              Spacer()
              Button("提示词") { prompt = true }.frame(minHeight: 44).disabled(
                !valid || busy || generating)
            }
            if shown != .null {
              VerifiedThumbnail(asset: shown, scope: "cover").frame(height: 210).clipShape(
                RoundedRectangle(cornerRadius: 10))
              Text(
                "方案 \((shown["variant"].int ?? 0)+1) · "
                  + (shown.s("generatedBy") == "ai" ? "AI生成 · 主题示意" : "历史图文封面")
              ).font(.system(size: 13)).foregroundStyle(Oa.sub)
            } else {
              Text("根据必填地点、起止日期及当地季节生成地标或风景。修改资料后需重新生成。").font(.system(size: 14)).foregroundStyle(
                Oa.sub)
            }
            HStack {
              OaButton(
                generating || !job.isEmpty
                  ? "正在生成" : busy ? "正在提交" : shown == .null ? "生成封面" : "重新生成",
                enabled: !busy && !generating && job.isEmpty && valid
              ) { Task { await generate() } }
              if generated != .null && generated != chosen {
                OaButton("使用封面", solid: true, enabled: !busy) { chosen = generated }
              }
            }
            if chosen != .null {
              Text(generated == .null || chosen == generated ? "已选用" : "保留原封面").font(
                .system(size: 14)
              ).foregroundStyle(Oa.blue)
            }
            if generating || !job.isEmpty {
              ProgressView()
              Text("写实封面正在生成，任务在后台继续，重新打开相同活动资料可继续查看。").font(.system(size: 14))
              HStack {
                if !generating { Button("重读生成结果") { poll += 1 } }
                Button("暂不等待") {
                  job = ""
                  error = "后台继续生成，稍后可查看结果"
                }
              }.frame(minHeight: 44)
            }
            if job.isEmpty {
              Button("查看后台生成结果") { Task { await recoverJob() } }.frame(minHeight: 44).disabled(busy)
            }
            OaError(error: error)
            OaButton(
              busy ? "正在保存" : route.id.isEmpty ? "发布活动" : "保存修改", solid: true,
              enabled: !busy && !generating && job.isEmpty && valid && chosen != .null
            ) { Task { await save() } }
          }.padding(16)
        }
      }.task { await restore() }.task(id: job + String(poll)) {
        guard !job.isEmpty else { return }
        await pollJob()
      }
      .onChange(of: fields) { _, _ in
        guard ready else { return }
        chosen = .null
        generated = .null
        job = ""
      }
      .sheet(isPresented: $prompt) { ParityPromptPage(fields: fields, coverID: shown.s("coverId")) }
    }
    private func restore() async {
      title = existing.s("title")
      description = existing.s("description")
      location = existing.s("location")
      arrivalAddress = existing.s("arrivalAddress")
      let arrivalParser = ISO8601DateFormatter()
      arrivalParser.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
      let storedArrival = existing.s("arrivalAt")
      arrivalAt = arrivalParser.date(from: storedArrival)
        ?? ISO8601DateFormatter().date(from: storedArrival)
      start = existing.s("startDate", router.catalog.s("today"))
      end = existing.s("endDate", start)
      chosen = existing["cover"]
      capacity = existing["capacity"].int.map(String.init) ?? ""
      if !existing.s("signupDeadline").isEmpty {
        let iso = ISO8601DateFormatter()
        if let d = iso.date(from: existing.s("signupDeadline")) {
          let f = DateFormatter()
          f.locale = Locale(identifier: "en_US_POSIX")
          f.timeZone = TimeZone(identifier: "Asia/Shanghai")
          f.dateFormat = "yyyy-MM-dd HH:mm"
          deadline = f.string(from: d)
        }
      }
      // Wait one actor turn so initial values do not invalidate their existing cover.
      await Task.yield()
      ready = true
    }
    private func recoverJob() async {
      do {
        let jobs = try await model.read("/activities/cover-jobs")["items"].requiredRows(
          idKey: "jobId")
        if let found = jobs.first(where: { $0["fields"] == fields && $0.s("status") != "failed" }) {
          variant = (found["variant"].int ?? 0) + 1
          if found.s("status") == "succeeded" {
            generated = found["cover"]
          } else {
            job = found.s("jobId")
          }
        } else {
          error = "暂无匹配当前活动资料的后台生成结果"
        }
      } catch { self.error = error.localizedDescription }
    }
    private func generate() async {
      guard valid, !busy, !generating, job.isEmpty, let owner = model.member?.memberId else {
        return
      }
      busy = true
      defer { busy = false }
      do {
        let local = try model.drafts.loadOrCreate(
          owner: owner, date: "prompt", type: fields.fingerprint)
        guard local.title.isEmpty else { throw ClientError.notReady("提示词尚未同步，请打开提示词完成同步后再生成") }
        let prompt = try await model.read(
          "/activities/cover-prompts/read", method: "POST", body: fields)
        let body = fields.adding([
          "prompt": prompt["prompt"], "variant": ParityContract.integer(variant % 8),
        ])
        let r = try await model.read(
          "/activities/cover-jobs", method: "POST",
          body: body.adding([
            "clientRequestId": .string(generationIdentity.key(for: body.fingerprint))
          ]))
        job = try safeID(r.s("jobId"))
        variant += 1
        error = ""
      } catch { self.error = error.localizedDescription }
    }
    private func pollJob() async {
      let id = job
      generating = true
      defer { generating = false }
      do {
        for _ in 0..<180 {
          let r = try await model.read("/activities/cover-jobs/\(try safeID(id))")
          guard !Task.isCancelled, job == id else { return }
          if r.s("status") == "succeeded" {
            generated = r["cover"]
            job = ""
            error = ""
            return
          }
          if r.s("status") == "failed" {
            job = ""
            throw ClientError.notReady(r.s("message", "封面生成失败，请重试"))
          }
          try await Task.sleep(nanoseconds: 2_000_000_000)
        }
        error = "生成仍在后台进行，可暂停等待或稍后重读结果"
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
    private func save() async {
      guard valid, !busy, chosen != .null else { return }
      busy = true
      defer { busy = false }
      do {
        var extra: [String: JSON] = [
          "coverId": .string(try safeID(chosen.s("coverId"))), "capacity": .null,
          "arrivalAt": arrivalAt.map { .string(ISO8601DateFormatter().string(from: $0)) } ?? .null,
          "arrivalAddress": .string(arrivalAddress.trimmingCharacters(in: .whitespacesAndNewlines)),
        ]
        if !capacity.isEmpty {
          guard let n = Int(capacity), (1...999999).contains(n) else {
            throw ClientError.notReady("请填写有效的队友名额上限")
          }
          extra["capacity"] = ParityContract.integer(n)
        }
        if !deadline.isEmpty {
          let f = DateFormatter()
          f.locale = Locale(identifier: "en_US_POSIX")
          f.timeZone = TimeZone(identifier: "Asia/Shanghai")
          f.dateFormat = "yyyy-MM-dd HH:mm"
          f.isLenient = false
          guard let d = f.date(from: deadline), f.string(from: d) == deadline else {
            throw ClientError.notReady("报名截止请填写 yyyy-MM-dd HH:mm")
          }
          extra["signupDeadline"] = .string(ISO8601DateFormatter().string(from: d))
        }
        if !route.id.isEmpty {
          guard let r = existing["revision"].int else { throw ClientError.invalidResponse }
          extra["revision"] = ParityContract.integer(r)
        }
        let body = fields.adding(extra)
        let path = "/activities" + (route.id.isEmpty ? "" : "/" + (try safeID(route.id)))
        _ = try await model.read(
          path, method: route.id.isEmpty ? "POST" : "PATCH",
          body: body.adding(["clientRequestId": .string(identity.key(for: path + body.fingerprint))]
          ))
        router.back()
      } catch { self.error = error.localizedDescription }
    }
  }

  struct ParityPromptPage: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) var dismiss
    let fields: JSON
    let coverID: String
    @State private var text = ""
    @State private var saved = ""
    @State private var remote = ""
    @State private var original = ""
    @State private var originalLoaded = false
    @State private var loaded = false
    @State private var revision = 0
    @State private var local: UploadDraft?
    @State private var busy = false
    @State private var conflict = false
    @State private var closing = false
    @State private var error = ""
    @State private var originalError = ""
    @State private var reload = 0
    @State private var originalReload = 0
    private var valid: Bool {
      !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && text.utf16.count <= 1000
    }
    var body: some View {
      NavigationStack {
        ScrollView {
          VStack(alignment: .leading, spacing: 14) {
            Text("生成提示词").font(.system(size: 26, weight: .semibold, design: .serif))
              .foregroundStyle(Color(hex: 0x215448))
            if !loaded { ProgressView() }
            if !coverID.isEmpty {
              if !originalLoaded {
                Text(originalError.isEmpty ? "正在读取原图提示词" : "原图提示词读取失败：" + originalError).font(
                  .system(size: 14))
                if !originalError.isEmpty { Button("重读原图提示词") { originalReload += 1 } }
              } else {
                Text("当前图片的原提示词").font(.system(size: 17, weight: .semibold))
                Text(original.isEmpty ? "这张历史图片的原提示词未留存。下方为可编辑的下次生成提示词。" : original).font(
                  .system(size: 14)
                ).textSelection(.enabled)
                Divider()
              }
            }
            OaField(label: "下次生成使用的提示词", text: $text, lines: 10).disabled(!loaded || closing)
            Text("\(text.utf16.count)/1000 · 修改自动存盘").font(.system(size: 13)).foregroundStyle(
              Oa.sub)
            Text(
              !loaded
                ? "正在读取提示词"
                : busy
                  ? "正在同步到云端"
                  : text == saved
                    ? revision == 0 ? "使用系统默认提示词" : "已存盘"
                    : !valid ? "已保留本机草稿，请填写1—1000字后同步" : "本机草稿已保留，等待同步"
            ).font(.system(size: 14)).foregroundStyle(Oa.sub)
            if loaded && (text != saved || conflict || !valid) {
              Button("恢复已存版本") {
                text = saved
                conflict = false
                error = ""
                retain(clear: true)
              }
            }
            Text("编辑只保存文字；返回活动页后，点击“重新生成”才会出图。当前图片及其原提示词保持留存。").font(.system(size: 14))
            OaError(error: error)
            if !error.isEmpty {
              if conflict {
                Button("使用云端内容") {
                  text = remote
                  saved = remote
                  conflict = false
                  error = ""
                  retain(clear: true)
                }
                Button("以本机草稿覆盖") {
                  conflict = false
                  error = ""
                  retain()
                }
              } else {
                Button("重新同步") {
                  loaded = false
                  error = ""
                  reload += 1
                }
              }
              Button("关闭，保留本机草稿") {
                retain()
                dismiss()
              }
            }
          }.padding(18)
        }.background(Color(hex: 0xFAF7F0)).navigationTitle("封面提示词").navigationBarTitleDisplayMode(
          .inline
        ).toolbar {
          Button("返回") {
            if loaded && valid && text != saved && !conflict && error.isEmpty {
              closing = true
            } else {
              dismiss()
            }
          }.disabled(busy)
        }
      }
      .interactiveDismissDisabled(text != saved || busy)
      .task(id: reload) {
        await restore()
        guard loaded else { return }
        while !Task.isCancelled {
          do { try await Task.sleep(nanoseconds: closing ? 50_000_000 : 650_000_000) } catch {
            return
          }
          if !conflict && error.isEmpty && valid && text != saved { await sync() }
          if closing && text == saved {
            dismiss()
            return
          }
        }
      }
      .task(id: originalReload) {
        guard !coverID.isEmpty else {
          originalLoaded = true
          return
        }
        do {
          let r = try await model.read("/activities/covers/\(try safeID(coverID))/prompt")
          original = r.yes("available") ? r.s("prompt") : ""
          originalLoaded = true
          originalError = ""
        } catch { originalError = error.localizedDescription }
      }
      .onChange(of: text) { _, _ in if loaded { retain(clear: text == saved) } }
    }
    private func restore() async {
      guard let owner = model.member?.memberId else { return }
      do {
        local = try model.drafts.loadOrCreate(
          owner: owner, date: "prompt", type: fields.fingerprint)
        let pending =
          (try? JSONDecoder().decode(JSON.self, from: Data((local?.title ?? "").utf8))) ?? .null
        let r = try await model.read("/activities/cover-prompts/read", method: "POST", body: fields)
        guard let rev = r["revision"].int else { throw ClientError.invalidResponse }
        revision = rev
        remote = r.s("prompt")
        saved = remote
        if pending != .null, pending.s("prompt") != remote {
          text = pending.s("prompt")
          conflict = pending["revision"].int != revision
          if conflict { error = "云端内容已有变化，请核对本机草稿。" }
        } else {
          text = remote
          retain(clear: true)
        }
        loaded = true
      } catch {
        self.error = error.localizedDescription
        if let local,
          let pending = try? JSONDecoder().decode(JSON.self, from: Data(local.title.utf8))
        {
          text = pending.s("prompt")
        }
      }
    }
    private func retain(clear: Bool = false) {
      guard var local else { return }
      local.title =
        clear
        ? ""
        : JSON.object(["prompt": .string(text), "revision": ParityContract.integer(revision)])
          .fingerprint
      do {
        try model.drafts.save(local)
        self.local = local
      } catch { self.error = error.localizedDescription }
    }
    private func sync() async {
      let sent = text
      retain()
      busy = true
      defer { busy = false }
      do {
        let r = try await model.read(
          "/activities/cover-prompts", method: "PUT",
          body: fields.adding([
            "prompt": .string(sent), "revision": ParityContract.integer(revision),
          ]))
        guard let rev = r["revision"].int else { throw ClientError.invalidResponse }
        revision = rev
        saved = sent
        retain(clear: text == sent)
      } catch let e as APIError where e.status == 409 {
        closing = false
        do {
          let r = try await model.read(
            "/activities/cover-prompts/read", method: "POST", body: fields)
          guard let rev = r["revision"].int else { throw ClientError.invalidResponse }
          revision = rev
          remote = r.s("prompt")
          saved = remote
          conflict = true
          error = "云端内容已有变化，请核对本机草稿。"
        } catch { self.error = error.localizedDescription }
      } catch {
        self.error = error.localizedDescription
        closing = false
      }
    }
  }
#endif
