#if os(iOS)
import SwiftUI
import ZzdCore
import UniformTypeIdentifiers
import ImageIO
import PhotosUI

func financeMoney(_ n:JSON)->String { ParityContract.amount(n) }
func financeStatus(_ s:String)->String { ["unpaid":"待收","pending":"待确认","confirmed":"已收款","approved":"确认支出","rejected":"已退回"][s] ?? s }

struct ParityFinancePage:View {
 private static let defaultStartDate = DateComponents(
  calendar: Calendar(identifier: .gregorian),
  timeZone: TimeZone(identifier: "Asia/Shanghai"),
  year: 2026, month: 11, day: 26
 ).date!

 @EnvironmentObject var model:AppModel
 @EnvironmentObject var router:ParityRouter
 @Environment(\.scenePhase) var phase
 @State private var data:JSON = .null
 @State private var error=""
 @State private var startDate = Self.defaultStartDate
 @State private var endDate = max(Self.defaultStartDate, Date())
 @State private var revision=0
 private var base:String { "/social/conversations/"+router.groupID+"/finance" }
 var body:some View {
  OaPage(title:"财务",root:true,actions:{
   if data.yes("canExpense") { Button("支出"){router.push(.financeForm,"expense")}.font(.system(size:16)).frame(minHeight:44) }
  }) {
   ScrollView {
    VStack(alignment:.leading,spacing:12) {
     OaError(error:error){revision += 1}
     if data == .null && error.isEmpty { ProgressView("正在读取财务…") }
     if data != .null {
      OaCard {
       Text("账面结余").font(.system(size:17))
       Text(financeMoney(data["balanceCents"])).font(.system(size:32,weight:.bold)).foregroundStyle(Oa.blue)
       HStack { summary("待收",data["outstandingCents"]);Divider();summary("待确认",data["pendingCents"]) }
      }
      HStack(spacing:8) {
       VStack(alignment:.leading){Text("起始日").font(.system(size:14));DatePicker("起始日",selection:$startDate,displayedComponents:.date).labelsHidden()}.frame(maxWidth:.infinity,alignment:.leading)
       VStack(alignment:.leading){Text("截止日").font(.system(size:14));DatePicker("截止日",selection:$endDate,in:startDate...,displayedComponents:.date).labelsHidden()}.frame(maxWidth:.infinity,alignment:.leading)
      }.onChange(of:startDate){_,value in if FinanceContract.day(endDate)<FinanceContract.day(value){endDate=value}}
      if data.s("startDate")==FinanceContract.day(startDate) && data.s("endDate")==FinanceContract.day(endDate) {
      Text("期初 "+financeMoney(data["period"]["openingCents"])+" · 已收 "+financeMoney(data["period"]["incomeCents"])+" · 已支 "+financeMoney(data["period"]["expenseCents"])).font(.system(size:13)).foregroundStyle(Oa.sub)
      HStack(alignment:.top,spacing:6) { incomeColumn;expenseColumn }
      OaCard { HStack { Text("期末结余");Spacer();Text(financeMoney(data["period"]["balanceCents"])).bold().foregroundStyle(Oa.blue) } }
      Text("来源："+data.s("source")+" · "+displayTime(data.s("checkedAt"))).font(.system(size:13)).foregroundStyle(Oa.sub)
      }else if error.isEmpty{ProgressView("正在更新所选日期段…")}
     }
    }.padding(12)
   }.refreshable{await load()}.environment(\.timeZone,TimeZone(identifier:"Asia/Shanghai")!)
  }.overlay(alignment:.topLeading){Button("赞助"){router.push(.financeForm,"sponsorship")}.font(.system(size:16)).frame(minWidth:64,minHeight:44).padding(.top,6).padding(.leading,10).disabled(model.isDemo)}
   .task(id:FinanceContract.day(startDate)+FinanceContract.day(endDate)+String(revision)+String(describing:phase)){guard phase == .active else{return};repeat {await load();do{try await Task.sleep(nanoseconds:10_000_000_000)}catch{return}}while !Task.isCancelled}
 }
 private func summary(_ title:String,_ amount:JSON)->some View { VStack(alignment:.leading,spacing:6){Text(title);Text(financeMoney(amount)).bold()}.frame(maxWidth:.infinity,alignment:.leading) }
 private var incomeColumn:some View {
  VStack(alignment:.leading,spacing:8) {
   Text("收入").font(.system(size:20,weight:.bold)).foregroundStyle(Oa.blue)
   let rows=data["income"].rows ?? []
   if rows.isEmpty {Text("暂无收入记录").font(.system(size:14))}
   ForEach(rows,id:\.identity){r in
    Button{router.push(.financeReceipt,r.s("id"),"",r.fingerprint)}label:{
     FinanceLedgerCard {
      FinanceIdentityLine(name:r.s("name"),date:r.s("ledgerDate",r.s("bookedDate",String(r.s("createdAt").prefix(10)))))
      FinanceAmountLine(amount:financeMoney(r["amountCents"]),status:financeStatus(r.s("status")),color:r.s("status")=="unpaid" ? .red:r.s("status")=="confirmed" ? .green:Oa.amber)
      Text(FinanceContract.incomeDescription(r)).font(.system(size:14))
      if r["balanceCents"] != .null {Text("结余 "+financeMoney(r["balanceCents"])).font(.system(size:13))}
     }
    }.buttonStyle(.plain).frame(maxWidth:.infinity,alignment:.leading)
   }
  }.frame(maxWidth:.infinity,alignment:.topLeading)
 }
 private var expenseColumn:some View {
  VStack(alignment:.leading,spacing:8) {
   Text("支出").font(.system(size:20,weight:.bold)).foregroundStyle(Oa.blue)
   let rows=data["expenses"].rows ?? []
   if rows.isEmpty {Text("暂无支出记录").font(.system(size:14))}
   ForEach(rows,id:\.identity){r in
    Button{router.push(.financeExpense,r.s("id"),"",r.fingerprint)}label:{
     FinanceLedgerCard {
      FinanceIdentityLine(name:r.s("name","支出"),date:r.s("date"))
      FinanceAmountLine(amount:financeMoney(r["amountCents"]),status:r.s("status")=="pending" ? "申请中":financeStatus(r.s("status")),color:Oa.blue)
      Text(r.s("content")).font(.system(size:14))
      if r["balanceCents"] != .null {Text("结余 "+financeMoney(r["balanceCents"])).font(.system(size:13))}
     }
    }.buttonStyle(.plain).frame(maxWidth:.infinity,alignment:.leading)
   }
  }.frame(maxWidth:.infinity,alignment:.topLeading)
 }
 private func load()async {
  guard !router.groupID.isEmpty else{return}
  let start=FinanceContract.day(startDate),end=FinanceContract.day(endDate);guard start<=end else{return}
  do{let response=try await model.read(base,query:["startDate":start,"endDate":end]);guard !Task.isCancelled,start==FinanceContract.day(startDate),end==FinanceContract.day(endDate) else{return};data=response;error=""}catch is CancellationError{}catch{if !Task.isCancelled{self.error=error.localizedDescription}}
 }
}

