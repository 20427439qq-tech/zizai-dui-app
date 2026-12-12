package cn.goodsilk.zzdoa

import java.time.*
import java.time.format.DateTimeFormatter

object Rules {
 val zone:ZoneId=ZoneId.of("Asia/Shanghai")
 val types=linkedMapOf("work_plan" to "工作计划","steps" to "一万步","scripture_copy" to "练字","video_diary" to "视频日记","chant_audio" to "诵读录音","written_assignment" to "笔头作业","company_philosophy" to "企业哲学迭代")
 fun today(clock:Clock=Clock.systemUTC()):LocalDate=LocalDate.now(clock.withZone(zone))
 fun scheduled(date:LocalDate):List<String> = types.keys.take(5)+when(date.dayOfWeek){DayOfWeek.WEDNESDAY,DayOfWeek.SATURDAY->listOf("written_assignment");DayOfWeek.SUNDAY->listOf("company_philosophy");else->emptyList()}
 fun range(preset:String,today:LocalDate):Pair<LocalDate,LocalDate> {
  val end=if(preset=="yesterday")today.minusDays(1) else today
  val start=when(preset){"today","yesterday"->end;"7"->end.minusDays(6);"90"->end.minusDays(89);"year"->today.withDayOfYear(1);"all"->LocalDate.of(1,1,1);else->end.minusDays(29)}
  return start to end
 }
 fun hint(type:String)=when(type){"work_plan"->"上传手写工作计划照片";"steps"->"上传运动步数截图";"scripture_copy"->"每天一页，纸上写日期、姓名、学号";"video_diary"->"记录今天工作与生活，注明日期和时间";"chant_audio"->"文件名建议：学号＋主题＋日期";"written_assignment"->"周三、周六各一篇，DOC / DOCX";else->"每周日迭代，学号＋内容＋日期，DOC / DOCX"}
 fun validRange(start:String,end:String):Boolean=runCatching {val s=LocalDate.parse(start);val e=LocalDate.parse(end);s.year in 1..9999&&e.year in 1..9999&&!s.isAfter(e)}.getOrDefault(false)
 fun displayTime(iso:String?):String=runCatching {if(iso.isNullOrBlank())"待确认" else DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(zone).format(Instant.parse(iso))}.getOrDefault("待确认")
 fun bytes(n:Long)=when{n>=1048576->"%.2f MB".format(n/1048576.0);n>=1024->"%.1f KB".format(n/1024.0);else->"$n 字节"}
}
data class Member(val id:String,val studentNo:String,val name:String,val isTest:Boolean,val isSuperadmin:Boolean=false,val canManagePasswords:Boolean=false,val passwordChangeRequired:Boolean=false)
data class Catalog(val members:List<Member>,val types:Map<String,String>,val today:LocalDate)
data class Asset(val id:String,val name:String,val mime:String,val bytes:Long,val sha256:String,val kind:String,val status:String,val uploadedAt:String?,val width:Int=0,val height:Int=0,val durationMillis:Long=0,val previewAvailable:Boolean=false,val sourceBytes:Long=0,val compressionStatus:String="",val sourceDurationLabel:String="",val previewSha256:String="")
data class Assignment(val id:String,val memberId:String,val name:String,val studentNo:String,val date:String,val type:String,val title:String,val submittedAt:String?,val timeliness:String?,val isTest:Boolean,val attachmentCount:Int,val assets:List<Asset> = emptyList(),val processing:List<ProcessingItem> = emptyList())
data class ProcessingItem(val sourceName:String,val label:String,val status:String,val errorCode:String?,val text:String?,val engine:String?,val observedName:String?,val observedNumber:String?,val observedDate:String?,val sourceAttachmentId:String?=null,val editedText:String?=null,val editionStatus:String?=null,val editionUncertain:List<String> = emptyList(),val errorMessage:String?=null,val segments:List<TranscriptSegment> = emptyList(),val fields:org.json.JSONObject?=null)
data class ArchivePage(val items:List<Assignment>,val total:Int,val page:Int,val pageSize:Int,val start:String,val end:String,val serverTime:String)
data class ArchiveFilter(val start:String,val end:String,val memberId:String="",val type:String="",val page:Int=1,val pageSize:Int=20,val query:String="")
data class UploadDraft(val id:String,val memberId:String,val date:String,val type:String,val title:String,val files:List<DraftFile>,val archivedSubmissionId:String?=null,val stepProofId:String?=null)
data class DraftFile(val id:String,val name:String,val mime:String,val bytes:Long,val sha256:String,val path:String)
data class Capabilities(val upload:Boolean=false,val tasks:Boolean=false,val messages:Boolean=false,val ledger:Boolean=false,val directory:Boolean=false,val activities:Boolean=false,val assignmentGroupId:String="",val resumableUpload:Boolean=false)
class ApiFailure(val status:Int,val code:String,override val message:String):Exception(message)

interface SubmissionGateway { suspend fun submit(draft:UploadDraft,progress:(Long,Long)->Unit):String }
/** The mobile session endpoint must exist before any upload. Never use a server Bearer key in this client. */
class PendingSubmissionGateway:SubmissionGateway { override suspend fun submit(draft:UploadDraft,progress:(Long,Long)->Unit):String { throw ApiFailure(501,"MOBILE_UPLOAD_NOT_CONNECTED","作业已保留为本地草稿。上传接口及 OSS 接通后，才能正式提交。") } }
interface GroupGateway { suspend fun messages():List<String>; suspend fun send(text:String):String }
interface LedgerGateway { suspend fun balance():Long?; suspend fun submitReceipt(receivableIds:List<String>,receipt:DraftFile):String }
