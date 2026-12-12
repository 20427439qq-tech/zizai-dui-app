package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.SystemClock
import android.graphics.*
import android.test.InstrumentationTestCase
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
class ChatShortcutAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null;private var api:ArchiveApi?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(android.os.Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun find(t:String)=nodes().lastOrNull{it.text?.toString()==t||it.contentDescription?.toString()==t}
 private fun await(t:String):AccessibilityNodeInfo{repeat(150){find(t)?.let{return it};SystemClock.sleep(100)};proof("missing");throw AssertionError("Missing $t; "+nodes().joinToString("|"){"${it.text}/${it.contentDescription}"})}
 private fun state(t:String,v:String):AccessibilityNodeInfo{val label=chatHomeworkLabels.getValue(t.substringAfter("："));repeat(150){var n:AccessibilityNodeInfo?=find(label);while(n!=null&&!n.isClickable&&n.className?.toString()!="android.widget.Button")n=n.parent;if(n!=null&&n.isEnabled==(v=="未交"))return n;SystemClock.sleep(100)};proof("bad-state");throw AssertionError("State $t should be $v; "+nodes().joinToString("|"){"${it.text}/${it.contentDescription}/${it.isEnabled}/${it.isClickable}"})}
 private fun tap(t:String){var n:AccessibilityNodeInfo?=await(t);while(n!=null){if(n.isClickable&&n.isEnabled&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){SystemClock.sleep(180);return};n=n.parent};throw AssertionError("Not clickable $t")}
 private fun touch(n:AccessibilityNodeInfo){val r=Rect().apply{n.getBoundsInScreen(this)};val at=SystemClock.uptimeMillis();for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)){val e=MotionEvent.obtain(at,at+20,action,r.exactCenterX(),r.exactCenterY(),0);instrumentation.uiAutomation.injectInputEvent(e,true);e.recycle()};SystemClock.sleep(250)}
 private fun proof(name:String){SystemClock.sleep(200);val f=File(c.getExternalFilesDir(null),"task-shortcuts-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}}
 private fun start(){activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity}
 fun test01PendingButtonsAndDisabledGreyStates(){
  start();val day=mutableStateOf(LocalDate.parse("2026-10-18"));val rows=mutableStateOf<Map<String,Pair<String?,String?>>>(emptyMap());val known=mutableStateOf(true);var selected=""
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.fillMaxSize().background(OaPalette.PageBg).statusBarsPadding()){Row(Modifier.horizontalScroll(rememberScrollState())){ChatHomeworkProgressContent(day.value,rows.value,known.value,true,{selected=it})}}}}}
  assertNull(find("交作业"));assertNull(find("作业记录"));state("作业进度：work_plan","未交");tap("计划");assertEquals("work_plan",selected)
  instrumentation.runOnMainSync{rows.value=mapOf("work_plan" to ("on_time" to "fixture"),"steps" to ("excused" to null))};state("作业进度：work_plan","已交");state("作业进度：steps","已请假");selected="unchanged";touch(await("计划"));touch(await("万步"));assertEquals("unchanged",selected);proof("done-disabled")
  instrumentation.runOnMainSync{known.value=false};state("作业进度：video_diary","待读取");touch(await("视频"));assertEquals("unchanged",selected)
  for(date in listOf("2026-10-18","2026-10-19","2026-10-20","2026-10-14","2026-10-15","2026-10-16","2026-10-17")){instrumentation.runOnMainSync{day.value=LocalDate.parse(date);rows.value=emptyMap();known.value=true};SystemClock.sleep(180);val w=LocalDate.parse(date).dayOfWeek;assertEquals(w==java.time.DayOfWeek.SUNDAY,find("哲学")!=null);assertEquals(w in setOf(java.time.DayOfWeek.WEDNESDAY,java.time.DayOfWeek.SATURDAY),find("作业")!=null);assertNull(find("交作业"));assertNotNull(find("视频"))};proof("weekday-shortcuts")
 }
 fun test02EachShortcutOpensNativeSubmissionAndPhotoTurnsGrey(){
  val f=File(c.getExternalFilesDir(null),"qa-task-shortcuts.json");val cfg=JSONObject(f.readText());f.delete();val client=ArchiveApi(c);api=client;val me=runBlocking{client.login(cfg.getString("name"),cfg.getString("password"))};assertTrue(me.isTest);val caps=runBlocking{client.capabilities()};start();instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(client,me,caps.assignmentGroupId,"自在队全员群",false,caps){}}}}
  state("作业进度：work_plan","未交");assertNull(find("交作业"));assertNull(find("作业记录"));proof("live-shortcuts")
  for(type in Rules.scheduled(Rules.today())){tap(chatHomeworkLabels.getValue(type));await("${me.name} · ${Rules.today()}");homeworkUploadOptions(type).forEach{await(it)};assertNull(find("选择作业类型"));proof("native-$type");tap("取消");await("输入消息")}
  val monitor=object:android.app.Instrumentation.ActivityMonitor(){override fun onStartActivity(intent:Intent):android.app.Instrumentation.ActivityResult?{if(intent.action==android.provider.MediaStore.ACTION_IMAGE_CAPTURE){val uri=intent.getParcelableExtra(android.provider.MediaStore.EXTRA_OUTPUT,android.net.Uri::class.java)!!;val b=Bitmap.createBitmap(800,1000,Bitmap.Config.ARGB_8888);val canvas=Canvas(b);canvas.drawColor(Color.WHITE);val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.BLACK;textSize=45f};listOf("合成技术测试",Rules.today().toString(),"每日记录与同行").forEachIndexed{i,t->canvas.drawText(t,50f,120f+i*150,p)};c.contentResolver.openOutputStream(uri)!!.use{b.compress(Bitmap.CompressFormat.JPEG,90,it)};b.recycle();return android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_OK,null)};return null}}
  instrumentation.addMonitor(monitor);try{tap("计划");tap("拍照");state("作业进度：work_plan","已交");touch(await("计划"));assertNull(find("拍照"));await("输入消息");proof("real-submitted-grey-disabled");File(c.getExternalFilesDir(null),"task-shortcuts-evidence/proof.json").writeText(JSONObject().put("testOnly",true).put("directNativeSubmission",true).put("allScheduledMenusVerified",true).put("realPhotoSubmitted",true).put("greyTouchIgnored",true).put("removedGroupToolbarEntries",true).toString(2))}finally{instrumentation.removeMonitor(monitor)}
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};api?.let{runBlocking{runCatching{it.logout()}}};super.tearDown()}
}