private struct FinanceLedgerCard<Content:View>:View {
 @ViewBuilder var content:Content
 var body:some View {VStack(alignment:.leading,spacing:6){content}.frame(maxWidth:.infinity,alignment:.leading).padding(10).background(.white,in:RoundedRectangle(cornerRadius:16))}
}
private struct FinanceIdentityLine:View {
 let name:String
 let date:String
 var body:some View {
  HStack(alignment:.firstTextBaseline,spacing:4){Text(name).font(.system(size:16,weight:.semibold));Spacer(minLength:0);Text(date).font(.system(size:13)).foregroundStyle(Oa.sub).multilineTextAlignment(.trailing)}.frame(maxWidth:.infinity,alignment:.leading)
 }
}
private struct FinanceAmountLine:View {
 let amount:String
 let status:String
 let color:Color
 var body:some View {
  HStack(alignment:.firstTextBaseline,spacing:4){Text(amount).font(.system(size:16,weight:.bold)).layoutPriority(1);Spacer(minLength:0);Text(status).font(.system(size:13)).foregroundStyle(color).lineLimit(1).fixedSize(horizontal:true,vertical:false)}.frame(maxWidth:.infinity,alignment:.leading)
 }
}

struct ParityFinanceForm:View {
 @EnvironmentObject var model:AppModel
 @EnvironmentObject var router:ParityRouter
 let kind:String
 var chargeDate:String?=nil
 @State private var data:JSON = .null
 @State private var amount=""
 @State private var content=""
 @State private var remark=""
 @State private var error=""
 @State private var date=Date()
 @State private var busy=false
 @State private var picker=false
 @State private var camera=false
 @State private var draft:UploadDraft?
 @State private var request=RequestIdentity()
 private var expense:Bool {kind=="expense"}
 private var own:[JSON] {(data["ownCharges"].rows ?? []).filter{$0.s("status")=="unpaid" && (chargeDate == nil || $0.s("date")==chargeDate)}}
 private var cents:Int? {kind=="contribution" ? own.compactMap{$0["amountCents"].int}.reduce(0,+):FinanceContract.cents(amount)}
 private var base:String {"/social/conversations/"+router.groupID+"/finance"}
 var body:some View {
  OaPage(title:expense ? "申请支出":kind=="contribution" ? "乐捐":"赞助",actions:{EmptyView()}) {
   VStack(spacing:0) {
    ScrollView {
     VStack(alignment:.leading,spacing:14) {
      Text((expense ? "申请人：":"提交人：")+(model.member?.name ?? "")).font(.system(size:18))
      if expense {DatePicker("支出日期",selection:$date,in:...Date(),displayedComponents:.date)}
      if kind=="contribution" {
       Text("待缴合计 "+financeMoney(cents.map{.number(Double($0))} ?? .null)).font(.system(size:22,weight:.semibold))
       ForEach(own,id:\.identity){r in Text(r.s("date")+" "+r.s("typeName")+" · "+financeMoney(r["amountCents"])).font(.system(size:14))}
      }else{
       OaField(label:"金额（元）",text:$amount).keyboardType(.decimalPad)
       OaField(label:expense ? "支出内容（必填）":"赞助说明（选填）",text:$content)
      }
      if expense {
       OaField(label:"备注（选填）",text:$remark)
       Text("审批人："+data["approver"].s("name"))
       Text("提交后将在全员群发送申请，审批通过后计入支出。").font(.system(size:14)).foregroundStyle(Oa.sub)
      }else{
       HStack {
        if kind != "contribution" {OaButton("拍照"){camera=true}}
        OaButton("从相册选择付款截图"){picker=true}
       }
       if let d=draft,let f=d.files.first {if let url=try? model.drafts.fileURL(f,draft:d) {FinanceReceiptPreview(url:url)}else{Text("照片预览暂不可用，请重新选择").foregroundStyle(Oa.amber)};Text("已选："+f.name).font(.system(size:14))}
       Text("财务核实到账后确认，提交凭证不会直接增加结余。").font(.system(size:14)).foregroundStyle(Oa.sub)
      }
      OaError(error:error)
      if busy {ProgressView("正在提交…")}
     }.padding(16).disabled(busy)
    }
    OaButton(expense ? "提交申请":"提交凭证",solid:true,enabled:!busy && data != .null && (cents ?? 0)>0 && (expense ? !content.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty:draft?.files.first != nil)) {Task{await submit()}}.padding(16)
   }
  }.environment(\.timeZone,TimeZone(identifier:"Asia/Shanghai")!).onAppear {
   if chargeDate != nil && data == .null && draft == nil {picker=true}
  }.task{do{data=try await model.read(base)}catch{self.error=error.localizedDescription}}
   .sheet(isPresented:$picker) {
    NativePhotoPicker(limit:1,filter:.images,kind:"付款截图"){urls in
     picker=false
     if let url=urls.first {Task{defer{cleanPickedFile(url)};await select(url)}}
    }
   }
   .fullScreenCover(isPresented:$camera){CameraCapture{url in camera=false;if let url{Task{await select(url)}}}.ignoresSafeArea()}
 }
 private func select(_ url:URL)async {
  do {
   guard let owner=model.member?.memberId else{throw ClientError.sessionChanged}
   draft = try await prepareFinanceReceipt(url, owner: owner, scope: kind, store: model.drafts)
   error = ""
  }catch{self.error=error.localizedDescription}
 }
 private func submit()async {
  guard !busy,let n=cents,n>0,let owner=model.member?.memberId else{return};busy=true;defer{busy=false}
  do {
   var fields:[String:JSON]=["amountCents":.number(Double(n)),"content":.string(content)]
   if expense {fields["date"] = .string(FinanceContract.day(date));fields["remark"] = .string(remark)}
   else {
    guard let d=draft,let f=d.files.first else{throw ClientError.notReady("请选择凭证")}
    let a=try await model.assets.upload(file:f,url:model.drafts.fileURL(f,draft:d),scope:"/social/conversations/"+router.groupID+"/attachments",owner:owner){_ in}
    fields["kind"] = .string(kind);fields["receiptAttachmentId"] = .string(a.s("attachmentId"))
    if kind=="contribution" {fields["chargeIds"] = .array(own.map{$0["id"]})}
   }
   let intent=JSON.object(fields);fields["clientRequestId"] = .string(request.key(for:base+kind+intent.fingerprint))
   _=try await model.read(base+(expense ? "/expenses":"/receipts"),method:"POST",body:.object(fields))
   if let draft{_ = try? model.drafts.clear(draft)};router.back()
  }catch{self.error=error.localizedDescription}
 }
}

