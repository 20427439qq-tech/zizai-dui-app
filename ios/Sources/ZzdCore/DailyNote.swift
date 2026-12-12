import Foundation
import CryptoKit

public struct DailyPriority:Codable,Equatable,Sendable {
 public var what:String,why:String,done:Bool
 public init(what:String="",why:String="",done:Bool=false){self.what=what;self.why=why;self.done=done}
}
public struct DailyNote:Codable,Equatable,Sendable {
 public var priorities:[DailyPriority],result:String,learning:String,nextStep:String,notes:String
 public init(priorities:[DailyPriority]=Array(repeating:DailyPriority(),count:3),result:String="",learning:String="",nextStep:String="",notes:String="") {
  self.priorities=priorities;self.result=result;self.learning=learning;self.nextStep=nextStep;self.notes=notes
 }
 public func validate() throws {
  guard priorities.count<=3 else{throw ClientError.notReady("每日最多记录三件重点")}
  let fields=priorities.flatMap{[($0.what,300),($0.why,300)]}+[(result,2000),(learning,2000),(nextStep,500),(notes,2000)]
  for (text,limit) in fields {
   guard text.utf16.count<=limit,!text.unicodeScalars.contains(where:{$0.value<32 && ![9,10,13].contains($0.value)})else{throw ClientError.notReady("文字格式不正确或超过\(limit)字上限")}
  }
 }
 public var hasSubmissionContent:Bool{(priorities.map(\.what)+[result,learning]).contains{!$0.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty}}
 public func snapshotText(date:String,name:String,studentNo:String)->String {
  var lines=["日日新 · 工作计划与总结","作业日期：\(date)","姓名：\(name)    学号：\(studentNo)","","今日重点"]
  let chosen=priorities.filter{!$0.what.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty}
  for (i,p) in chosen.enumerated(){lines.append("\(i+1). \(p.what)"+(p.done ? "（本人记录：已完成）" : ""));if !p.why.isEmpty{lines.append("为什么："+p.why)}}
  if chosen.isEmpty{lines.append("未填写")}
  for (title,value) in [("今日总结 · 做成了什么、哪些没完成",result),("新发现 · 卡点与不再尝试的办法",learning),("明天第一步",nextStep)]{lines += ["",title,value.isEmpty ? "未填写" : value]}
  return lines.joined(separator:"\n")+"\n"
 }
 public func json() throws ->JSON{try validate();return try JSONDecoder().decode(JSON.self,from:JSONEncoder().encode(self))}
}
public enum DailyNoteMerge {
 public enum Decision:Equatable{case local,cloud,conflict}
 public static func decide(local:DailyNote,dirty:Bool,revision:Int,cloud:DailyNote,cloudRevision:Int)->Decision {
  if !dirty || local==cloud{return .cloud};return revision==cloudRevision ? .local : .conflict
 }
}
public struct DailyNoteRecord:Codable,Sendable {
 public var owner:String,date:String,note:DailyNote,revision:Int,dirty:Bool,sequence:Int64
 public init(owner:String,date:String,note:DailyNote,revision:Int,dirty:Bool,sequence:Int64){self.owner=owner;self.date=date;self.note=note;self.revision=revision;self.dirty=dirty;self.sequence=sequence}
}
public final class DailyNoteStore: @unchecked Sendable {
 private let root:URL,lock=NSRecursiveLock()
 public init(root:URL?=nil){self.root=root ?? FileManager.default.urls(for:.applicationSupportDirectory,in:.userDomainMask)[0].appendingPathComponent("ZizaiDui/DailyNotes")}
 private func path(owner:String,date:String)throws->URL {
  guard !owner.isEmpty,ParityContract.validDate(date)else{throw ClientError.invalidPath}
  let key=SHA256.hash(data:Data(owner.utf8)).map{String(format:"%02x",$0)}.joined()
  return root.appendingPathComponent(key).appendingPathComponent(date+".json")
 }
 public func load(owner:String,date:String)throws->DailyNoteRecord? {
  lock.lock();defer{lock.unlock()};let file=try path(owner:owner,date:date)
  guard FileManager.default.fileExists(atPath:file.path)else{return nil}
  let value=try JSONDecoder().decode(DailyNoteRecord.self,from:Data(contentsOf:file))
  guard value.owner==owner,value.date==date else{throw ClientError.sessionChanged};try value.note.validate();return value
 }
 public func save(_ record:DailyNoteRecord)throws {
  lock.lock();defer{lock.unlock()};try record.note.validate()
  if let old=try load(owner:record.owner,date:record.date),old.sequence>record.sequence{return}
  let file=try path(owner:record.owner,date:record.date);var folder=file.deletingLastPathComponent()
  try FileManager.default.createDirectory(at:folder,withIntermediateDirectories:true,attributes:[.posixPermissions:0o700])
  var flags=URLResourceValues();flags.isExcludedFromBackup=true;try folder.setResourceValues(flags)
  #if os(iOS)
  let options:Data.WritingOptions=[.atomic,.completeFileProtection]
  #else
  let options:Data.WritingOptions=[.atomic]
  #endif
  try JSONEncoder().encode(record).write(to:file,options:options)
  try FileManager.default.setAttributes([.posixPermissions:0o600],ofItemAtPath:file.path)
 }
}
