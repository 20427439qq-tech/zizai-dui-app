package cn.goodsilk.zzdoa

import android.content.Intent
import android.os.SystemClock
import android.graphics.*
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

class ChatProgressAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private var api:ArchiveApi?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(android.os.Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun find(t:String)=nodes().lastOrNull{it.text?.toString()==t||it.contentDescription?.toString()==t}
 private fun await(t:String):AccessibilityNodeInfo{repeat(180){find(t)?.let{return it};SystemClock.sleep(100)};proof("missing-node");throw AssertionError("Missing $t; "+nodes().joinToString("|"){"${it.text}/${it.contentDescription}"})}
 private fun state(t:String,value:String):AccessibilityNodeInfo{repeat(180){find(t)?.takeIf{it.stateDescription?.toString()==value}?.let{return it};SystemClock.sleep(100)};throw AssertionError("Missing state $t = $value; got ${find(t)?.stateDescription}")}
 private fun tap(t:String){var n:AccessibilityNodeInfo?=await(t);while(n!=null){if(n.isClickable&&n.isEnabled&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){SystemClock.sleep(200);return};n=n.parent};throw AssertionError("Not clickable $t")}
 private fun proof(name:String){SystemClock.sleep(350);val f=File(c.getExternalFilesDir(null),"chat-progress-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}}
 private fun ink(node:AccessibilityNodeInfo,rgb:Int){SystemClock.sleep(350);val area=Rect().apply{node.getBoundsInScreen(this)};val b=instrumentation.uiAutomation.takeScreenshot();var n=0;for(x in area.left.coerceAtLeast(0) until area.right.coerceAtMost(b.width))for(y in area.top.coerceAtLeast(0) until area.bottom.coerceAtMost(b.height)){if(b.getPixel(x,y)==rgb)n++};assertTrue("Expected label color ${Integer.toHexString(rgb)}",n>5)}
 private fun start(){activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity}
 fun test01KnownUnknownAndAllCompleteWeekAtLargeFont(){
  start();val day=mutableStateOf(LocalDate.parse("2026-10-18"));val rows=mutableStateOf<Map<String,Pair<String?,String?>>>(emptyMap());val known=mutableStateOf(true)
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{val d=LocalDensity.current;CompositionLocalProvider(LocalDensity provides Density(d.density,1.5f)){Column(Modifier.fillMaxSize().background(OaPalette.PageBg).statusBarsPadding()){Text("合成作业进度验收");Row(Modifier.width(360.dp).horizontalScroll(rememberScrollState())){ChatHomeworkProgressContent(day.value,rows.value,known.value,true,{})}}}}}}
  for(type in Rules.scheduled(day.value))state("作业进度：$type","未交");ink(await("计划"),0xff1f4e8c.toInt());proof("progress-pending")
  instrumentation.runOnMainSync{rows.value=mapOf("work_plan" to ("on_time" to "fixture"))};state("作业进度：work_plan","已交");ink(await("计划"),0xff9ca3af.toInt());state("作业进度：steps","未交");proof("progress-one-complete")
  instrumentation.runOnMainSync{rows.value=Rules.scheduled(day.value).associateWith{"on_time" to "fixture-$it"}};for(type in Rules.scheduled(day.value))state("作业进度：$type","已交");assertNull(find("交作业"));proof("progress-all-complete")
  instrumentation.runOnMainSync{known.value=false};state("作业进度：work_plan","待读取");assertNull(find("交作业"))
  for(date in listOf("2026-10-18","2026-10-19","2026-10-20","2026-10-14","2026-10-15","2026-10-16","2026-10-17")){instrumentation.runOnMainSync{day.value=LocalDate.parse(date);rows.value=emptyMap();known.value=true};SystemClock.sleep(180);val week=LocalDate.parse(date).dayOfWeek;assertEquals(week==java.time.DayOfWeek.SUNDAY,find("哲学")!=null);assertEquals(week in setOf(java.time.DayOfWeek.WEDNESDAY,java.time.DayOfWeek.SATURDAY),find("作业")!=null);assertNotNull(find("视频"));proof("week-$date")}
 }
 fun test02RealPhotoCompletesAndAutomaticCaptionIsHidden(){
  val f=File(c.getExternalFilesDir(null),"qa-chat-progress.json");val cfg=JSONObject(f.readText());f.delete();val client=ArchiveApi(c);api=client;val me=runBlocking{client.login(cfg.getString("name"),cfg.getString("password"))};assertTrue(me.isTest);val caps=runBlocking{client.capabilities()};val before=jsonRows(runBlocking{client.call("/checkins")}.getJSONArray("items"));val type=listOf("scripture_copy","work_plan").first{t->before.any{it.getString("type")==t&&it.getString("status")=="missing"}}
  start();instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(client,me,caps.assignmentGroupId,"自在队全员群",false,caps){}}}}
  state("作业进度：$type","未交")
  val monitor=object:android.app.Instrumentation.ActivityMonitor(){override fun onStartActivity(intent:Intent):android.app.Instrumentation.ActivityResult?{if(intent.action==android.provider.MediaStore.ACTION_IMAGE_CAPTURE){val uri=intent.getParcelableExtra(android.provider.MediaStore.EXTRA_OUTPUT,android.net.Uri::class.java)!!;val b=Bitmap.createBitmap(800,1000,Bitmap.Config.ARGB_8888);val canvas=Canvas(b);canvas.drawColor(Color.WHITE);val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.BLACK;textSize=45f};listOf("合成技术测试",Rules.today().toString(),"学习与同行，每日记录。").forEachIndexed{i,t->canvas.drawText(t,50f,120f+i*150,p)};c.contentResolver.openOutputStream(uri)!!.use{b.compress(Bitmap.CompressFormat.JPEG,90,it)};b.recycle();return android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_OK,null)};return null}}
  instrumentation.addMonitor(monitor);try{tap(chatHomeworkLabels.getValue(type));tap("拍照");state("作业进度：$type","已交");ink(await(chatHomeworkLabels.getValue(type)),0xff9ca3af.toInt());val draft=DraftStore(c).forTask(me.id,Rules.today().toString(),type)!!;val sid=requireNotNull(draft.archivedSubmissionId)
   var message:JSONObject?=null;repeat(60){if(message==null){val rows=jsonRows(runBlocking{client.call("/social/conversations/${caps.assignmentGroupId}/messages")}.getJSONArray("items"));message=rows.lastOrNull{it.optJSONObject("assignmentSubmission")?.optString("submissionId")==sid};if(message==null)SystemClock.sleep(200)}};val m=requireNotNull(message);assertTrue(m.getString("text").contains("作业日期"));assertNull("Automatic caption is not rendered",find(m.getString("text")));await("输入消息");proof("real-photo-complete-no-caption")
   File(c.getExternalFilesDir(null),"chat-progress-evidence/real-proof.json").writeText(JSONObject().put("testOnly",true).put("submissionId",sid).put("type",type).put("changedFromMissingToComplete",true).put("greyLabelVerified",true).put("assignmentSourceMetadataVerified",true).put("captionHidden",true).toString(2))
  }finally{instrumentation.removeMonitor(monitor)}
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};api?.let{runBlocking{runCatching{it.logout()}}};super.tearDown()}
}
