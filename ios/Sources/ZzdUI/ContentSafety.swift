#if os(iOS)
  import SwiftUI
  import ZzdCore
  import QuickLook

  private let reportReasons = [
    ("harassment", "骚扰或辱骂"), ("illegal", "违法或危险内容"), ("sexual", "色情低俗"), ("fraud", "诈骗或垃圾信息"),
    ("privacy", "侵犯隐私或权利"), ("other", "其他"),
  ]

  struct ContentReportSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let row: JSON
    @State private var reason = "harassment"
    @State private var detail = ""
    @State private var busy = false
    @State private var error = ""
    @State private var done = false
    @State private var requestID = UUID().uuidString
    var body: some View {
      NavigationStack {
        Form {
          Section("举报对象") {
            Text(row.s("senderName", "应用内容或安全问题"))
            Text(row.s("messageId").isEmpty ? "请说明所在页面、相关记录或时间，便于核查。" : row.s("text").isEmpty ? "媒体消息" : String(row.s("text").prefix(200))).font(
              .system(size: 14))
          }
          if done {
            Section {
              Label("举报已受理", systemImage: "checkmark.circle")
              Text("管理员将核查处理，可在“我的→内容与安全”查看进度。").font(.system(size: 14))
            }
          } else {
            Section("原因") {
              Picker("举报原因", selection: $reason) {
                ForEach(reportReasons, id: \.0) { key, label in Text(label).tag(key) }
              }
            }
            Section(row.s("messageId").isEmpty ? "问题说明" : "补充说明（可选）") {
              TextField("请描述问题，勿填写无关个人资料", text: $detail, axis: .vertical).lineLimit(3...6)
            }
            Section {
              Text("仅将举报涉及的内容及说明提交给内容管理员，不公开举报人。请勿提交虚假举报。").font(.system(size: 14))
              Button(busy ? "提交中…" : "提交举报") { Task { await submit() } }.disabled(
                busy || detail.count > 1500 || (row.s("messageId").isEmpty && detail.trimmingCharacters(in:.whitespacesAndNewlines).count < 10))
            }
          }
          if !error.isEmpty { Text(error).foregroundStyle(.red) }
        }.navigationTitle("举报消息").navigationBarTitleDisplayMode(.inline)
          .toolbar {
            ToolbarItem(placement: .cancellationAction) {
              Button(done ? "完成" : "取消") { dismiss() }.disabled(busy)
            }
          }
      }
    }
    private func submit() async {
      busy = true
      defer { busy = false }
      do {
        _ = try await model.read(
          "/social/safety/reports", method: "POST",
          body: .body([
            "clientRequestId": requestID, "messageId": row.s("messageId"), "reason": reason,
            "detail": detail,
          ]))
        done = true
        error = ""
      } catch { self.error = error.localizedDescription }
    }
  }

  struct ContentSafetyPage: View {
    @EnvironmentObject var model: AppModel
    @State private var value: JSON = .null
    @State private var error = ""
    @State private var notice = ""
    @State private var selected: JSON?
    @State private var review: JSON = .null
    @State private var note = ""
    @State private var term = ""
    @State private var busy = false
    @State private var preview: URL?
    @State private var generalReport = false
    var body: some View {
      OaPage(title: "内容与安全", actions: { EmptyView() }) {
        ScrollView {
          VStack(spacing: 16) {
            OaCard(title: "已屏蔽成员") {
              Text("屏蔽后不再显示该成员的消息、引用和附件，双方不能继续私聊。解除后恢复接收。").font(.system(size: 14)).foregroundStyle(
                Oa.sub)
              if (value["blocks"].rows ?? []).isEmpty { Text("暂无屏蔽成员").foregroundStyle(Oa.sub) }
              ForEach(value["blocks"].rows ?? [], id: \.fingerprint) { p in
                HStack {
                  Text(p.s("name"))
                  Spacer()
                  Button("解除屏蔽") {
                    Task {
                      await change(
                        "/social/safety/blocks",
                        .object(["memberId": .string(p.s("memberId")), "blocked": .bool(false)]))
                    }
                  }.disabled(busy)
                }
              }
            }
            OaCard(title: value.yes("canModerate") ? "举报处理" : "我的举报") {
              if (value["reports"].rows ?? []).isEmpty { Text("暂无举报记录").foregroundStyle(Oa.sub) }
              ForEach(value["reports"].rows ?? [], id: \.fingerprint) { r in
                VStack(alignment: .leading, spacing: 6) {
                  Text(
                    r.s("senderName") + " · "
                      + (reportReasons.first { $0.0 == r.s("reason") }?.1 ?? "其他"))
                  Text(status(r.s("status")) + " · " + displayTime(r.s("createdAt"))).font(
                    .system(size: 14)
                  ).foregroundStyle(Oa.sub)
                  if !r.s("detail").isEmpty { Text(r.s("detail")).font(.system(size: 14)) }
                  if !r.s("resolutionNote").isEmpty {
                    Text("处理说明：" + r.s("resolutionNote")).font(.system(size: 14))
                  }
                  if value.yes("canModerate") { Button("查看并处理") { Task { await inspect(r) } } }
                }
                Divider()
              }
            }
            if value.yes("canModerate") {
              OaCard(title: "文本过滤规则") {
                Text("命中规则的聊天文字会被服务器拒绝发布；照片和视频仍需根据举报人工核查。").font(.system(size: 14)).foregroundStyle(
                  Oa.sub)
                TextField("新增过滤词", text: $term).textFieldStyle(.roundedBorder)
                Button("添加规则") {
                  let next = term
                  Task {
                    await change("/social/safety/terms", .body(["term": next]))
                    term = ""
                  }
                }.disabled(busy || term.trimmingCharacters(in: .whitespaces).isEmpty)
                ForEach(value["terms"].rows ?? [], id: \.fingerprint) { r in
                  HStack {
                    Text(r.s("term"))
                    Spacer()
                    Button("移除") {
                      Task {
                        await change(
                          "/social/safety/terms",
                          .object(["term": r["term"], "remove": .bool(true)]))
                      }
                    }.disabled(busy)
                  }
                }
              }
            }
            OaCard(title: "联系支持") {
              Button("举报其他内容或安全问题") { generalReport = true }
              Link(
                "技术支持与安全反馈",
                destination: URL(string: "https://zzd.goodsilk.cn/app-info/support.html")!)
              Text("举报未及时处理或存在紧急安全问题时，可通过支持页联系运营者。").font(.system(size: 14)).foregroundStyle(Oa.sub)
            }
            if !notice.isEmpty { Text(notice).foregroundStyle(Oa.blue) }
            OaError(error: error) { Task { await load() } }
          }.padding(16)
        }
      }.task { await load() }.sheet(isPresented:$generalReport){ContentReportSheet(row:.null)}.sheet(
        isPresented: Binding(get: { selected != nil }, set: { if !$0 { selected = nil } })
      ) {
        NavigationStack {
          Form {
            Section("原消息") {
              Text(review["message"].s("senderName"))
              Text(review["message"].s("messageId").isEmpty ? "其他内容或安全反馈" : review["message"].s("text").isEmpty ? "媒体消息" : "原文：" + review["message"].s("text"))
              ForEach(review["attachments"].rows ?? [], id: \.fingerprint) { a in
                Button("查看附件：" + a.s("originalName")) { Task { await openAttachment(a) } }.disabled(
                  busy)
              }
            }
            Section("举报说明") { Text(review.s("detail")) }
            Section("处理说明") { TextField("说明核实结果", text: $note, axis: .vertical).lineLimit(3...6) }
            Section {
              Button(review["message"].s("messageId").isEmpty ? "完成处理" : "隐藏违规内容", role: .destructive) { Task { await resolve(review["message"].s("messageId").isEmpty ? "resolved" : "hidden") } }
              Button("驳回举报") { Task { await resolve("dismissed") } }
            }.disabled(busy || note.trimmingCharacters(in: .whitespaces).isEmpty || review.s("status") != "pending")
            if !error.isEmpty { Text(error).foregroundStyle(.red) }
          }.navigationTitle("处理举报").quickLookPreview($preview).toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("关闭") { selected = nil } }
          }
        }
      }
    }
    private func status(_ s: String) -> String {
      s == "pending" ? "待处理" : s == "hidden" ? "已隐藏内容" : s == "resolved" ? "已处理" : "已驳回"
    }
    private func load() async {
      do {
        value = try await model.read("/social/safety")
        error = ""
      } catch { self.error = error.localizedDescription }
    }
    private func change(_ path: String, _ data: JSON) async {
      guard !busy else { return }
      busy = true
      defer { busy = false }
      do {
        _ = try await model.read(
          path, method: "POST", body: data.adding(["clientRequestId": .string(UUID().uuidString)]))
        notice = "已保存"
        await load()
      } catch { self.error = error.localizedDescription }
    }
    private func inspect(_ r: JSON) async {
      do {
        review = try await model.read("/social/safety/reports/\(try safeID(r.s("reportId")))")
        note = ""
        selected = r
        error = ""
      } catch { self.error = error.localizedDescription }
    }
    private func openAttachment(_ a: JSON) async {
      guard let selected, let owner = model.member?.memberId else { return }
      busy = true
      defer { busy = false }
      do {
        preview = try await model.assets.download(
          asset: a,
          path:
            "/social/safety/reports/\(try safeID(selected.s("reportId")))/attachments/\(try safeID(a.s("attachmentId")))",
          owner: owner)
      } catch { self.error = error.localizedDescription }
    }
    private func resolve(_ status: String) async {
      guard let selected, !busy else { return }
      busy = true
      defer { busy = false }
      do {
        _ = try await model.read(
          "/social/safety/reports/\(try safeID(selected.s("reportId")))", method: "PATCH",
          body: .body(["clientRequestId": UUID().uuidString, "status": status, "note": note]))
        self.selected = nil
        await load()
      } catch { self.error = error.localizedDescription }
    }
  }
#endif
