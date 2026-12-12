#if os(iOS)
import SwiftUI
import UIKit
import CoreText
import ZzdCore

struct DailyNotePage:View {
 @EnvironmentObject var model:AppModel
 @Environment(\.dismiss) private var dismiss
 let date:String
 @State private var note=DailyNote()
 @State private var revision=0
 @State private var dirty=false
 @State private var loaded=false
 @State private var saving=false
 @State private var busy=false
 @State private var editable=true
 @State private var sequence=Int64(Date().timeIntervalSince1970*1000)
 @State private var status="正在读取记录…"
 @State private var error=""
 @State private var yesterday=""
 @State private var conflict:JSON?
 @State private var preview=false
 @State private var privateNotes=false
 @State private var overwrite=false
 @State private var saveTask:Task<Void,Never>?
 @FocusState private var focused:String?
 private let store=DailyNoteStore()
 private var owner:String{model.member?.memberId ?? ""}
 private var publicText:String{note.snapshotText(date:date,name:model.member?.name ?? "",studentNo:model.member?.studentNo ?? "")}
 var body:some View {
  VStack(spacing:0){
   ViewThatFits(in:.horizontal){header;VStack{Text("日日新").font(.title2);HStack{close;Spacer();save}}.padding(.horizontal,12)}
   ScrollView {
    VStack(alignment:.leading,spacing:14){
     Text("记今日所得，迈明日一步。").foregroundStyle(Oa.muted)
     Text((model.member?.name ?? "")+" · "+date)
     Text(status).font(.system(size:14)).foregroundStyle(Oa.muted)
     if !editable{Text("已不是这份记录的日期，仅供查看。请返回打卡进入今天。").foregroundStyle(.red)}
     if !loaded{ProgressView()}
     if let conflict {
      OaCard(title:"云端有另一份更新"){
       Text("本机稿已保留。请先对照云端内容，合并后再选择保存。")
       Text((try? conflict["content"].decode(DailyNote.self))?.snapshotText(date:date,name:"",studentNo:"") ?? "云端内容读取失败").textSelection(.enabled)
       if let cloud=try? conflict["content"].decode(DailyNote.self){Text("私人随手记：\n"+cloud.notes).textSelection(.enabled)}
       Button("合并完成，保存本机版本"){overwrite=true}.disabled(busy || saving)
       Button("放弃本机编辑，采用云端内容"){adopt(conflict)}.disabled(busy || saving)
      }
     }
     if !yesterday.isEmpty {OaCard(title:"昨天留下的第一步"){
      Text(yesterday)
      Button("带入今日重点"){
       var value=note;while value.priorities.count<3{value.priorities.append(DailyPriority())}
       if let i=value.priorities.firstIndex(where:{$0.what.isEmpty}){value.priorities[i].what=yesterday;change(value)}else{error="今天的三件重点已填满，请自行调整后再带入"}
      }.disabled(!canEdit)
     }}
     OaCard(title:"今日重点"){
      Text("选1—3件重要的事，不必凑满。").font(.system(size:14)).foregroundStyle(Oa.muted)
      ForEach(0..<3,id:\.self){i in
       field("重点 \(i+1)",key:"what\(i)",text:priority(i,why:false),limit:300)
       field("为什么做这件事 \(i+1)",key:"why\(i)",text:priority(i,why:true),limit:300)
       Toggle("本人记录：已完成",isOn:Binding(get:{note.priorities.indices.contains(i) && note.priorities[i].done},set:{v in var n=note;while n.priorities.count<3{n.priorities.append(DailyPriority())};n.priorities[i].done=v;change(n)})).disabled(!canEdit)
      }
     }
     OaCard(title:"今日总结"){
      field("做成了什么、哪些没完成",key:"result",text:binding(\.result),limit:2000,lines:3)
      field("新发现、卡点或不再尝试的办法",key:"learning",text:binding(\.learning),limit:2000,lines:3)
     }
     OaCard(title:"明天第一步"){field("一件能直接开始的小事",key:"next",text:binding(\.nextStep),limit:500,lines:2)}
     DisclosureGroup("私人随手记",isExpanded:$privateNotes){field("仅本人可见，不进入打卡图片和群聊",key:"notes",text:binding(\.notes),limit:2000,lines:3)}
     OaError(error:error)
     Text("保存草稿不算打卡。正式提交后按工作计划归档、核验日期并同步全员群，沿用原截止时间。").font(.system(size:14)).foregroundStyle(Oa.muted)
    }.padding(16)
   }.scrollDismissesKeyboard(.interactively)
  }.background(Oa.cream).tint(Oa.blue)
   .safeAreaInset(edge:.bottom,spacing:0){
    VStack(spacing:6){if focused != nil{Button("收起键盘"){focused=nil}.font(.system(size:14))}
     Button{focused=nil;preview=true}label:{Text("预览并提交").frame(maxWidth:.infinity,minHeight:44)}.buttonStyle(.borderedProminent).tint(Oa.ink).disabled(!canEdit || saving || conflict != nil || !note.hasSubmissionContent || model.isDemo).accessibilityIdentifier("dailyPreview")
    }.padding(12).frame(maxWidth:.infinity).background(Oa.cream)
   }
   .interactiveDismissDisabled(busy || saving)
   .task{await load()}
   .onDisappear{saveTask?.cancel()}
   .alert("按本机内容保存到云端？",isPresented:$overwrite){Button("取消",role:.cancel){};Button("确认保存本机版本"){if let c=conflict{revision=c["revision"].int ?? revision;conflict=nil;dirty=true;Task{_ = await saveCloud()}}}}message:{Text("请先完成对照和合并。仅更新私人草稿，不改变已提交作业。")}
   .sheet(isPresented:$preview){previewPage.interactiveDismissDisabled(busy)}
 }
 private var canEdit:Bool{loaded && editable && !busy}
 private var header:some View{HStack{close;Text("日日新").font(.system(size:23,design:.serif));Spacer();save}.padding(.horizontal,8)}
 private var close:some View{Button("返回打卡"){do{try persist();dismiss()}catch{self.error=error.localizedDescription}}.frame(minHeight:44).disabled(busy || saving)}
 private var save:some View{Button(saving ? "保存中…" : "保存草稿"){Task{_ = await saveCloud()}}.frame(minHeight:44).disabled(!canEdit || saving || conflict != nil)}
 private func binding(_ path:WritableKeyPath<DailyNote,String>)->Binding<String>{Binding(get:{note[keyPath:path]},set:{v in var n=note;n[keyPath:path]=v;change(n)})}
 private func priority(_ i:Int,why:Bool)->Binding<String>{Binding(get:{guard note.priorities.indices.contains(i)else{return ""};return why ? note.priorities[i].why : note.priorities[i].what},set:{v in var n=note;while n.priorities.count<=i{n.priorities.append(DailyPriority())};if why{n.priorities[i].why=v}else{n.priorities[i].what=v};change(n)})}
 private func field(_ label:String,key:String,text:Binding<String>,limit:Int,lines:Int=1)->some View {
  VStack(alignment:.leading,spacing:4){Text(label).font(.system(size:14)).foregroundStyle(Oa.muted)
   TextField(label,text:text,axis:.vertical).lineLimit(lines...max(lines,8)).textFieldStyle(.roundedBorder).focused($focused,equals:key).disabled(!canEdit).accessibilityIdentifier("daily-"+key)
   Text("\(text.wrappedValue.utf16.count)/\(limit)").font(.system(size:13)).foregroundStyle(Oa.muted)
  }
 }
 private var previewPage:some View {
  VStack(alignment:.leading,spacing:12){
   Text("提交预览").font(.title2).foregroundStyle(Oa.ink)
   Text("以下内容归入今天的工作计划并同步全员群。私人随手记不包含在内。").font(.system(size:14))
   ScrollView{Text(publicText).frame(maxWidth:.infinity,alignment:.leading).textSelection(.enabled)}
   OaError(error:error)
  }.padding(16).background(Oa.paper)
   .safeAreaInset(edge:.bottom,spacing:0){VStack{
    Button{Task{await submit()}}label:{Text(busy ? "正在准备提交…" : "确认提交").frame(maxWidth:.infinity,minHeight:44)}.buttonStyle(.borderedProminent).tint(Oa.ink).disabled(busy || saving).accessibilityIdentifier("dailyConfirm")
    Button{preview=false}label:{Text("返回修改").frame(maxWidth:.infinity,minHeight:44)}.disabled(busy).accessibilityIdentifier("dailyBack")
   }.padding(12).frame(maxWidth:.infinity).background(Oa.paper)}
 }
 private func persist()throws{sequence+=1;try store.save(DailyNoteRecord(owner:owner,date:date,note:note,revision:revision,dirty:dirty,sequence:sequence))}
 private func change(_ value:DailyNote){
  do{try value.validate();note=value;dirty=true;error="";try persist();status="已保留本机草稿，等待云端保存"}
  catch{self.error=error.localizedDescription;return}
  saveTask?.cancel();saveTask=Task{do{try await Task.sleep(for:.milliseconds(1500));if !saving && conflict==nil{_ = await saveCloud()}}catch{}}
 }
 private func adopt(_ remote:JSON){do{note=try remote["content"].decode(DailyNote.self);try note.validate();revision=remote["revision"].int ?? 0;dirty=false;conflict=nil;try persist();status="已采用云端草稿";error=""}catch{self.error=error.localizedDescription}}
 private func load()async{
  do{if let local=try store.load(owner:owner,date:date){note=local.note;revision=local.revision;dirty=local.dirty;sequence=max(sequence,local.sequence)}}catch{self.error="本机草稿读取失败："+error.localizedDescription;return}
  do{
   let remote=try await model.read("/daily-notes",query:["date":date]);let cloud=remote["content"] == .null ? DailyNote() : try remote["content"].decode(DailyNote.self);try cloud.validate()
   editable=remote["clock"].s("localDate")==date
   switch DailyNoteMerge.decide(local:note,dirty:dirty,revision:revision,cloud:cloud,cloudRevision:remote["revision"].int ?? 0){
   case .cloud:note=cloud;revision=remote["revision"].int ?? 0;dirty=false
   case .conflict:conflict=remote
   case .local:break
   }
   try persist();status=dirty ? "本机有草稿，等待保存" : "私人草稿 · 正式提交后才计入打卡"
   if let day=DateFormat.formatter().date(from:date),let prior=Calendar(identifier:.gregorian).date(byAdding:.day,value:-1,to:day){yesterday=(try? await model.read("/daily-notes",query:["date":DateFormat.formatter().string(from:prior)]))?["content"].s("nextStep") ?? ""}
   loaded=true
   if dirty && conflict==nil && editable{_ = await saveCloud()}
  }catch{loaded=true;self.error=error.localizedDescription;status="仅本机草稿 · 云端未确认保存"}
 }
 @discardableResult private func saveCloud()async->Bool {
  guard loaded,!saving,conflict==nil,editable,!model.isDemo else{return false}
  saving=true;let snapshot=note;defer{saving=false}
  do{
   try persist()
   if !dirty{return true}
   let remote=try await model.read("/daily-notes",method:"PUT",body:.object(["revision":.integer(Int64(revision)),"content":try snapshot.json()]),query:["date":date])
   revision=remote["revision"].int ?? revision;editable=remote["clock"].s("localDate")==date;dirty=note != snapshot;try persist();status=dirty ? "本机有新编辑，等待继续保存" : "已保存私人草稿 · 尚未提交打卡";error=""
   if dirty{saveTask=Task{do{try await Task.sleep(for:.milliseconds(1500));_ = await saveCloud()}catch{}}}
   return true
  }catch{
   if (error as? APIError)?.code=="DAILY_NOTE_CONFLICT"{conflict=try? await model.read("/daily-notes",query:["date":date])}
   self.error="本机内容保留，云端未确认保存："+error.localizedDescription;return false
  }
 }
 private func submit()async{
  guard !busy,!saving else{return};busy=true;error="";defer{busy=false}
  do{
   guard note.hasSubmissionContent else{throw ClientError.notReady("请先填写今天的重点或总结")}
   guard await saveCloud() else{throw ClientError.notReady(error.isEmpty ? "请先保存草稿并处理冲突" : error)}
   let member=try await model.api.me();guard member.memberId==owner else{throw ClientError.sessionChanged}
   let checkins=try await model.read("/checkins");guard checkins.s("date")==date else{throw ClientError.notReady("作业日期已变化，请返回打卡刷新")}
   let row=checkins["items"].rows?.first{$0.s("type")=="work_plan"} ?? .null
   guard row.s("submissionId").isEmpty || row["verification"].s("status")=="failed" else{throw ClientError.notReady("工作计划已提交；需要更换时，请先返回打卡撤回原作业")}
   var old=try model.drafts.loadOrCreate(owner:owner,date:date,type:"work_plan")
   guard !(await model.uploads.isActive(old.id))else{throw ClientError.notReady("这份作业正在后台上传，请返回打卡查看进度")}
   if !old.files.isEmpty {
    var stale:JSON = .null
    do{stale=try await model.read("/mobile/submissions",query:["clientSubmissionId":old.id])}
    catch let e as APIError where e.status==404 && !old.archived && old.submissionId==nil{}
    if stale.yes("withdrawn") || (old.archived && row["verification"].s("status")=="failed") {old=try model.drafts.clear(old)}
    else if old.archived || old.submissionId != nil{throw ClientError.notReady("原作业状态仍需确认，请先返回打卡查看或撤回")}
   }
   let pages=try DailyNoteImages.render(text:publicText,date:date,name:member.name,studentNo:member.studentNo)
   defer{try? FileManager.default.removeItem(at:pages[0].deletingLastPathComponent())}
   let draft=try model.drafts.dailySnapshot(owner:owner,date:date,text:publicText,pages:pages)
   try await model.uploads.enqueue(draft);preview=false;dismiss()
  }catch{self.error=error.localizedDescription}
 }
}

