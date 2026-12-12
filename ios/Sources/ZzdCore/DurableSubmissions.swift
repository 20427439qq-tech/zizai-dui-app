import Foundation
public enum HomeworkUploadPhase: String, Codable, Sendable {
 case uploading, awaitingArchive, failed, paused
 public var label: String {
  switch self {
  case .uploading: return "上传中"
  case .awaitingArchive: return "已上传、待归档"
  case .failed: return "上传失败"
  case .paused: return "上传已暂停"
  }
 }
}

private struct PendingUpload:Codable {
 var draft:UploadDraft
 var status:String
 var stage:String
 var phase:HomeworkUploadPhase? = nil
}
/// A task outlives any page. The manifest reconstitutes unfinished submissions after relaunch.
public actor DurableSubmissions {
 private let api:APIClient,store:DraftStore
 private let prepare: @Sendable (UploadDraft) async throws -> UploadDraft
 private let notify:@Sendable(UploadDraft,String)->Void
 private var generations:[String:UUID]=[:]
 private var jobs:[String:Task<Void,Never>]=[:]
 public init(api:APIClient,store:DraftStore,prepare:@escaping @Sendable(UploadDraft) async throws -> UploadDraft = { $0 },notify:@escaping @Sendable(UploadDraft,String)->Void={_,_ in}){self.api=api;self.store=store;self.prepare=prepare;self.notify=notify}
 private var root:URL{store.root.appendingPathComponent("_pending",isDirectory:true)}
 private func path(_ id:String)throws->URL{root.appendingPathComponent(try safeID(id)+".json")}
 private func save(_ row:PendingUpload)throws{try FileManager.default.createDirectory(at:root,withIntermediateDirectories:true,attributes:[.posixPermissions:0o700]);let url=try path(row.draft.id);try JSONEncoder().encode(row).write(to:url,options:.atomic)
  #if os(iOS)
  try FileManager.default.setAttributes([.protectionKey:FileProtectionType.completeUntilFirstUserAuthentication],ofItemAtPath:url.path)
  #endif
 }
 private func pending(_ id:String)->PendingUpload? {
  guard let url=try? path(id),let data=try? Data(contentsOf:url) else{return nil}
  return try? JSONDecoder().decode(PendingUpload.self,from:data)
 }
 private func report(_ draft:UploadDraft,_ stage:String,_ status:String="running",phase:HomeworkUploadPhase?=nil,token:UUID){
  guard generations[draft.id]==token else{return}
  let phase=phase ?? pending(draft.id)?.phase
  try? save(PendingUpload(draft:draft,status:status,stage:stage,phase:phase))
  notify(draft,stage)
 }
 public func checkinPhases(for drafts:[UploadDraft])->[String:HomeworkUploadPhase] {
  var result:[String:HomeworkUploadPhase]=[:]
  for draft in drafts where !draft.archived && !draft.files.isEmpty {
   guard let row=pending(draft.id),row.draft.id==draft.id,row.draft.owner==draft.owner,
         row.draft.date==draft.date,row.draft.type==draft.type else{continue}
   switch row.status {
   case "queued","running","waiting": result[draft.id]=row.phase ?? .uploading
   case "failed": result[draft.id] = .failed
   case "paused": result[draft.id] = .paused
   default: break
   }
  }
  return result
 }
 public func enqueue(_ draft:UploadDraft)throws{if jobs[draft.id] != nil{return};try save(PendingUpload(draft:draft,status:"queued",stage:"已加入后台上传，可切换页面或锁屏"));notify(draft,"已加入后台上传，可切换页面或锁屏");let token=UUID();generations[draft.id]=token;jobs[draft.id]=Task{await self.run(draft,token:token)}}
 public func resume(owner:String){for url in (try? FileManager.default.contentsOfDirectory(at:root,includingPropertiesForKeys:nil)) ?? []{guard let data=try? Data(contentsOf:url),let row=try? JSONDecoder().decode(PendingUpload.self,from:data),row.draft.owner==owner,["queued","running","waiting"].contains(row.status)else{continue};try? enqueue(row.draft)}}
 public func isActive(_ id:String)->Bool{jobs[id] != nil}
 public func waitForCompletion(_ id:String)async{await jobs[id]?.value}
 public func cancelAll(){generations.removeAll();for task in jobs.values{task.cancel()};jobs.removeAll()
  for url in (try? FileManager.default.contentsOfDirectory(at:root,includingPropertiesForKeys:nil)) ?? []{if let data=try? Data(contentsOf:url),var row=try? JSONDecoder().decode(PendingUpload.self,from:data),["queued","running","waiting"].contains(row.status){row.status="paused";try? save(row)}}
  #if os(iOS)
  BackgroundUploads.shared.cancelAll()
  #endif
 }
 private func run(_ original:UploadDraft,token:UUID)async{
  defer{if generations[original.id]==token{jobs.removeValue(forKey:original.id);generations.removeValue(forKey:original.id)}}
  for attempt in 0..<8 {
   do {
    try Task.checkCancellation();_ = try await api.context(for:original.owner)
    let saved = try store.loadOrCreate(owner:original.owner,date:original.date,type:original.type)
    guard saved.id == original.id else { throw CancellationError() }
    let ready = saved.archived ? saved : try await prepare(saved)
    let confirmed = ready.archived ? ready : try await SubmissionService(api:api,store:store).submit(
     ready, onAllFilesReceived: {
      await self.report(ready,"已上传、待归档",phase:.awaitingArchive,token:token)
     }, stage: { value in
      await self.report(ready,value,token:token)
     })
    try Task.checkCancellation();let context=try await api.context(for:original.owner)
    if let id=confirmed.submissionId{_ = try? await api.request("/mobile/submissions/\(try safeID(id))/sync-group",method:"POST",body:.object([:]),session:context)}
    report(confirmed,"作业已归档，可查看转写和文字整理进度","done",token:token);return
   }catch is CancellationError {report(original,"上传已暂停，已传分片保留","paused",token:token);return}
   catch{if Task.isCancelled{report(original,"上传已暂停，已传分片保留","paused",token:token);return};let retry=(error as? URLError) != nil || (((error as? APIError)?.status ?? 0)>=500 || [408,429].contains((error as? APIError)?.status ?? 0))
    if retry && attempt<7 {report(original,"网络暂不可用，恢复后继续上传","waiting",token:token);do{try await Task.sleep(nanoseconds:UInt64(min(60,2<<attempt))*1_000_000_000)}catch{report(original,"上传已暂停，已传分片保留","paused",token:token);return}}
    else{report(original,error.localizedDescription,"failed",token:token);return}
   }
  }
 }
}
