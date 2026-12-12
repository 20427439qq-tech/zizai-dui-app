#if os(iOS)
import SwiftUI
import SafariServices
import ZzdCore
struct ChatWebDestination:Identifiable{let url:URL;var id:String{url.absoluteString}}
struct ChatWebPage:UIViewControllerRepresentable{
 let url:URL
 func makeUIViewController(context:Context)->SFSafariViewController{let view=SFSafariViewController(url:url);view.dismissButtonStyle = .close;return view}
 func updateUIViewController(_ controller:SFSafariViewController,context:Context){}
}
struct ChatLinkCards:View{
 let row:JSON
 var open:(URL)->Void
 var body:some View{ForEach(chatLinks(row.s("text")),id:\.self){url in ChatLinkCard(conversation:row.s("conversationId"),message:row.s("messageId"),url:url,open:open)}}
}
struct ChatLinkCard:View{
 @EnvironmentObject var model:AppModel
 let conversation:String
 let message:String
 let url:String
 var open:(URL)->Void
 @State private var preview:JSON = .null
 @State private var loading=true
 var body:some View{
  Button{if let u=URL(string:url){open(u)}}label:{
   VStack(alignment:.leading,spacing:10){
    HStack(alignment:.top,spacing:12){
     VStack(alignment:.leading,spacing:6){
      Text(preview.s("title",loading ? "正在读取网页…":"网页链接")).font(.system(size:16,weight:.medium)).lineLimit(2).frame(maxWidth:.infinity,alignment:.leading)
      if !preview.s("description").isEmpty{Text(preview.s("description")).font(.system(size:13)).foregroundStyle(Oa.sub).lineLimit(2)}
     }
     if let data=Data(base64Encoded:preview.s("thumbnail")),data.count<=49152,let image=UIImage(data:data){Image(uiImage:image).resizable().scaledToFill().frame(width:56,height:56).clipped()}
     else{Image(systemName:"link").font(.system(size:25)).foregroundStyle(Color(hex:0x8E99A5)).frame(width:56,height:56).background(Color(hex:0xF1F3F5))}
    }
    Divider()
    HStack(spacing:5){Image(systemName:"globe").font(.system(size:12));Text(preview.s("source",URL(string:url)?.host ?? "网页链接")).font(.system(size:13)).lineLimit(1)}.foregroundStyle(Oa.sub)
   }.foregroundStyle(Color(hex:0x1D1D1D)).padding(12).frame(maxWidth:244,alignment:.leading).background(.white,in:RoundedRectangle(cornerRadius:6))
  }.buttonStyle(.plain).accessibilityLabel("打开链接："+preview.s("title","网页链接"))
   .task(id:message+url){defer{loading=false};do{preview=try await model.read("/social/conversations/\(conversation)/messages/\(message)/link-preview",query:["url":url])}catch is CancellationError{}catch{preview = .null}}
 }
}
#endif
