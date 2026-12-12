#if os(iOS)
import PhotosUI
import SwiftUI
import UIKit
import UniformTypeIdentifiers
import ZzdCore

private let sundayLeaveReasons = [
  ("other", "其他事由"),
  ("family_wedding", "直系亲属婚嫁（红事）"),
  ("family_funeral", "直系亲属丧事（白事）"),
]
private let sundayDocumentTypes = [.pdf, .plainText] + ["doc","docx","ppt","pptx","xls","xlsx","csv"]
  .compactMap { UTType(filenameExtension: $0) }

struct SundayShareSection: View {
  @EnvironmentObject private var model: AppModel
  @Environment(\.scenePhase) private var phase
  let group: String
  var leaveOnly = false
  @State private var data: JSON = .null
  @State private var busy = false
  @State private var uploadStage = ""
  @State private var error = ""
  @State private var leaveOpen = false
  @State private var remarks = ""
  @State private var reasonCategory = "other"
  @State private var leaveRequest = RequestIdentity()
  @State private var confirmingLeaveCharge = false
  @State private var attendanceOpen = false
  @State private var picker = false
  @State private var photoPicker = false
  @State private var pickedPhoto: PhotosPickerItem?
  @State private var chooseVideo = false
  @State private var pickerDate = ""
  @State private var localPreview: LocalPreview?
  @State private var localExport: LocalPreview?
  private var path: String { "/social/conversations/" + group + "/sunday-share" }
  private var date: String { data.s("date") }
  private var mode: String { data.s("mode") }
  private var leaveChargeExempt: Bool { reasonCategory != "other" }
  private var leaveChargeCents: Int { leaveChargeExempt ? 0 : data["leaveChargeCents"].int ?? 0 }
  private var leaveChargeApplies: Bool { leaveChargeCents > 0 }
  private var leaveChargeNotice: String { data.s("leaveChargeNotice") }

  var body: some View {
    // Keep a mounted container while the initial server mode is still empty,
    // so the loading task runs even before there is a visible section.
    VStack(spacing: 0) {
      if mode == "leave" || mode == "sharing" || (mode.isEmpty && !error.isEmpty) {
        Divider().padding(.horizontal, 12)
        VStack(alignment: .leading, spacing: 10) {
          Text("周日分享").font(.system(size: 19, weight: .semibold)).foregroundStyle(Oa.ink)
          if mode == "leave" {
            HStack {
              Text("明日线上分享").foregroundStyle(Oa.muted)
              Spacer()
              OaButton(data.yes("hasLeave") ? "已请假" : "周日分享请假",
                       enabled: !data.yes("hasLeave")) {
                resetLeaveConfirmation()
                leaveOpen = true
              }
            }
            if !leaveChargeNotice.isEmpty {
              Text(leaveChargeNotice).font(.system(size: 14)).foregroundStyle(.red)
            }
            if data.yes("leaveChargeExempt") {
              Text("本次免乐捐").font(.system(size: 14)).foregroundStyle(Oa.ink)
            }
          }
          if mode == "sharing" && leaveOnly {
            Text("本周分享请假已截止，请在北京时间周六办理。")
              .font(.system(size: 14)).foregroundStyle(Oa.muted)
          }
          if mode == "sharing" && !leaveOnly {
            Text("线上分享资料").foregroundStyle(Oa.muted)
            fileRow("video", title: "分享视频", label: "视频")
            Divider()
            fileRow("document", title: "分享文档", label: "文档")
            Divider()
            fileRow("photo", title: "合照", label: "合照")
            if data.yes("canManage") {
              Divider()
              OaButton(data["attendance"] == .null ? "登记出勤" : "查看出勤及推送", ink: Oa.ink, enabled: !busy) {
                attendanceOpen = true
              }
            }
          }
          if busy && !leaveOpen { ProgressView(uploadStage.isEmpty ? "正在处理…" : ("正在" + uploadStage + "…")) }
          if !leaveOpen { OaError(error: error) { Task { await load() } } }
        }.padding(16)
      }
    }
    .task(id: group + String(describing: phase)) {
      guard phase == .active else { return }
      while !Task.isCancelled {
        if !busy && !leaveOpen && !attendanceOpen { await load() }
        do { try await Task.sleep(for: .seconds(30)) } catch { return }
      }
    }
    .sheet(isPresented: $leaveOpen) { leaveSheet }
    .fullScreenCover(isPresented: $attendanceOpen) {
      SundayAttendancePage(path: path, data: data) { attendance in
        data = data.adding(["attendance": attendance])
      }
    }
    .sheet(item: $localPreview) { LocalPreviewSheet(url: $0.url) }
    .sheet(item: $localExport) { file in
      SundayFileExporter(url: file.url)
        .onDisappear { try? FileManager.default.removeItem(at: file.url.deletingLastPathComponent()) }
    }
    .photosPicker(isPresented: $photoPicker, selection: $pickedPhoto, matching: .images,
                  preferredItemEncoding: .current)
    .onChange(of: pickedPhoto) { _, selection in
      guard let selection else { return }
      pickedPhoto = nil
      let selectedDate = pickerDate
      Task {
        await upload(kind: "photo", selectedDate: selectedDate, cleanSource: cleanPickedFile) {
          guard let media = try await selection.loadTransferable(type: PickedMedia.self) else {
            throw ClientError.notReady("无法读取所选合照，请重新选择")
          }
          return media.url
        }
      }
    }
    .fileImporter(isPresented: $picker, allowedContentTypes: chooseVideo ? [.movie] : sundayDocumentTypes) { result in
      let kind = chooseVideo ? "video" : "document"
      let selectedDate = pickerDate
      switch result {
      case .success(let url):
        Task { await upload(kind: kind, selectedDate: selectedDate) { url } }
      case .failure(let failure): error = failure.localizedDescription
      }
    }
  }

