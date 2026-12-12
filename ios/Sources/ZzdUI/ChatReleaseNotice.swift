#if os(iOS)
import SwiftUI
import ZzdCore
struct ChatReleaseNotice: View {
 let notice: ReleaseAnnouncement
 @State private var open=false
 var body: some View {
  Button("查看升级说明"){open=true}.font(.system(size:15)).frame(minHeight:44)
   .accessibilityIdentifier("chat-release-details")
   .fullScreenCover(isPresented:$open){
    VStack(spacing:0){
     OaHeader(title:"升级说明",back:{open=false},actions:{EmptyView()})
     ScrollView { VStack(alignment:.leading,spacing:16){
      Text("\(notice.platform == "ios" ? "iOS" : "APK") v\(notice.version)").font(.system(size:22,weight:.semibold))
      Text(displayTime(notice.publishedAt)).font(.system(size:14)).foregroundStyle(Oa.sub)
      ForEach(Array(notice.notes.enumerated()),id:\.offset){_,note in Text("• "+note).font(.system(size:16))}
      Divider()
      Text(notice.platform == "ios" ? "iPhone请通过Mac覆盖安装更新，保留原账号和资料。" : "安卓请到“我的 → 关于与更新 → 检查更新”升级。").font(.system(size:15))
     }.frame(maxWidth:.infinity,alignment:.leading).padding(20) }
    }.background(Oa.page).tint(Oa.blue)
   }
 }
}
#endif
