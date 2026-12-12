package cn.goodsilk.zzdoa
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
class ProfileArchiveAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private var api:ArchiveApi?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> =listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun find(s:String)=nodes().firstOrNull{it.text?.toString()==s||it.contentDescription?.toString()==s}
 private fun await(s:String):AccessibilityNodeInfo{repeat(150){find(s)?.let{return it};SystemClock.sleep(100)};proof("failed");throw AssertionError("Missing $s")}
 private fun tap(s:String){var n:AccessibilityNodeInfo?=await(s);while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();SystemClock.sleep(250);return};n=n.parent};throw AssertionError("Cannot tap $s")}
 private fun edit(text:String){val n=nodes().first{it.isEditable};assertTrue(n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text)}));instrumentation.waitForIdleSync()}
 private fun proof(name:String){val p=File(c.getExternalFilesDir(null),"profile-archive-evidence").apply{mkdirs()};File(p,"$name.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)};File(p,"$name.txt").writeText(nodes().joinToString("\n"){"${it.text}|${it.contentDescription}"})}
 private fun demo(){ArchiveApi(c).clearSession();activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;tap("查看界面演示");await("群聊信息");assertNull(find("重新进入全员群"));tap("返回");await("关于与更新")}
 fun test01CompactProfileAndNestedSettings(){demo();assertEquals(1,nodes().count{it.text?.toString()==Demo.member.name});assertEquals(1,nodes().count{it.text?.toString()=="v${BuildConfig.VERSION_NAME}"});assertNull(find("我的服务"));assertNull(find("接入状态"));assertNull(find("打开作业网站"));await("退出演示");proof("profile")
  tap("通知设置");await("演示不登记系统通知");tap("返回");tap("关于与更新");await("检查更新");await("版本说明");tap("诊断信息");await("接入状态");proof("diagnostics");tap("返回");tap("返回");tap("个人资料待完善");await("个人资料");proof("personal");tap("返回");await("关于与更新")
 }
 fun test02ArchiveDefaultsFiltersSearchAndTextDetail(){demo();tap("作业档案");await("${Demo.member.name}的作业");await("网页版");await("查看文字 ›");assertNull(find("查找作业"));assertNull(find(Demo.catalog().members[1].name));proof("archive")
  tap("查看文字 ›");await("识别文字");await("原作业");proof("detail-text-default");tap("返回");await("搜索文字、文件名");edit("不存在的示例文件");await("暂无作业");proof("search-empty");edit("");await("查看文字 ›");tap("筛选");await("应用筛选");tap("仅看本人");tap("全队成员");tap("应用筛选");await("全队作业");await("查看文字 ›");proof("archive-team-filter")
 }
 fun test03SessionPersistsUntilExplicitLogoutAndMigratesOldSession(){
  val cfg=JSONObject(File(c.getExternalFilesDir(null),"qa-profile-archive.json").readText());val p=cfg.getJSONArray("people").getJSONObject(0);val a=ArchiveApi(c);api=a;a.clearSession()
  val me=runBlocking{a.login(p.getString("name"),p.getString("password"))};assertTrue(me.isTest);assertTrue(SessionStore(c).persistent());assertTrue(a.hasStoredSession())
  val restored=ArchiveApi(c);api=restored;assertEquals(me.id,runBlocking{restored.me()}.id);assertTrue(restored.hasStoredSession())
  runBlocking{restored.logout()};assertFalse(SessionStore(c).persistent());assertFalse(ArchiveApi(c).hasStoredSession())
  val old=ArchiveApi(c);api=old;val policy=runBlocking{old.call("/auth/login","POST",JSONObject().put("loginName",p.getString("name")).put("password",p.getString("password")))};assertEquals("eight_hours",policy.getString("sessionPolicy"));assertFalse(SessionStore(c).persistent())
  assertEquals(me.id,runBlocking{old.me()}.id);assertTrue(SessionStore(c).persistent());runBlocking{old.logout()};assertFalse(ArchiveApi(c).hasStoredSession());File(c.getExternalFilesDir(null),"profile-archive-evidence/session-proof.json").writeText("{\"persistentLoginRestored\":true,\"oldSessionMigrated\":true,\"explicitLogoutCleared\":true}")
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};api?.let{runCatching{runBlocking{it.logout()}}};ArchiveApi(c).clearSession();super.tearDown()}
}