  private func fileRow(_ kind: String, title: String, label: String) -> some View {
    let file = data["files"][kind]
    return VStack(spacing: 0) {
      HStack(spacing: 8) {
        VStack(alignment: .leading, spacing: 3) {
          Text(title).foregroundStyle(Oa.ink)
          Text(file.s("originalName", "待上传"))
            .font(.system(size: 13)).foregroundStyle(Oa.muted).lineLimit(1).truncationMode(.middle)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        if data.yes("canManage") {
          OaButton(file == .null ? "上传" + label : "更换", ink: Oa.ink, enabled: !busy) {
            pickerDate = date
            if kind == "photo" {
              photoPicker = true
            } else {
              chooseVideo = kind == "video"
              picker = true
            }
          }
          .frame(width: 92).accessibilityLabel((file == .null ? "上传" : "更换") + label)
        }
      }
      .frame(minHeight: 56)
      if file != .null {
        HStack(spacing: 16) {
          let viewLabel = kind == "video" ? "看回放" : "查看"
          Button { Task { await readFile(file, forExport: false) } } label: {
            Text(viewLabel).frame(minWidth: 44, minHeight: 44)
          }
          .accessibilityLabel(kind == "video" ? viewLabel : "查看" + title)
          .accessibilityIdentifier("sunday-open-" + kind)
          Button { Task { await readFile(file, forExport: true) } } label: {
            Text("下载").frame(minWidth: 44, minHeight: 44)
          }
          .accessibilityLabel("下载" + title)
          .accessibilityIdentifier("sunday-download-" + kind)
        }
        .tint(Oa.ink).disabled(busy).frame(maxWidth: .infinity, alignment: .trailing)
      }
    }
  }

  private var leaveSheet: some View {
    NavigationStack {
      ScrollView { VStack(alignment: .leading, spacing: 14) {
        Text("请假日期  " + date + "（周日）")
        Text("请在北京时间周六提交次日分享请假。")
          .font(.system(size: 14)).foregroundStyle(Oa.muted)
        if !confirmingLeaveCharge {
          HStack {
            Text("请假原因类别").fontWeight(.semibold)
            Spacer()
            Picker("请假原因类别", selection: $reasonCategory) {
              ForEach(sundayLeaveReasons, id: \.0) { choice in Text(choice.1).tag(choice.0) }
            }.labelsHidden().pickerStyle(.menu).disabled(busy)
          }
        }
        if leaveChargeExempt {
          Label("本次免乐捐", systemImage: "checkmark.circle").fontWeight(.semibold).foregroundStyle(Oa.ink)
        }
        if leaveChargeApplies {
          Label(leaveChargeNotice, systemImage: "exclamationmark.triangle.fill")
            .font(.system(size: 16, weight: .semibold)).foregroundStyle(.red)
            .padding(12).frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.red.opacity(0.08), in: RoundedRectangle(cornerRadius: 8))
        }
        if !confirmingLeaveCharge {
          Text("备注（必填）").fontWeight(.semibold)
          TextField("请补充请假说明", text: $remarks, axis: .vertical)
            .textFieldStyle(.roundedBorder).lineLimit(3...6)
            .onChange(of: remarks) { _, value in
              if value.count > 500 { remarks = String(value.prefix(500)) }
            }.disabled(busy)
        }
        OaError(error: error)
        if busy { ProgressView() }
        HStack {
          OaButton("取消", enabled: !busy) { leaveOpen = false }
          OaButton(leaveSubmitLabel, solid: true, ink: Oa.ink,
                   enabled: !busy && !remarks.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty) {
            if leaveChargeApplies && !confirmingLeaveCharge { confirmingLeaveCharge = true }
            else { Task { await submitLeave() } }
          }
        }
      }.padding(20) }.scrollDismissesKeyboard(.interactively)
        .navigationTitle(confirmingLeaveCharge ? "确认请假及乐捐" : "周日分享请假")
        .navigationBarTitleDisplayMode(.inline)
    }.presentationDetents([.medium, .large]).interactiveDismissDisabled(busy)
  }

