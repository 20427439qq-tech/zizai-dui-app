#if DEBUG && os(iOS)
import SwiftUI
import ZzdCore
struct AssistantProgressFixture:View {
 @State private var receivedAt=ProcessInfo.processInfo.systemUptime
 private var failed:Bool{ProcessInfo.processInfo.arguments.contains("--progress-stale")}
 var body:some View {
  let row=JSON.object(["jobId":.string("1"),"name":.string("自在拾光"),"stage":.string(failed ? "stalled" : "generating"),"text":.string("正在根据资料组织回答"),"live":.bool(!failed),"startedAt":.string("2026-10-22T00:00:00.000Z"),"heartbeatAt":.string("2026-10-22T00:00:05.000Z")])
  VStack(spacing:0){Text("自在队全员群").font(.system(size:22,weight:.semibold)).padding();AssistantGenerationBar(context:.object(["name":.string("自在拾光")]),generation:.object(["serverTime":.string("2026-10-22T00:00:06.000Z"),"items":.array([row])]),receivedAt:receivedAt,onEnd:{});Spacer();Text("合成界面验收 · 无网络").font(.system(size:14)).padding()}.background(Color(hex:0xF5F6FA))
 }
}
#endif