private func prepareFinanceReceipt(_ url: URL, owner: String, scope: String, store: DraftStore) async throws -> UploadDraft {
 let access = url.startAccessingSecurityScopedResource()
 defer { if access { url.stopAccessingSecurityScopedResource() } }
 let prepared = try await MediaPreparation.prepare(url)
 defer { if prepared.temporary { try? FileManager.default.removeItem(at: prepared.url) } }
 let size = try prepared.url.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? Int.max
 guard prepared.mime.hasPrefix("image/"), size > 0, size <= 20 * 1024 * 1024 else {
  throw ClientError.notReady("付款凭证须为20 MiB以内的图片")
 }
 let hash = try DraftStore.hash(prepared.url)
 let draft = try store.loadOrCreate(owner: owner, date: FinanceContract.day(Date()), type: "finance-" + scope + "-" + hash)
 return draft.files.isEmpty ? try store.add(source: prepared.url, name: prepared.name, contentType: prepared.mime, to: draft) : draft
}

struct ParityFinanceReceipt:View {
 @EnvironmentObject var model:AppModel
 @EnvironmentObject var router:ParityRouter
 let initial:JSON
 @State private var row:JSON = .null
 @State private var action=FinanceActionState()
 private var busy:Bool {action.submitting}
 @State private var decision=""
 @State private var error=""
 @State private var progress=""
 @State private var picker=false
 @State private var draft:UploadDraft?
 @State private var uploadedId:String?
 @State private var request=RequestIdentity()
 private var r:JSON {row == .null ? initial:row}
 private var base:String {"/social/conversations/"+router.groupID+"/finance"}
 private var canUpload:Bool {r.s("status")=="unpaid" && r.yes("canUploadReceipt")}
 private var canDecide:Bool {r.s("status")=="pending" && r.yes("canDecide")}
 private var canBook:Bool {canDecide && r["receiptAsset"].s("status")=="archived"}
 var body:some View {
  OaPage(title:"收入详情",actions:{EmptyView()}) {
   ScrollView {VStack(alignment:.leading,spacing:16){
    Text(r.s("name")).font(.system(size:22,weight:.semibold));Text(financeMoney(r["amountCents"])).font(.system(size:32,weight:.bold));Text(financeStatus(r.s("status")));Text(FinanceContract.incomeDescription(r));Text(r.s("content"))
    if r["receiptAsset"] != .null || canUpload || canDecide {
     OaCard {
      Text("付款凭证").font(.system(size:17,weight:.semibold))
      if r["receiptAsset"] != .null {FinanceArchivedReceipt(asset:r["receiptAsset"])}
      else {Text("请先上传付款截图").font(.system(size:14)).foregroundStyle(Oa.sub)}
      if canUpload {
       OaButton("从相册选择付款截图",enabled:!busy){picker=true}
       if draft != nil && !error.isEmpty {
        Button("重试上传"){startUpload()}.frame(minHeight:44).disabled(busy)
       }
      }
     }
    }
    if r.yes("legacy"){Text("历史截图尚未经财务确认，请核对实际到账。").foregroundStyle(Oa.amber)}
    if canUpload || canDecide {
     OaButton("确认入账",solid:true,ink:canBook && !busy ? Oa.blue : Color.gray,enabled:canBook && !busy){decision="confirmed"}
     if canDecide {Button("退回凭证"){decision="rejected"}.frame(minHeight:44).disabled(busy)}
    }
    if busy {ProgressView(progress)}
    OaError(error:error){Task{await reload()}}
   }.padding(16)}
  }.task{await reload()}
   .sheet(isPresented:$picker) {
    NativePhotoPicker(limit:1,filter:.images,kind:"付款凭证"){urls in
     picker=false
     if let url=urls.first {startUpload(url)}
    }
   }
   .alert(decision=="confirmed" ? "确认实际到账？":"退回凭证？",isPresented:Binding(get:{!decision.isEmpty},set:{if !$0{decision=""}})){
    let selected=decision
    Button("取消",role:.cancel){}
    Button("确认"){
     if canDecide && (selected=="rejected" || canBook) && action.begin(){
      decision="";error="";progress="正在提交…";Task{await decide(selected)}
     }
    }
   }message:{Text("请核对收款账户及金额 "+financeMoney(r["amountCents"]))}
 }
 private func reload()async {
  guard !busy else{return}
  let before=row
  do {
   let fresh=try await model.read(base+"/income/"+initial.s("id"))
   if !busy && row==before {row=fresh;error=""}
  }catch is CancellationError{}catch{if !busy && row==before{self.error=error.localizedDescription}}
 }
 private func startUpload(_ url:URL?=nil) {
  guard canUpload,action.begin() else {if let url {cleanPickedFile(url)};return}
  error="";progress="正在上传凭证…"
  Task { await upload(url) }
 }
 private func upload(_ url:URL?)async {
  defer {if let url {cleanPickedFile(url)};progress="";action.finish()}
  do {
   guard let owner=model.member?.memberId else{throw ClientError.sessionChanged}
   if let url {
    let selected=try await prepareFinanceReceipt(url,owner:owner,scope:"charge-"+initial.s("id"),store:model.drafts)
    if let draft, draft.id != selected.id { _ = try? model.drafts.clear(draft) }
    draft=selected;uploadedId=nil
   }
   guard let draft,let file=draft.files.first else{throw ClientError.notReady("请选择付款凭证")}
   let attachment:String
   if let uploadedId {attachment=uploadedId}
   else {
    let result=try await model.assets.upload(file:file,url:model.drafts.fileURL(file,draft:draft),
     scope:"/social/conversations/"+router.groupID+"/attachments",owner:owner){_ in}
    attachment=result.s("attachmentId");uploadedId=attachment
   }
   guard model.member?.memberId==owner else{throw ClientError.sessionChanged}
   row=try await model.read(base+"/charges/"+initial.s("id")+"/receipt",method:"POST",
    body:JSON.body(["clientRequestId":file.id,"receiptAttachmentId":attachment]))
   _=try? model.drafts.clear(draft);self.draft=nil;uploadedId=nil
  }catch{self.error=error.localizedDescription}
 }
 private func decide(_ value:String)async {
  defer {progress="";action.finish()}
  do {
   let b=JSON.body(["decision":value]);let path=base+"/receipts/"+r.s("id")+"/decision"
   row=try await model.read(path,method:"POST",body:b.adding(["clientRequestId":.string(request.key(for:path+b.fingerprint))]))
  }catch{self.error=error.localizedDescription}
 }
}