  private func load() async {
    do {
      let fresh = try await model.read(path)
      if !Task.isCancelled && !busy { data = fresh; error = "" }
    } catch is CancellationError {} catch {
      let day = Calendar(identifier: .gregorian).dateComponents(in: TimeZone(identifier: "Asia/Shanghai")!, from: Date()).weekday
      if leaveOnly || day == 1 || day == 7 { self.error = error.localizedDescription }
    }
  }

  private var leaveSubmitLabel: String {
    if confirmingLeaveCharge { return "确认请假并记乐捐" }
    return leaveChargeApplies ? "继续" : "提交"
  }

  private func resetLeaveConfirmation() {
    confirmingLeaveCharge = false
    leaveRequest = RequestIdentity()
  }

  private func submitLeave() async {
    guard !busy else { return }
    busy = true; error = ""
    defer { busy = false }
    do {
      var body = JSON.body(["date": date, "remarks": remarks.trimmingCharacters(in: .whitespacesAndNewlines),
        "reasonCategory": reasonCategory])
      if confirmingLeaveCharge { body = body.adding(["confirmedChargeCents": .integer(Int64(leaveChargeCents))]) }
      let reply = try await model.read(path + "/leave", method: "POST",
        body: body.adding(["clientRequestId": .string(leaveRequest.key(for: body.fingerprint))]))
      data = reply.adding(["mode": .string("leave")])
      leaveOpen = false
      remarks = ""
    } catch {
      if let failure = error as? APIError, ["LEAVE_CHARGE_ACK_REQUIRED", "LEAVE_CHARGE_CHANGED"].contains(failure.code) {
        if let fresh = try? await model.read(path) { data = fresh }
        resetLeaveConfirmation()
      }
      self.error = error.localizedDescription
    }
  }

