import Foundation
public enum ResumableTransfer {
 public static func upload(api:APIClient,path:String,file:URL,context:SessionContext,onReceived:@Sendable () async -> Void={},stage:@escaping @Sendable(String) async -> Void={_ in})async throws {
  let plan=try await api.request(path,method:"POST",body:.object([:]),session:context)
  if plan.s("status")=="archived" {return}
  guard let size=plan["partSize"].int,(1...4_194_304).contains(size),let missing=plan["missingParts"].rows else{throw ClientError.invalidResponse}
  let total=try file.resourceValues(forKeys:[.fileSizeKey]).fileSize ?? 0
  guard (1...536_870_912).contains(total) else{throw ClientError.invalidResponse}
  let indices=try missing.map{value->Int in guard let n=value.int,n>=0,n<(total+size-1)/size else{throw ClientError.invalidResponse};return n}
  guard Set(indices).count==indices.count else{throw ClientError.invalidResponse}
  // Stable files are retained until verified completion so the OS can read them after suspension.
  let folder=file.deletingLastPathComponent().appendingPathComponent("parts-"+file.lastPathComponent,isDirectory:true)
  try FileManager.default.createDirectory(at:folder,withIntermediateDirectories:true,attributes:[.posixPermissions:0o700])
  let input=try FileHandle(forReadingFrom:file);defer{try? input.close()}
  var chunks:[(Int,URL,String)]=[]
  for index in indices {
   try Task.checkCancellation();try await api.requireContext(context)
   try input.seek(toOffset:UInt64(index*size));let count=min(size,total-index*size)
   guard let data=try input.read(upToCount:count),data.count==count else{throw ClientError.archiveUnverified}
   let target=folder.appendingPathComponent("\(index).part")
   // A reattached background URLSession may still be reading the prior file. Reuse identical bytes.
   if !FileManager.default.fileExists(atPath:target.path){try data.write(to:target,options:.atomic)}
   guard try Data(contentsOf:target)==data else{throw ClientError.archiveUnverified}
   #if os(iOS)
   try FileManager.default.setAttributes([.protectionKey:FileProtectionType.completeUntilFirstUserAuthentication],ofItemAtPath:target.path)
   #endif
   chunks.append((index,target,try DraftStore.hash(target)))
  }
  await stage("正在后台上传，已传分片会保留 · 可切换页面或锁屏")
  // Enqueue all missing parts. Background URLSession owns the transfers even if the UI disappears.
  try await withThrowingTaskGroup(of:Void.self){group in
   for(index,url,sha)in chunks {group.addTask{_ = try await api.request(path+"/parts/\(index)/"+sha,method:"PUT",file:url,session:context)}}
   try await group.waitForAll()
  }
  await onReceived()
  await stage("附件已上传，服务器正在处理和归档")
  for _ in 0..<600 {
   try Task.checkCancellation();try await api.requireContext(context)
   let state=try await api.request(path,session:context)
   if state.s("status")=="archived" {try? FileManager.default.removeItem(at:folder);return}
   if state.s("status")=="failed" {throw ClientError.notReady("文件已收妥，服务器处理失败，可重试归档")}
   try await Task.sleep(nanoseconds:2_000_000_000)
  }
  throw ClientError.notReady("服务器尚在处理，已传文件保留，稍后可继续确认")
 }
}
