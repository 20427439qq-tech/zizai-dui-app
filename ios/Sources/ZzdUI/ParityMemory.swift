#if os(iOS)
  import SwiftUI
  import ZzdCore

  struct MemoryEdit: Identifiable {
    let id = UUID()
    let item: JSON
  }
  struct ParityMemoryPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    let route: PageRoute
    @State private var target = ""
    @State private var data: JSON = .null
    @State private var members: [JSON] = []
    @State private var managing = false
    @State private var edit: MemoryEdit?
    @State private var deleting: JSON?
    @State private var clearing = false
    @State private var error = ""
    @State private var busy = false
    @State private var revision = 0
    @State private var identity = RequestIdentity()
    private var own: Bool { target == model.member?.memberId }
    private var prefs: JSON { data["preferences"] }
    private var switches: [(String, String)] {
      own
        ? [
          ("assignmentEnabled", "作业正文参与记忆"), ("groupEnabled", "群内表达参与记忆"),
          ("privateEnabled", "与拾光私聊参与记忆"), ("groupCare", "允许群内主动关心"), ("privateCare", "允许私聊主动关心"),
        ]
        : [("stopped", "停用该成员全部AI记忆"), ("privateStopped", "停用该成员私聊记忆"), ("groupCare", "允许群内主动关心")]
    }
    var body: some View {
      OaPage(
        title: "AI记忆",
        actions: {
          if model.member?.isSuperadmin == true {
            Button("统一管理") { managing = true }.disabled(busy)
          }
        }
      ) {
        ScrollView {
          VStack(alignment: .leading, spacing: 14) {
            OaError(error: error) { revision += 1 }
            if data == .null && error.isEmpty { ProgressView("正在读取…") }
            if data != .null {
              Text(own ? "我的记忆" : data.s("name") + "的记忆").font(.system(size: 22))
              Text(own ? "你可以纠正、删除记忆。删除记忆不会删除原作业。" : "私聊正文仅本人可见；超管可停用和清除。").font(.system(size: 14))
                .foregroundStyle(Oa.sub)
              OaCard(title: "资料与关心") {
                ForEach(switches, id: \.0) { key, label in
                  Toggle(
                    label,
                    isOn: Binding(
                      get: { prefs.yes(key) },
                      set: { value in Task { await preference([key: .bool(value)]) } })
                  ).disabled(busy)
                }
                if own {
                  ForEach(data["assignmentTypes"].rows ?? [], id: \.fingerprint) { type in
                    Toggle(
                      type.s("label"),
                      isOn: Binding(
                        get: { type.yes("enabled") },
                        set: { v in
                          Task {
                            await preference([
                              "assignmentType": .string(type.s("key")), "enabled": .bool(v),
                            ])
                          }
                        })
                    ).toggleStyle(.checkboxLike).font(.system(size: 14)).disabled(busy)
                  }
                  if prefs.yes("stopped") || prefs.yes("privateStopped") {
                    Text("部分记忆已由超管停用。").font(.system(size: 14))
                  }
                }
                Text("额外关心全群每天最多2次，同一人至少间隔3天；私聊需本人开启，最多每周1次。22:30—08:00不主动打扰。").font(
                  .system(size: 14)
                ).foregroundStyle(Oa.sub)
              }
              if !own {
                OaCard(title: "私聊记忆") {
                  Text(data["privateCount"].int.map { "\($0)条 · 正文仅本人可见" } ?? "数量待确认 · 正文仅本人可见")
                  OaButton("清除私聊记忆", enabled: !busy && (data["privateCount"].int ?? 0) > 0) {
                    clearing = true
                  }
                }
              }
              HStack {
                Text(own ? "记住的内容" : "群内记忆").font(.system(size: 20))
                Spacer()
                if own { Button("添加记忆") { edit = MemoryEdit(item: .null) }.disabled(busy) }
              }
              if data["items"].rows?.isEmpty == true {
                Text("暂无记忆。AI只从本人明确表达中摘录，不推测情绪或性格。").font(.system(size: 16))
              }
              ForEach(data["items"].rows ?? [], id: \.identity) { item in
                OaCard(title: item.s("visibility") == "private" ? "仅本人可见" : "群内可用") {
                  Text(item.s("body")).font(.system(size: 17)).textSelection(.enabled)
                  Text(
                    item.s("sourceDate") + " · " + item.s("sourceLabel")
                      + (item.yes("edited") ? " · 已更正" : "")
                  ).font(.system(size: 14)).foregroundStyle(Oa.sub)
                  HStack {
                    Button("更正") { edit = MemoryEdit(item: item) }
                    Button("删除") { deleting = item }
                  }.frame(minHeight: 44).disabled(busy)
                }
              }
            }
          }.padding(16)
        }
      }
      .task { target = route.id.isEmpty ? model.member?.memberId ?? "" : route.id }
      .task(id: target + String(revision)) {
        guard !target.isEmpty else { return }
        await load()
      }
      .sheet(isPresented: $managing) {
        OaSelector(
          title: "统一管理AI记忆",
          options: members.map { ($0.s("id"), $0.s("name") + " · " + $0.s("studentNo")) }
        ) {
          target = $0
          data = .null
          error = ""
        }
      }
      .sheet(item: $edit) { e in
        MemoryEditor(item: e.item, busy: busy, error: error) { body in
          Task { await save(e.item, body) }
        }
      }
      .alert(
        clearing ? "清除私聊记忆？" : "删除这条记忆？",
        isPresented: Binding(
          get: { clearing || deleting != nil },
          set: {
            if !$0 {
              clearing = false
              deleting = nil
            }
          })
      ) {
        Button("取消", role: .cancel) {
          clearing = false
          deleting = nil
        }
        Button("清除", role: .destructive) { Task { await remove() } }
      } message: {
        Text("AI将停止使用这些记忆，原作业和聊天记录保留。")
      }
    }
    private func load() async {
      do {
        let snapshot = target
        let r = try await model.read("/ai-memory", query: ["memberId": try safeID(snapshot)])
        guard !Task.isCancelled, snapshot == target else { return }
        data = r
        error = ""
        if model.member?.isSuperadmin == true {
          members = try await model.read("/ai-memory/members")["items"].requiredRows(idKey: "id")
        }
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
    private func perform(_ path: String, _ method: String, _ body: JSON) async -> Bool {
      guard !busy else { return false }
      busy = true
      defer { busy = false }
      do {
        let intent = body.adding(["memberId": .string(target)])
        let key = identity.key(for: path + method + intent.fingerprint)
        _ = try await model.read(
          path, method: method, body: intent.adding(["clientRequestId": .string(key)]))
        error = ""
        revision += 1
        return true
      } catch {
        self.error = error.localizedDescription
        return false
      }
    }
    private func preference(_ fields: [String: JSON]) async {
      guard let revision = prefs["revision"].int else { return }
      _ = await perform(
        "/ai-memory/preferences", "PATCH",
        JSON.object(fields).adding(["revision": ParityContract.integer(revision)]))
    }
    private func save(_ old: JSON, _ input: JSON) async {
      do {
        let path =
          old == .null ? "/ai-memory/items" : "/ai-memory/items/" + (try safeID(old.s("id")))
        let body = old == .null ? input : input.adding(["revision": old["revision"]])
        if await perform(path, old == .null ? "POST" : "PATCH", body) { edit = nil }
      } catch { self.error = error.localizedDescription }
    }
    private func remove() async {
      do {
        let path =
          clearing
          ? "/ai-memory/private-clear" : "/ai-memory/items/" + (try safeID(deleting?.s("id") ?? ""))
        let body =
          clearing ? JSON.object([:]) : JSON.object(["revision": deleting?["revision"] ?? .null])
        if await perform(path, clearing ? "POST" : "DELETE", body) {
          clearing = false
          deleting = nil
        }
      } catch { self.error = error.localizedDescription }
    }
  }
  struct MemoryEditor: View {
    let item: JSON
    let busy: Bool
    let error: String
    let save: (JSON) -> Void
    @Environment(\.dismiss) var dismiss
    @State private var text = ""
    @State private var privateMemory = true
    var body: some View {
      NavigationStack {
        ScrollView {
          VStack(alignment: .leading, spacing: 16) {
            Text("只填写你愿意让AI记住的内容。更正后将使用新内容，旧来源不再自动提取。")
            OaField(label: "记忆内容", text: $text, lines: 5).disabled(busy)
            Text("\(text.utf16.count)/800").font(.system(size: 13)).foregroundStyle(Oa.sub)
            if item == .null { Toggle("仅本人可见", isOn: $privateMemory).toggleStyle(.checkboxLike) }
            OaError(error: error)
            OaButton(
              busy ? "正在保存…" : "保存", solid: true,
              enabled: !busy && !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                && text.utf16.count <= 800
            ) {
              save(
                .object([
                  "body": .string(text), "visibility": .string(privateMemory ? "private" : "group"),
                ]))
            }
          }.padding(16)
        }.navigationTitle(item == .null ? "添加记忆" : "更正记忆").navigationBarTitleDisplayMode(.inline)
          .toolbar { Button("取消") { dismiss() }.disabled(busy) }
      }.interactiveDismissDisabled(busy).task { text = item.s("body") }
    }
  }
#endif
