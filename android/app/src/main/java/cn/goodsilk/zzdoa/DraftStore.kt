package cn.goodsilk.zzdoa

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import org.json.*
import java.io.*
import java.security.MessageDigest
import java.util.UUID

class DraftStore(private val context:Context) {
 private fun root(memberId:String)=File(context.filesDir,"drafts/"+digest(memberId.toByteArray())).apply{mkdirs()}
 @Synchronized fun list(memberId:String):List<UploadDraft> = root(memberId).listFiles{f->f.extension=="json"}.orEmpty().map { f->
  val o=JSONObject(AtomicFile(f).openRead().use{it.bufferedReader().readText()})
  require(o.getString("memberId")==memberId){"草稿身份不一致"}
  val a=o.getJSONArray("files")
  UploadDraft(o.getString("id"),memberId,o.getString("date"),o.getString("type"),o.getString("title"),(0 until a.length()).map{i->val x=a.getJSONObject(i);val local=File(root(memberId),x.getString("id")+".bin");require(local.isFile&&local.length()==x.getLong("bytes")){"本地草稿文件不完整"};DraftFile(x.getString("id"),x.getString("name"),x.getString("mime"),x.getLong("bytes"),x.getString("sha256"),local.absolutePath)},o.optString("archivedSubmissionId").takeIf{it.isNotBlank()},o.optString("stepProofId").takeIf{!o.isNull("stepProofId")})
 }.sortedByDescending{it.date}
 fun forTask(memberId:String,date:String,type:String)=list(memberId).firstOrNull{it.date==date&&it.type==type}
 @Synchronized internal fun noteSnapshot(memberId:String,date:String,snapshotId:String,pages:List<File>):UploadDraft {
  require(pages.isNotEmpty()&&pages.size<=20&&Rules.validRange(date,date))
  val existing=forTask(memberId,date,"work_plan")
  if(existing?.id==snapshotId)return existing
  check(existing==null){"工作计划还有已有提交或本机素材，请先在打卡页查看、撤回或处理上传"}
  val copied=mutableListOf<DraftFile>()
  try {
   for(source in pages){
    val id=UUID.randomUUID().toString();val dest=File(root(memberId),"$id.bin")
    source.copyTo(dest);val bytes=dest.length();check(bytes in 1..HOMEWORK_MAX_BYTES)
    copied.add(DraftFile(id,source.name,"image/jpeg",bytes,digest(dest.readBytes()),dest.absolutePath))
   }
   return UploadDraft(snapshotId,memberId,date,"work_plan","日日新 · 工作计划",copied).also(::save)
  }catch(e:Exception){copied.forEach{File(it.path).delete()};throw e}
 }
 @Synchronized fun attach(memberId:String,date:String,type:String,uri:Uri,title:String=Rules.types[type].orEmpty()):UploadDraft {
  require(type in Rules.types && Rules.validRange(date,date))
  val existing=forTask(memberId,date,type)
  val limit=if(type=="steps")5 else 20
  require((existing?.files?.size?:0)<limit){"一次最多选择 $limit 份附件"}
  var name=uri.lastPathSegment?.substringAfterLast('/') ?: "作业附件"
  if(uri.scheme=="content")context.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())name=it.getString(0)?:name}
  name=name.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[\\p{Cntrl}]"),"_").take(200)
  val ext=name.substringAfterLast('.').lowercase()
  val mime=when(ext){"jpg","jpeg"->"image/jpeg";"png"->"image/png";"webp"->"image/webp";"heic"->"image/heic";"m4a"->"audio/mp4";"mp3"->"audio/mpeg";"wav"->"audio/wav";"mp4"->"video/mp4";"mov"->"video/quicktime";"doc"->"application/msword";"docx"->"application/vnd.openxmlformats-officedocument.wordprocessingml.document";"pdf"->"application/pdf";"txt"->"text/plain";else->throw IllegalArgumentException("暂不支持该附件格式，请选择照片、音视频或文档")}
  val id=UUID.randomUUID().toString();val file=File(root(memberId),"$id.bin");val hash=MessageDigest.getInstance("SHA-256");var bytes=0L
  val compressible=type in Rules.types && (mime.startsWith("video/")||mime.startsWith("audio/")||mime.startsWith("image/"))
  try {
   context.contentResolver.openInputStream(uri)?.use{source->file.outputStream().use{sink->val buffer=ByteArray(65536);while(true){val n=source.read(buffer);if(n<0)break;bytes+=n;require(compressible||bytes<=HOMEWORK_MAX_BYTES){"单份附件不能超过512 MiB"};hash.update(buffer,0,n);sink.write(buffer,0,n)}}}?:throw IOException("无法读取所选文件")
   require(bytes>0){"不能保存空附件"}
   val draft=UploadDraft(existing?.id?:UUID.randomUUID().toString(),memberId,date,type,title,existing?.files.orEmpty()+DraftFile(id,name,mime,bytes,hash.digest().hex(),file.absolutePath),stepProofId=existing?.stepProofId)
   save(draft);return draft
  }catch(e:Exception){file.delete();throw e}
 }
 private fun save(d:UploadDraft) {
  val o=JSONObject().put("id",d.id).put("memberId",d.memberId).put("date",d.date).put("type",d.type).put("title",d.title).put("files",JSONArray(d.files.map{JSONObject().put("id",it.id).put("name",it.name).put("mime",it.mime).put("bytes",it.bytes).put("sha256",it.sha256)}))
  d.archivedSubmissionId?.let{o.put("archivedSubmissionId",it)}
  d.stepProofId?.let{o.put("stepProofId",it)}
  val atomic=AtomicFile(File(root(d.memberId),d.id+".json"));val out=atomic.startWrite()
  try {out.write(o.toString().toByteArray());atomic.finishWrite(out)}catch(e:Exception){atomic.failWrite(out);throw e}
 }
 @Synchronized fun markArchived(d:UploadDraft,id:String):UploadDraft {
  require(id.matches(Regex("[a-f0-9-]{1,100}")))
  return d.copy(archivedSubmissionId=id).also(::save)
 }
 @Synchronized fun selectStepProof(d:UploadDraft,id:String):UploadDraft {
  val current=forTask(d.memberId,d.date,"steps")
  require(current==d && d.type=="steps" && d.archivedSubmissionId==null && d.files.size in 1..5)
  require(d.files.all{it.mime.startsWith("image/")} && (id.isEmpty() || d.files.any{it.id==id}))
  return d.copy(stepProofId=id).also(::save)
 }
 @Synchronized fun discard(d:UploadDraft) {
  // Delete the manifest first: a crash may leave an unreferenced file, never a successful record with missing bytes.
  AtomicFile(File(root(d.memberId),d.id+".json")).delete()
  d.files.forEach{removePreparedMedia(context,it);File(root(d.memberId),it.id+".bin").delete()}
 }
}