enum DailyNoteImages {
 @MainActor static func render(text:String,date:String,name:String,studentNo:String)throws->[URL]{
  let attrs:[NSAttributedString.Key:Any]=[.font:UIFont.systemFont(ofSize:29),.foregroundColor:UIColor(red:0.09,green:0.24,blue:0.20,alpha:1),.paragraphStyle:{let p=NSMutableParagraphStyle();p.lineSpacing=12;return p}()]
  let body=NSAttributedString(string:text,attributes:attrs),framesetter=CTFramesetterCreateWithAttributedString(body)
  let folder=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
  try FileManager.default.createDirectory(at:folder,withIntermediateDirectories:true)
  var offset=0,pages:[URL]=[]
  do{while offset<body.length{
   guard pages.count<20 else{throw ClientError.notReady("生成记录页过多，请精简内容")}
   let frame=CTFramesetterCreateFrame(framesetter,CFRange(location:offset,length:0),CGPath(rect:CGRect(x:60,y:100,width:1040,height:1290),transform:nil),nil)
   let length=CTFrameGetVisibleStringRange(frame).length;guard length>0 else{throw ClientError.invalidResponse}
   let format=UIGraphicsImageRendererFormat();format.scale=1
   let data=UIGraphicsImageRenderer(size:CGSize(width:1160,height:1560),format:format).jpegData(withCompressionQuality:0.88){ctx in
    UIColor(red:1,green:0.996,blue:0.976,alpha:1).setFill();ctx.fill(CGRect(x:0,y:0,width:1160,height:1560))
    ("\(date) · \(name) · 学号 \(studentNo)" as NSString).draw(at:CGPoint(x:60,y:55),withAttributes:attrs)
    let c=ctx.cgContext;c.saveGState();c.translateBy(x:0,y:1560);c.scaleBy(x:1,y:-1);CTFrameDraw(frame,c);c.restoreGState()
    ("日日新 · 第\(pages.count+1)页" as NSString).draw(at:CGPoint(x:60,y:1490),withAttributes:attrs)
   }
   let file=folder.appendingPathComponent("page-\(pages.count+1).jpg");try data.write(to:file,options:.atomic);pages.append(file);offset+=length
  };return pages}catch{try? FileManager.default.removeItem(at:folder);throw error}
 }
}
#endif
