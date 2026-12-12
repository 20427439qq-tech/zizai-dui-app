#if DEBUG && os(iOS)
import SwiftUI
struct ChatRecallFixture:View{
 @State private var action="未操作"
 private var allowed:Bool{!ProcessInfo.processInfo.arguments.contains("--recall-expired")}
 var body:some View{
  ZStack{Color(hex:0xF5F6FA).ignoresSafeArea();VStack(spacing:20){Text("合成撤回菜单验收 · 无网络").font(.system(size:16));Text(allowed ? "本人且在撤回时限内" : "已超时或非本人消息");ChatActionGrid(canRecall:allowed){action=$0};Text(action).accessibilityLabel("已选操作："+action)}}
 }
}
#endif