struct FinanceExpenseDetail:View {
 @EnvironmentObject var model:AppModel
 @EnvironmentObject var router:ParityRouter
 let initial:JSON
 @State private var current:JSON = .null
 @State private var error=""
 var body:some View {
  OaPage(title:"支出详情",actions:{EmptyView()}){ScrollView{VStack{FinanceExpenseCard(initial:current == .null ? initial:current);OaError(error:error)}.padding(16)}}
   .task{repeat{do{let f=try await model.read("/social/conversations/"+router.groupID+"/finance");current=(f["expenses"].rows ?? []).first{$0.s("id")==initial.s("id")} ?? initial;error="";try await Task.sleep(nanoseconds:8_000_000_000)}catch is CancellationError{return}catch{self.error=error.localizedDescription;return}}while !Task.isCancelled}
 }
}

struct FinanceExpenseCard:View {
 @EnvironmentObject var model:AppModel
 let initial:JSON
 @State private var updated:JSON = .null
 @State private var action=FinanceActionState()
 private var busy:Bool {action.submitting}
 @State private var decision=""
 @State private var error=""
 @State private var request=RequestIdentity()
 private var r:JSON {initial.s("status") != "pending" ? initial:(updated == .null ? initial:updated)}
 var body:some View {
  VStack(alignment:.leading,spacing:8){
   Text(r.s("content")+" · "+financeMoney(r["amountCents"])).font(.system(size:17,weight:.semibold))
   Text(r.s("date")+" · 申请人 "+r.s("name")).font(.system(size:14))
   Text(r.s("status")=="pending" ? "申请中 · 待"+r.s("approverName")+"审批":financeStatus(r.s("status"))).font(.system(size:14)).foregroundStyle(Oa.blue)
   if busy || r.yes("canDecide") {FinanceDecisionControls(submitting:busy,onApprove:{decision="approved"},onReject:{decision="rejected"})}
   OaError(error:error)
  }.alert(decision=="approved" ? "批准支出？":"驳回支出？",isPresented:Binding(get:{!decision.isEmpty},set:{if !$0{decision=""}})){
   let selected=decision
   Button("取消",role:.cancel){}
   Button("确认"){if action.begin(){decision="";error="";Task{await decide(selected)}}}
  }message:{Text(r.s("content")+" "+financeMoney(r["amountCents"]))}
 }
 private func decide(_ value:String)async{defer{action.finish()};do{let b=JSON.body(["decision":value]);let path="/social/conversations/"+r.s("conversationId")+"/finance/expenses/"+r.s("id")+"/decision";updated=try await model.read(path,method:"POST",body:b.adding(["clientRequestId":.string(request.key(for:path+b.fingerprint))]));decision=""}catch{self.error=error.localizedDescription}}
}
struct FinanceDecisionControls:View {
 let submitting:Bool
 var approveLabel="批准"
 var rejectLabel="驳回"
 let onApprove:()->Void
 let onReject:()->Void
 var body:some View {
  if submitting {Text("提交中…").font(.system(size:16)).foregroundStyle(.gray).frame(minHeight:44).accessibilityAddTraits(.updatesFrequently)}
  else {HStack {Button(approveLabel,action:onApprove);Button(rejectLabel,action:onReject)}.frame(minHeight:44)}
 }
}
private func decodeFinanceReceipt(_ url: URL) async -> UIImage? {
 await Task.detached(priority: .userInitiated) {
  let options = [kCGImageSourceCreateThumbnailFromImageAlways: true,
                 kCGImageSourceCreateThumbnailWithTransform: true,
                 kCGImageSourceThumbnailMaxPixelSize: 1200] as CFDictionary
  guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
        let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options) else { return nil as UIImage? }
  return UIImage(cgImage: image)
 }.value
}

