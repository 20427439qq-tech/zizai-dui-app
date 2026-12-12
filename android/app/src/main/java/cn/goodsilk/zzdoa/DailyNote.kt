package cn.goodsilk.zzdoa

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

internal data class DailyPriority(val what:String="",val why:String="",val done:Boolean=false)
internal data class DailyNote(
 val priorities:List<DailyPriority> = List(3){DailyPriority()},
 val result:String="",val learning:String="",val nextStep:String="",val notes:String="",
) {
 fun validationError():String?=when {
  priorities.size>3->"每日最多记录三件重点"
  priorities.any{it.what.length>300||it.why.length>300}->"每件重点及原因最多300字"
  result.length>2000||learning.length>2000||notes.length>2000->"总结及随手记每栏最多2000字"
  nextStep.length>500->"明天第一步最多500字"
  else->null
 }
 fun hasSubmissionContent()=priorities.any{it.what.isNotBlank()}||result.isNotBlank()||learning.isNotBlank()
 fun snapshotText(date:String,name:String,studentNo:String):String = buildString {
  appendLine("日日新 · 工作计划与总结");appendLine("作业日期：$date");appendLine("姓名：$name    学号：$studentNo")
  appendLine();appendLine("今日重点")
  priorities.filter{it.what.isNotBlank()}.forEachIndexed{i,p->appendLine("${i+1}. ${p.what}${if(p.done)"（本人记录：已完成）"else ""}");if(p.why.isNotBlank())appendLine("为什么：${p.why}")}
  if(priorities.none{it.what.isNotBlank()})appendLine("未填写")
  appendLine();appendLine("今日总结 · 做成了什么、哪些没完成")
  appendLine(result.ifBlank{"未填写"});appendLine();appendLine("新发现 · 卡点与不再尝试的办法")
  appendLine(learning.ifBlank{"未填写"});appendLine();appendLine("明天第一步")
  appendLine(nextStep.ifBlank{"未填写"})
 }
 fun json()=JSONObject().put("priorities",JSONArray(priorities.map{JSONObject().put("what",it.what).put("why",it.why).put("done",it.done)}))
  .put("result",result).put("learning",learning).put("nextStep",nextStep).put("notes",notes)
 companion object {
  fun parse(o:JSONObject):DailyNote=DailyNote(jsonRows(o.optJSONArray("priorities")).map{DailyPriority(it.getString("what"),it.getString("why"),it.getBoolean("done"))},o.getString("result"),o.getString("learning"),o.getString("nextStep"),o.getString("notes")).also{require(it.validationError()==null){it.validationError().orEmpty()}}
 }
}
internal data class DailyNoteDraft(val note:DailyNote,val revision:Int=0,val dirty:Boolean=true,val sequence:Long=0)
internal class DailyNoteStore(context:Context,private val owner:String,private val date:String) {
 init{require(owner.isNotBlank());LocalDate.parse(date)}
 private val directory=File(context.filesDir,"daily-notes/"+digest(owner.toByteArray())).apply{mkdirs()}
 private val file=AtomicFile(File(directory,"$date.json"))
 @Synchronized fun load():DailyNoteDraft? {
  if(!file.baseFile.exists()&&!File(file.baseFile.path+".bak").exists())return null
  val o=JSONObject(file.openRead().use{it.bufferedReader().readText()})
  check(o.getString("owner")==owner&&o.getString("date")==date){"记录身份不一致"}
  return DailyNoteDraft(DailyNote.parse(o.getJSONObject("content")),o.getInt("revision"),o.getBoolean("dirty"),o.optLong("sequence"))
 }
 @Synchronized fun save(value:DailyNoteDraft) {
  require(value.note.validationError()==null)
  val previous=load();if(previous!=null&&previous.sequence>value.sequence)return
  val o=JSONObject().put("owner",owner).put("date",date).put("revision",value.revision).put("dirty",value.dirty).put("sequence",value.sequence).put("content",value.note.json())
  val output=file.startWrite()
  try{output.write(o.toString().toByteArray(Charsets.UTF_8));file.finishWrite(output)}catch(e:Exception){file.failWrite(output);throw e}
 }
}
