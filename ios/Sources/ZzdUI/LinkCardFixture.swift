#if DEBUG && os(iOS)
import SwiftUI
import ZzdCore
private actor LinkCardTransport:HTTPTransport{
 let fallback=SyntheticUITransport()
 func send(_ request:URLRequest,file:URL?)async throws->(Data,HTTPURLResponse){
  if request.url?.path.hasSuffix("/link-preview")==true {
   let url=URLComponents(url:request.url!,resolvingAgainstBaseURL:false)?.queryItems?.first(where:{$0.name=="url"})?.value ?? ""
   let value=JSON.body(["title":url.contains("unavailable") ? "网页链接":"读书交流：给每个人发言的机会","description":url.contains("unavailable") ? "":"一个简短的交流安排，让分享更轻松。","source":url.contains("unavailable") ? "unavailable.example":"阅读手记","status":"ready"])
   return(try JSONEncoder().encode(value),HTTPURLResponse(url:request.url!,statusCode:200,httpVersion:nil,headerFields:nil)!)
  };return try await fallback.send(request,file:file)
 }
}
struct LinkCardFixture:View{
 @StateObject private var model=AppModel(api:APIClient(transport:LinkCardTransport(),vault:EmptyVault()),downloader:SyntheticAssetDownloader())
 @State private var menu=false
 func row(_ id:String,_ url:String)->JSON{.body(["messageId":id,"conversationId":"synthetic-chat","senderName":"合成队友","text":url,"createdAt":"2026-10-22T02:00:00Z"]).adding(["attachments":.array([])])}
 var body:some View{Group{if model.restoring{ProgressView("正在准备合成界面")}else{ScrollView{VStack(spacing:10){Text("合成链接卡片验收 · 无真实聊天数据").font(.system(size:14));ChatBubble(row:row("synthetic-link","https://example.com/article"),mine:true,selected:false,choose:{},menu:{menu=true},peer:{},locateReply:{_ in});ChatBubble(row:row("synthetic-fallback","https://unavailable.example/article"),mine:false,selected:false,choose:{},menu:{menu=true},peer:{},locateReply:{_ in})}}.background(Color(hex:0xF5F6FA))}}.environmentObject(model).task{await model.restore()}.alert("消息菜单",isPresented:$menu){Button("确定"){} }message:{Text("复制链接 · 转发 · 收藏 · 撤回")}}
}
#endif