struct FinanceArchivedReceipt: View {
 @EnvironmentObject var model: AppModel
 @EnvironmentObject var router: ParityRouter
 let asset: JSON
 @State private var image: UIImage?
 @State private var failed = false
 @State private var attempt = 0

 var body: some View {
  VStack(spacing: 4) {
   if let image {
    Button(action: openOriginal) {
     Image(uiImage: image).resizable().scaledToFit().frame(maxHeight: 260).frame(maxWidth: .infinity)
    }.buttonStyle(.plain).accessibilityLabel("放大付款凭证")
   } else if failed {
    Text("预览加载失败，可查看原图").font(.system(size: 14)).foregroundStyle(Oa.sub)
    Button("重试预览") { attempt += 1 }.frame(minHeight: 44)
   } else {
    ProgressView("正在加载付款凭证…")
   }
   Button("查看原图", action: openOriginal).frame(minHeight: 44)
  }.frame(maxWidth: .infinity, alignment: .center)
   .task(id: asset.fingerprint + "-" + (model.member?.memberId ?? "") + "-" + String(attempt)) {
    image = nil
    failed = false
    guard let owner = model.member?.memberId else { failed = true; return }
    do {
     let path = try assetPath(asset, scope: "chat")
     let url = try await model.assets.download(asset: asset, path: path, owner: owner, preview: asset.yes("previewAvailable"))
     defer { try? FileManager.default.removeItem(at: url.deletingLastPathComponent()) }
     let decoded = await decodeFinanceReceipt(url)
     try Task.checkCancellation()
     image = decoded
     failed = decoded == nil
    } catch is CancellationError {} catch {
     if !Task.isCancelled { failed = true }
    }
   }
 }

 private func openOriginal() {
  router.push(.media, "", "付款凭证原图", asset.adding(["_scope": .string("chat")]).fingerprint)
 }
}

struct FinanceReceiptPreview:View {
 let url:URL
 @State private var image:UIImage?
 @State private var failed=false
 var body:some View {
  Group {
   if let image {Image(uiImage:image).resizable().scaledToFit().frame(maxHeight:260).accessibilityLabel("凭证照片预览")}
   else if failed {Text("照片预览暂不可用，请重新选择").foregroundStyle(Oa.amber)}
   else {ProgressView("正在读取照片…")}
  }.frame(maxWidth:.infinity,alignment:.center).task(id:url){
   image=nil;failed=false
   let decoded=await decodeFinanceReceipt(url)
   guard !Task.isCancelled else{return}
   image=decoded;failed=decoded==nil
  }
 }
}

#endif