  private func upload(
    kind: String, selectedDate: String, cleanSource: (URL) -> Void = { _ in },
    source: () async throws -> URL
  ) async {
    guard !busy, let owner = model.member?.memberId else { return }
    guard !selectedDate.isEmpty, selectedDate == date else {
      error = "周日分享日期已变化，请重新选择文件"
      return
    }
    busy = true; error = ""
    uploadStage = "读取文件"
    defer {
      busy = false
      uploadStage = ""
    }
    do {
      let url = try await source()
      defer { cleanSource(url) }
      let access = url.startAccessingSecurityScopedResource()
      defer { if access { url.stopAccessingSecurityScopedResource() } }
      uploadStage = kind == "document" ? "准备文档" : "压缩素材"
      let prepared = try await MediaPreparation.prepare(url)
      defer { if prepared.temporary { try? FileManager.default.removeItem(at: prepared.url) } }
      let hash = try DraftStore.hash(prepared.url)
      var draft = try model.drafts.loadOrCreate(owner: owner, date: selectedDate, type: "sunday-" + kind + "-" + hash)
      if draft.files.isEmpty {
        draft = try model.drafts.add(source: prepared.url, name: prepared.name, contentType: prepared.mime, to: draft)
      }
      guard let file = draft.files.first else { throw ClientError.archiveUnverified }
      uploadStage = "上传文件"
      let uploaded = try await model.assets.upload(file: file, url: model.drafts.fileURL(file, draft: draft),
        scope: "/social/conversations/" + group + "/attachments", owner: owner) { _ in }
      uploadStage = "归档"
      let response = try await model.read(path + "/files", method: "POST", body: .body([
        "date": selectedDate, "kind": kind, "attachmentId": uploaded.s("attachmentId"), "clientRequestId": file.id,
      ]))
      if date == selectedDate { data = data.adding(["files": data["files"].adding([kind: response["attachment"]])]) }
      _ = try? model.drafts.clear(draft)
    } catch is CancellationError {
    } catch { self.error = uploadStage + "未完成：" + error.localizedDescription }
  }

  private func readFile(_ file: JSON, forExport: Bool) async {
    guard !busy, let owner = model.member?.memberId else { return }
    busy = true; error = ""
    defer { busy = false }
    do {
      let local = LocalPreview(url: try await model.assets.download(
        asset: file, path: assetPath(file, scope: "chat"), owner: owner))
      if forExport { localExport = local } else { localPreview = local }
    } catch { self.error = error.localizedDescription }
  }
}

private struct SundayFileExporter: UIViewControllerRepresentable {
  @Environment(\.dismiss) private var dismiss
  let url: URL

  func makeCoordinator() -> Coordinator { Coordinator(dismiss: { dismiss() }) }

  func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
    let picker = UIDocumentPickerViewController(forExporting: [url], asCopy: true)
    picker.delegate = context.coordinator
    return picker
  }

  func updateUIViewController(_ picker: UIDocumentPickerViewController, context: Context) {}

  final class Coordinator: NSObject, UIDocumentPickerDelegate {
    let dismiss: () -> Void

    init(dismiss: @escaping () -> Void) { self.dismiss = dismiss }
    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
      dismiss()
    }
    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) { dismiss() }
  }
}

private struct SundayAttendancePage: View {
  @EnvironmentObject private var model: AppModel
  @Environment(\.dismiss) private var dismiss
  let path: String
  let data: JSON
  let onConfirmed: (JSON) -> Void
  @State private var late: [String: String] = [:]
  @State private var absent: Set<String> = []
  @State private var selection = ""
  @State private var result: JSON = .null
  @State private var request = RequestIdentity()
  @State private var busy = false
  @State private var error = ""
  private var members: [JSON] { data["members"].rows ?? [] }
  private var confirmed: Bool { !result.s("confirmedAt").isEmpty }
  private var selectionOpen: Binding<Bool> {
    Binding(get: { !selection.isEmpty }, set: { if !$0 { selection = "" } })
  }

  var body: some View {
    NavigationStack {
      ScrollView {
        VStack(alignment: .leading, spacing: 14) {
          Text("周日分享 · " + data.s("date")).fontWeight(.semibold)
          let leaveNames = (data["leaveMembers"].rows ?? []).map { $0.s("name") }
          Text("已请假：" + (leaveNames.isEmpty ? "暂无" : leaveNames.joined(separator: "、")))
            .font(.system(size: 14)).foregroundStyle(Oa.muted)
          if result == .null { editCards } else { resultCard }
          OaError(error: error)
          if busy { ProgressView() }
        }.padding(16)
      }.background(Oa.cream)
        .safeAreaInset(edge: .bottom) {
          if !confirmed {
            VStack(spacing: 8) {
              if result != .null { OaButton("返回修改", enabled: !busy) { result = .null } }
              OaButton(result == .null ? "预览乐捐" : result["totalCents"].int == 0 ? "确认出勤" : "确认并推送",
                solid: true, ink: Oa.ink, enabled: !busy && late.values.allSatisfy { (1...1440).contains(Int($0) ?? 0) }) {
                Task { await submit(confirm: result != .null) }
              }
            }.padding(16).background(Oa.paper)
          }
        }
        .navigationTitle(result == .null ? "周日分享出勤" : "乐捐推送确认")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { Button("关闭") { dismiss() }.disabled(busy) }
    }.onAppear { result = data["attendance"] }
      .sheet(isPresented: selectionOpen) { memberPicker }
      .interactiveDismissDisabled(busy)
  }

