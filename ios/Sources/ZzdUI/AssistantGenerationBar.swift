#if os(iOS)
import SwiftUI
import ZzdCore
struct AssistantGenerationBar:View {
 let context:JSON
 let generation:JSON
 let receivedAt:TimeInterval
 let onEnd:()->Void
 @State private var tick=ProcessInfo.processInfo.systemUptime
 var body:some View {
   VStack(alignment:.leading,spacing:0){
    ForEach(generation["items"].rows ?? [],id:\.identity){ item in
     let status=AssistantProgress.view(item,serverTime:generation.s("serverTime"),age:tick-receivedAt)
     HStack(spacing:8){
      Text(status.live ? "●" : "○").font(.system(size:12)).foregroundStyle(status.live ? Oa.blue.opacity(Int(tick)%2==0 ? 1 : 0.4) : .gray)
      VStack(alignment:.leading,spacing:3){
       Text(item.s("name")+"："+status.text).font(.system(size:13))
       if status.live {Text("已等待\(status.elapsedSeconds)秒").font(.system(size:13))}
      }.foregroundStyle(.secondary)
      Spacer(minLength:0)
      if context != .null && item.identity == generation["items"].rows?.first?.identity {Button("结束",action:onEnd).font(.system(size:14)).frame(minHeight:40)}
     }.padding(.vertical,6).accessibilityElement(children:.combine)
    }
    if context != .null && (generation["items"].rows ?? []).isEmpty {
     HStack {
      Text("正在与"+context.s("name")+"对话，可直接追问").font(.system(size:13)).foregroundStyle(.secondary)
      Spacer(minLength:8)
      Button("结束",action:onEnd).font(.system(size:14)).frame(minHeight:40)
     }
    }
   }.padding(.horizontal,12).background(Oa.soft).task {
     while !Task.isCancelled {
       tick=ProcessInfo.processInfo.systemUptime
       do {try await Task.sleep(nanoseconds:1_000_000_000)} catch {return}
     }
   }
 }
}
#endif
