package cn.goodsilk.zzdoa
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
class CheckinAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private fun all(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::all).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::all).orEmpty().filter{it.isVisibleToUser}}
 private fun find(s:String)=nodes().lastOrNull{it.text?.toString()==s||it.contentDescription?.toString()==s}
 private fun await(s:String):AccessibilityNodeInfo{repeat(150){find(s)?.let{return it};SystemClock.sleep(100)};proof("failed-checkin");throw AssertionError("Missing $s")}
 private fun tap(s:String){var n:AccessibilityNodeInfo?=await(s);while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();SystemClock.sleep(150);return};n=n.parent};throw AssertionError("Not clickable $s")}
 private fun proof(name:String){val out=File(c.getExternalFilesDir(null),"test-evidence").apply{mkdirs()};File(out,"$name.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)};File(out,"$name-nodes.txt").writeText(nodes().joinToString("\n"){"${it.className}|${it.contentDescription}|${it.text}"})}
 fun testFivePhotosRequireOneProofAndSinglePhotoDefaultsToProof(){
  val owner=Member("synthetic-steps-ui","98","合成队员",true)
  val date="2026-11-30"
  val store=DraftStore(c)
  store.forTask(owner.id,date,"steps")?.let(store::discard)
  val picture=File(c.filesDir,"captures/steps-layout-test.png").apply{parentFile?.mkdirs()}
  val bitmap=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888)
  bitmap.eraseColor(android.graphics.Color.GREEN)
  picture.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
  bitmap.recycle()
  try {
   val uri=FileProvider.getUriForFile(c,c.packageName+".files",picture)
   repeat(5){store.attach(owner.id,date,"steps",uri)}
   val five=requireNotNull(store.forTask(owner.id,date,"steps"))
   assertTrue(runCatching{store.attach(owner.id,date,"steps",uri)}.isFailure)
   activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
   fun render(seed:Int) {
    instrumentation.runOnMainSync {
     activity!!.setContent { ZzdTheme { androidx.compose.runtime.key(seed) { StepsPhotoPage(ArchiveApi(c),owner,date,false,readRecord={JSONObject().put("qualified",false)}) {} } } }
    }
   }
   fun saveEnabled():Boolean {
    val label=await("保存照片")
    return if(label.isClickable)label.isEnabled else label.isEnabled && label.parent?.isEnabled==true
   }
   render(5);await("已选 5/5 张");assertFalse(saveEnabled())
   tap("锻炼照片");await("步数凭证");assertTrue(saveEnabled())
   proof("steps-five-photo-selection")
   val persisted=store.selectStepProof(five,five.files[4].id)
   assertEquals(persisted.stepProofId,store.forTask(owner.id,date,"steps")?.stepProofId)
   store.discard(persisted)
   store.attach(owner.id,date,"steps",uri)
   render(1);await("已选 1/5 张");await("步数凭证");assertTrue(saveEnabled())
  } finally {
   store.forTask(owner.id,date,"steps")?.let(store::discard)
   picture.delete()
  }
 }
 private fun start():Pair<ArchiveApi,Member>{val f=File(c.getExternalFilesDir(null),"qa-checkin.json");val j=JSONObject(f.readText());f.delete();val api=ArchiveApi(c);val me=runBlocking{api.login(j.getString("name"),j.getString("password"))};assertTrue(me.isTest);assertEquals(j.getString("groupId"),runBlocking{api.capabilities()}.assignmentGroupId)
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  repeat(80){if(find("开启群聊@提醒")!=null)tap("稍后");if(find("输入消息")!=null)return api to me;SystemClock.sleep(100)};await("输入消息");return api to me
 }
 fun test01ChatStatusBarVisible(){start();SystemClock.sleep(500);var visible=false;var top=0;instrumentation.runOnMainSync{val insets=ViewCompat.getRootWindowInsets(activity!!.window.decorView)!!;visible=insets.isVisible(WindowInsetsCompat.Type.statusBars());top=insets.getInsets(WindowInsetsCompat.Type.statusBars()).top};proof("chat-status-bar");assertTrue("Status bar must remain visible",visible);assertTrue("Status bar must reserve space",top>0)}
 fun test02CheckinHomeRealStatesActionsAndDraft(){val(api,me)=start();tap("返回");tap("学习");await("今日作业");repeat(100){if(nodes().any{it.text?.toString()?.startsWith("已交 ")==true&&it.text?.toString()?.contains('—')==false})return@repeat;SystemClock.sleep(100)}
  val rows=runBlocking{jsonRows(api.call("/checkins").getJSONArray("items"))};val due=rows.map{it.getString("type")}
  due.forEach{type->val n=await("作业项目：$type");assertTrue("Each task exposes only view or submit",all(n).any{it.text?.toString() in setOf("查看","提交")})}
  assertNull(find("继续"));assertNull(find("准备作业 →"));proof("checkin-home")
  val missing=rows.first{it.getString("status")=="missing"}.getString("type");val row=await("作业项目：$missing");val action=all(row).first{it.text?.toString()=="提交"};var n:AccessibilityNodeInfo?=action;while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK))break;n=n.parent};await("准备附件");proof("checkin-submit");tap("返回打卡");await("今日作业")
  val submitted=rows.first{it.getString("status") in setOf("on_time","late")};n=all(await("作业项目：${submitted.getString("type")}")).first{it.text?.toString()=="查看"};while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK))break;n=n.parent};await("作业附件");proof("checkin-view");tap("返回")
  assertEquals("提交",checkinAction("missing",null));assertEquals("草稿·未提交",checkinStatus(JSONObject().put("status","missing"),true));assertEquals("已提交 · 另有草稿",checkinStatus(JSONObject().put("status","on_time"),true));tap("规则");await("打卡规则");proof("checkin-rules");tap("知道了")
 }
 fun test03MyWebsiteIntentAndRealExchange(){val(api,me)=start();tap("返回");await("打开作业网站")
  val captured=java.util.concurrent.atomic.AtomicReference<Intent?>(null)
  val monitor=object:android.app.Instrumentation.ActivityMonitor(){override fun onStartActivity(intent:Intent):android.app.Instrumentation.ActivityResult?{if(intent.action==Intent.ACTION_VIEW&&intent.data?.host=="zzd.goodsilk.cn"){captured.set(intent);return android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_CANCELED,null)};return null}}
  instrumentation.addMonitor(monitor)
  try{tap("打开作业网站");repeat(50){if(captured.get()==null)SystemClock.sleep(100)};val uri=requireNotNull(captured.get()?.data);assertEquals("/open-from-oa",uri.path);assertNull(uri.query);val ticket=android.net.Uri.parse("https://zzd.goodsilk.cn/?"+uri.fragment).getQueryParameter("ticket")!!
   val http=okhttp3.OkHttpClient();val request=okhttp3.Request.Builder().url(ArchiveApi.ORIGIN+"/api/v1/auth/web-handoff/exchange").header("Origin",ArchiveApi.ORIGIN).post(JSONObject().put("ticket",ticket).toString().toRequestBody("application/json".toMediaType())).build()
   val cookie=http.newCall(request).execute().use{assertEquals(200,it.code);it.header("Set-Cookie")!!.substringBefore(';')}
   fun status()=http.newCall(okhttp3.Request.Builder().url(ArchiveApi.ORIGIN+"/api/v1/auth/me").header("Cookie",cookie).build()).execute()
   status().use{assertEquals(200,it.code);assertEquals(me.id,JSONObject(it.body!!.string()).getString("memberId"))};runBlocking{api.logout()};status().use{assertEquals(401,it.code)}
   proof("website-entry-intent");File(c.getExternalFilesDir(null),"test-evidence/website-entry.json").writeText(JSONObject().put("browserIntentCaptured",true).put("sameMemberAuthenticated",true).put("webSessionRevokedAfterOaLogout",true).put("containsPassword",false).toString(2))
  }finally{instrumentation.removeMonitor(monitor)}
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};ArchiveApi(c).clearSession();super.tearDown()}
}