  private var editCards: some View {
    Group {
      OaCard {
        HStack {
          Text("迟到").font(.headline)
          Spacer()
          OaButton("选择迟到人") { selection = "late" }
        }
        ForEach(members.filter { late[$0.s("id")] != nil }, id: \.identity) { member in
          let id = member.s("id")
          HStack {
            Text(member.s("name"))
            Spacer()
            TextField("分钟数", text: Binding(get: { late[id] ?? "" }, set: {
              late[id] = String($0.filter(\.isNumber).prefix(4))
            })).keyboardType(.numberPad).textFieldStyle(.roundedBorder).frame(width: 86)
            Text("分钟")
          }
        }
        Text("每分钟 ¥100，最高 ¥1,000").font(.system(size: 14)).foregroundStyle(Oa.muted)
      }
      OaCard {
        HStack {
          Text("缺席").font(.headline)
          Spacer()
          OaButton("选择缺席人") { selection = "absent" }
        }
        ForEach(members.filter { absent.contains($0.s("id")) }, id: \.identity) { Text($0.s("name")) }
        Text("未请假缺席 ¥1,000").font(.system(size: 14)).foregroundStyle(Oa.muted)
      }
    }.disabled(busy)
  }

  private var resultCard: some View {
    OaCard {
      let rows = result["rows"].rows ?? []
      ForEach(rows, id: \.identity) { row in
        HStack {
          Text(row.s("name") + " · " + row.s("reason"))
          Spacer()
          Text(financeMoney(row["amountCents"])).bold()
        }
        Divider()
      }
      HStack {
        Text("合计").bold()
        Spacer()
        Text(financeMoney(result["totalCents"])).bold()
      }
      if confirmed {
        Text((result["messageIds"].rows ?? []).isEmpty ? "出勤已确认，无需推送" : "乐捐通知已推送")
      } else {
        Text("已请假缺席不计乐捐").font(.system(size: 14)).foregroundStyle(Oa.muted)
      }
    }
  }

  private var memberPicker: some View {
    NavigationStack {
      List(members, id: \.identity) { member in
        let id = member.s("id")
        let editingLate = selection == "late"
        Toggle(member.s("studentNo") + "  " + member.s("name"), isOn: Binding(
          get: { editingLate ? late[id] != nil : absent.contains(id) },
          set: { enabled in
            if editingLate { late[id] = enabled ? "" : nil }
            else if enabled { absent.insert(id) } else { absent.remove(id) }
          }
        )).disabled(editingLate ? absent.contains(id) : late[id] != nil)
      }.navigationTitle(selection == "late" ? "选择迟到人" : "选择缺席人")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { Button("完成") { selection = "" } }
    }
  }

  private func submit(confirm: Bool) async {
    guard !busy else { return }
    busy = true; error = ""
    defer { busy = false }
    var body: JSON = .object([
      "date": .string(data.s("date")),
      "late": .array(members.compactMap { member in
        let id = member.s("id")
        guard let value = late[id], let minutes = Int(value) else { return nil }
        return .object(["memberId": .string(id), "minutes": .number(Double(minutes))])
      }),
      "absent": .array(members.map { $0.s("id") }.filter(absent.contains).map(JSON.string)),
    ])
    if confirm {
      body = body.adding(["revision": .string(result.s("revision"))])
      body = body.adding(["clientRequestId": .string(request.key(for: body.fingerprint))])
    }
    do {
      result = try await model.read(path + (confirm ? "/confirm" : "/preview"), method: "POST", body: body)
      if confirm { onConfirmed(result) }
    } catch { self.error = error.localizedDescription }
  }
}
#endif
