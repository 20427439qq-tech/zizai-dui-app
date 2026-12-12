package cn.goodsilk.zzdoa

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.core.content.FileProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ChatSubmitAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private var api:ArchiveApi?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(android.os.Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun find(t:String)=nodes().lastOrNull{it.text?.toString()==t||it.contentDescription?.toString()==t}
 private fun await(t:String):AccessibilityNodeInfo{repeat(180){find(t)?.let{return it};SystemClock.sleep(100)};proof("failure");throw AssertionError("Missing $t")}
 private fun tap(t:String){var n:AccessibilityNodeInfo?=await(t);while(n!=null){if(n.isClickable&&n.isEnabled&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){SystemClock.sleep(200);return};n=n.parent};throw AssertionError("Not clickable $t")}
 private fun proof(name:String){val f=File(c.getExternalFilesDir(null),"chat-submit-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 private fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap{views(v.getChildAt(it))}else emptyList()
 private fun pickDate(value:String){tap("作业日期");val d=LocalDate.parse(value);instrumentation.runOnMainSync{val all=android.view.inspector.WindowInspector.getGlobalWindowViews().flatMap(::views);val picker=all.filterIsInstance<android.widget.DatePicker>().last();picker.updateDate(d.year,d.monthValue-1,d.dayOfMonth);check(all.last{it.id==android.R.id.button1}.performClick())};await(value)}
 private fun start():Triple<ArchiveApi,Member,Capabilities>{val f=File(c.getExternalFilesDir(null),"qa-chat-submit.json");val cfg=JSONObject(f.readText());f.delete();val client=ArchiveApi(c);api=client;val me=runBlocking{client.login(cfg.getString("name"),cfg.getString("password"))};assertTrue(me.isTest);val caps=runBlocking{client.capabilities()};assertEquals(cfg.getString("groupId"),caps.assignmentGroupId);activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(client,me,caps.assignmentGroupId,"自在队全员群",false,caps){}}}};await("交作业");return Triple(client,me,caps)}
 fun test01WeekdayScheduleAndNativeUploadMenus(){
  val(_,me,_)=start();val browser=AtomicInteger();val monitor=object:Instrumentation.ActivityMonitor(){override fun onStartActivity(intent:Intent):Instrumentation.ActivityResult?{if(intent.action==Intent.ACTION_VIEW&&intent.data?.scheme in listOf("http","https")){browser.incrementAndGet();return Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null)};return null}};instrumentation.addMonitor(monitor)
  try{
   for((date,weekly)in listOf("2026-10-18" to "企业哲学迭代","2026-10-14" to "笔头作业","2026-10-17" to "笔头作业","2026-10-19" to "","2026-10-20" to "","2026-10-15" to "","2026-10-16" to "")){
    tap("交作业");pickDate(date);listOf("工作计划","一万步","抄经写字","视频日记","念经录音").forEach{await(it)};if(weekly.isNotBlank())await(weekly);if(weekly!="企业哲学迭代")assertNull(find("企业哲学迭代"));if(weekly!="笔头作业")assertNull(find("笔头作业"));proof("schedule-$date");tap("取消");await("输入消息")
   }
   assertEquals(java.time.DayOfWeek.SUNDAY,Rules.today().dayOfWeek)
   for((type,expected)in listOf("工作计划" to listOf("拍照","照片上传"),"一万步" to listOf("照片上传"),"抄经写字" to listOf("拍照","照片上传"),"视频日记" to listOf("视频上传"),"念经录音" to listOf("音频上传"),"企业哲学迭代" to listOf("文档上传"))){
    tap("交作业");tap(type);await("${me.name} · ${Rules.today()}");expected.forEach{await(it)};for(other in listOf("拍照","照片上传","音频上传","视频上传","文档上传")-expected.toSet())assertNull("Unexpected $other for $type",find(other));assertNull(find("群聊交作业"));assertNull(find("准备附件"));assertNull(find("检查并提交作业"));proof("native-menu-$type");tap("取消");await("输入消息")
   };assertEquals("No browser navigation",0,browser.get())
  }finally{instrumentation.removeMonitor(monitor)}
 }
 fun test02SundayDocumentUploadsArchivesDownloadsAndReturnsToGroup(){
  val(client,me,caps)=start();val day=Rules.today().toString();assertEquals(java.time.DayOfWeek.SUNDAY,Rules.today().dayOfWeek);val token=UUID.randomUUID().toString().take(8);val file=File(c.filesDir,"captures/${me.studentNo}+企业哲学+$day-$token.docx").apply{parentFile!!.mkdirs()}
  ZipOutputStream(file.outputStream()).use{zip->for((name,body)in listOf("[Content_Types].xml" to "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>","_rels/.rels" to "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>","word/document.xml" to "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body><w:p><w:r><w:t>企业哲学：同行共学。群聊入口合成验收 $token，非正式作业。</w:t></w:r></w:p></w:body></w:document>")){zip.putNextEntry(ZipEntry(name));zip.write(body.toByteArray());zip.closeEntry()}}
  val sha=digest(file.readBytes());val opened=AtomicInteger();val browser=AtomicInteger();val monitor=object:Instrumentation.ActivityMonitor(){override fun onStartActivity(intent:Intent):Instrumentation.ActivityResult?{if(intent.action==Intent.ACTION_VIEW&&intent.data?.scheme in listOf("http","https")){browser.incrementAndGet();return Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null)};if(intent.action==Intent.ACTION_OPEN_DOCUMENT){val types=intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES).orEmpty().toSet();assertEquals(setOf("application/msword","application/vnd.openxmlformats-officedocument.wordprocessingml.document"),types);opened.incrementAndGet();val uri=FileProvider.getUriForFile(c,c.packageName+".files",file);return Instrumentation.ActivityResult(Activity.RESULT_OK,Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))};return null}};instrumentation.addMonitor(monitor)
  try{
   tap("交作业");tap("企业哲学迭代");await("文档上传");proof("philosophy-upload-menu");tap("文档上传");await("输入消息");assertEquals(1,opened.get());assertEquals(0,browser.get())
   val draft=DraftStore(c).forTask(me.id,day,"company_philosophy")!!;val sid=requireNotNull(draft.archivedSubmissionId);val detail=runBlocking{client.detail(sid)};assertEquals(me.id,detail.memberId);assertEquals(day,detail.date);assertEquals("company_philosophy",detail.type);val asset=detail.assets.first{it.name==file.name};assertEquals("archived",asset.status);assertEquals(sha,asset.sha256)
   assertTrue(runBlocking{client.query(ArchiveFilter(day,day,me.id,"company_philosophy",pageSize=20))}.items.any{it.id==sid});val downloaded=runBlocking{client.download(asset){_,_->}};assertEquals(sha,digest(downloaded.readBytes()))
   var sent=false;for(i in 0..40){val rows=jsonRows(runBlocking{client.call("/social/conversations/${caps.assignmentGroupId}/messages")}.getJSONArray("items"));sent=rows.any{row->row.optString("senderId")==me.id&&jsonRows(row.optJSONArray("attachments")).any{it.optString("originalName")==file.name&&it.optString("sha256")==sha}};if(sent)break;SystemClock.sleep(250)};assertTrue("Uploaded attachment automatically forwarded to group",sent);await(file.name);proof("document-sent-and-back-to-group")
   File(c.getExternalFilesDir(null),"chat-submit-evidence/upload-proof.json").writeText(JSONObject().put("testOnly",true).put("submissionId",sid).put("type",detail.type).put("date",detail.date).put("uploaderMatched",true).put("sha256",sha).put("archiveQueryMatched",true).put("ossDownloadHashMatched",true).put("groupAttachmentMatched",true).put("browserNavigationCount",browser.get()).toString(2))
  }finally{instrumentation.removeMonitor(monitor);file.delete()}
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};api?.let{runBlocking{runCatching{it.logout()}}};super.tearDown()}
}
