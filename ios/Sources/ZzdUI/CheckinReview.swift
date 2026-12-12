#if os(iOS)
import SwiftUI
import ZzdCore

struct TeamCheckinTarget: Identifiable {
  let memberID: String
  let name: String
  let date: String
  let type: String
  var id: String { memberID + ":" + date + ":" + type }
}
struct TeamCheckinReviewPage: View {
  @EnvironmentObject private var model: AppModel
  let target: TeamCheckinTarget
  var queue:[TeamCheckinTarget]=[]
  @State private var position:Int?
  private var current:TeamCheckinTarget{if let position,queue.indices.contains(position){return queue[position]};return target}
  private var currentIndex:Int{queue.firstIndex{$0.id==current.id} ?? -1}
  let close: () -> Void
  @State private var detail = JSON.null
  @State private var error = ""
  @State private var retry = 0
  var body: some View {
    NavigationStack {
      if !detail.s("submissionId").isEmpty {
        ParityAssignmentPage(id: detail.s("submissionId"), close: close, showOriginal: true, review: detail, onReviewed: close,navigation:AnyView(HStack{Button("上一份作业"){position=currentIndex-1}.disabled(currentIndex<=0);Spacer();Text("\(currentIndex+1) / \(queue.count)").font(.system(size:14));Spacer();Button("下一份作业"){position=currentIndex+1}.disabled(currentIndex<0 || currentIndex>=queue.count-1)}.frame(minHeight:44).opacity(queue.count>1 ? 1:0))).id(current.id)
      } else {
        VStack(alignment: .leading, spacing: 16) {
          OaHeader(title: "原作业与核验", back: close, actions: { EmptyView() })
          Text(current.name + " · " + current.date).font(.system(size: 18))
          if !error.isEmpty { OaError(error: error) { retry += 1 } }
          else if detail == .null { ProgressView("正在读取原作业…") }
          else { Text("当前没有可查看的作业，可能已被撤回，请返回列表刷新。").font(.system(size: 16)) }
          Spacer()
        }.padding(14).background(Oa.cream)
      }
    }.task(id: current.id+String(retry)) {
      detail = .null; error = ""
      do {
        let fresh = try await model.read("/checkins/team/item", query: ["memberId": current.memberID, "date": current.date, "type": current.type])
        try Task.checkCancellation(); detail = fresh
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
  }
}
struct CheckinReviewPanel: View {
  @EnvironmentObject private var model: AppModel
  let source: JSON
  let onReviewed: () -> Void
  @State private var reason = ""
  @State private var rejecting = false
  @State private var decision = "passed"
  @State private var confirming = false
  @State private var busy = false
  @State private var error = ""
  @State private var request = JSON.null
  var body: some View {
    VStack(alignment: .leading, spacing: 8) {
      Text(source.s("code") == "MANUAL_INVALID" ? "✕ 作业无效" : source.s("status") == "passed" ? "✓ 核验通过" : source.s("status") == "failed" ? "✕ 核验未通过" : "? 待人工确认").font(.system(size:16,weight:.semibold)).foregroundStyle(Oa.ink)
      Text(source.s("reason", "等待核验")).font(.system(size: 14)).foregroundStyle(source.s("status") == "failed" ? .red : Oa.ink).lineLimit(1)
      if !source.s("reviewerName").isEmpty {
        Text("复核人：" + source.s("reviewerName") + " · " + displayTime(source.s("reviewedAt"))).font(.system(size: 13)).foregroundStyle(Oa.sub)
      }
      if source.yes("canReview") {
        Text("纪委审核 · 当前附件").font(.system(size:13)).foregroundStyle(Oa.sub)
        if !error.isEmpty { Text(error).font(.system(size: 14)).foregroundStyle(.red) }
        Text("判为无效后显示红叉，截止时仍无有效作业按规则乐捐 1,000 元。").font(.system(size:13)).foregroundStyle(Oa.sub)
        HStack(spacing: 6) {
          OaButton("退回更正", enabled: !busy) { rejecting = true }
          OaButton("确认通过", solid: true, ink: Oa.ink, enabled: !busy) { prepare("passed") }
          OaButton("无效", ink: .red, enabled: !busy) { prepare("invalid") }
        }
        if busy { ProgressView("正在保存复核结果…") }
      } else if source.s("status") == "pending" {
        Text("待纪委核验；普通队员可查看原作业").font(.system(size: 13)).foregroundStyle(Oa.amber)
      } else if source.s("status") == "processing" {
        Text("正在解析，结果出来后可继续核验").font(.system(size: 13)).foregroundStyle(Oa.sub)
      }
    }.padding(14).background(Oa.paper)
      .id(source.s("attachmentId"))
      .sheet(isPresented: $rejecting) {
        NavigationStack {
          Form { Section("当前附件的更正原因") { TextField("请填写具体原因（必填）",text:$reason,axis:.vertical).lineLimit(3...8) }; Text("仍无法判断可取消，保留黄色问号。").font(.system(size:14)) }
            .navigationTitle("退回更正").toolbar { ToolbarItem(placement:.cancellationAction){Button("取消"){rejecting=false}};ToolbarItem(placement:.confirmationAction){Button("下一步"){rejecting=false;prepare("failed")}.disabled(reason.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty)} }
        }.presentationDetents([.medium,.large])
      }
      .alert(decision == "passed" ? "确认这份作业合格？" : "确认退回这份作业？", isPresented: $confirming) {
        Button("取消", role: .cancel) {}
        Button(decision == "passed" ? "确认通过" : "确认退回", role: decision == "passed" ? nil : .destructive) { Task { await save() } }
      } message: {
        Text(decision == "passed" ? "请先核对原作业。确认后，打卡页和全员列表将同步为绿色勾。" : "退回后显示红叉，并私信本人、在全员群提醒更正。原因：" + reason)
      }
  }
  private func prepare(_ value: String) {
    decision = value
    let draft = JSON.body(["attachmentId": source.s("attachmentId"), "sourceSha": source.s("sourceSha"), "expectedUpdatedAt": source.s("expectedUpdatedAt"), "decision": value, "reason": value == "failed" ? reason.trimmingCharacters(in: .whitespacesAndNewlines) : ""])
    if request["input"] != draft { request = .object(["input": draft, "id": .string(UUID().uuidString)]) }
    if value == "invalid" { Task { await save() } }
    else { confirming = true }
  }
  private func save() async {
    guard !busy else { return }; busy = true; error = ""
    defer { busy = false }
    do {
      let input = request["input"].adding(["clientRequestId": request["id"]])
      let result = try await model.read("/checkins/review", method: "POST", body: input)
      guard result.yes("ok") else { throw ClientError.invalidResponse }; onReviewed()
    } catch is CancellationError {} catch { self.error = error.localizedDescription }
  }
}
#endif
