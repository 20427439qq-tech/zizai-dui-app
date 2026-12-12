package cn.goodsilk.zzdoa

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

/** Only an isolated isTest member on the real HTTPS backend; no formal group writes. */
class AiMemoryAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(android.os.Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty()}
 private fun find(s:String)=nodes().lastOrNull{it.isVisibleToUser&&(it.text?.toString()==s||it.contentDescription?.toString()==s)}
 private fun await(s:String):AccessibilityNodeInfo{repeat(180){find(s)?.let{return it};SystemClock.sleep(200)};proof("assistant-failure");throw AssertionError("Missing $s")}
 private fun tap(s:String){var n:AccessibilityNodeInfo?=await(s);while(n!=null){if(n.isEnabled&&n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();SystemClock.sleep(300);return};n=n.parent};throw AssertionError("Not clickable $s")}
 private fun input(text:String){val n=nodes().last{it.isEditable&&it.isVisibleToUser};val b=Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text);assertTrue(n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b))}
 private fun proof(name:String){val f=File(c.getExternalFilesDir(null),"test-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 private fun scrollTo(s:String){repeat(30){if(find(s)!=null)return;nodes().firstOrNull{it.isScrollable&&it.isVisibleToUser}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);SystemClock.sleep(150)};await(s)}
 private fun mount(api:ArchiveApi,me:Member){
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ProfileScreen(me,false,Capabilities(),"",updateState=UpdateStatus(),onCheckUpdate={},onVersionNotes={},onLedger={},onArchive={},onLogout={},api=api)}}}
 }
 fun test01PersonalControlsAndAdminPrivacy(){
  val file=File(c.getExternalFilesDir(null),"qa-ai-memory.json");val cfg=JSONObject(file.readText());file.delete()
  val api=ArchiveApi(c);val me=runBlocking{api.login(cfg.getString("name"),cfg.getString("password"))};assertTrue(me.isTest)
  runBlocking{jsonRows(api.call("/ai-memory").getJSONArray("items")).forEach{r->api.call("/ai-memory/items/${r.getString("id")}","DELETE",requestData().put("revision",r.getInt("revision")))}}
  val secret="合成私聊记忆：我希望给家人更多陪伴时间。"
  runBlocking{api.call("/ai-memory/items","POST",requestData().put("body",secret).put("visibility","private"))}
  mount(api,me);tap("AI记忆");await("我的记忆");proof("memory-self-controls")
  scrollTo(secret);await(secret);tap("更正");await("更正记忆");input("合成私聊更正：我希望每周陪家人一起读书。");tap("保存");scrollTo("合成私聊更正：我希望每周陪家人一起读书。");await("合成私聊更正：我希望每周陪家人一起读书。");proof("memory-self-corrected")
  tap("删除");await("删除这条记忆？");tap("清除")
  repeat(30){if(jsonRows(runBlocking{api.call("/ai-memory")}.getJSONArray("items")).none{it.optString("body").contains("私聊更正")})return@repeat;SystemClock.sleep(150)}
  val mine=runBlocking{api.call("/ai-memory")};assertTrue(jsonRows(mine.getJSONArray("items")).none{it.optString("body").contains("私聊更正")})
  runBlocking{api.call("/ai-memory/items","POST",requestData().put("body",secret).put("visibility","private"));api.call("/ai-memory/items","POST",requestData().put("body","合成群内记忆：我喜欢和大家一起学习书法。").put("visibility","group"));api.logout()}
  instrumentation.runOnMainSync{activity!!.finish()}
  val admin=runBlocking{api.login(cfg.getString("adminName"),cfg.getString("adminPassword"))};assertTrue(admin.isTest&&admin.isSuperadmin)
  mount(api,admin);tap("AI记忆");tap("统一管理");tap("${me.name} · ${me.studentNo}");await("${me.name}的记忆");scrollTo("私聊记忆");await("1条 · 正文仅本人可见");assertTrue(nodes().none{it.text?.toString()?.contains("合成私聊记忆")==true});proof("memory-admin-redacted")
  tap("清除私聊记忆");await("清除私聊记忆？");tap("清除");scrollTo("私聊记忆");await("0条 · 正文仅本人可见");proof("memory-admin-cleared")
  runBlocking{api.logout()}
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};ArchiveApi(c).clearSession();super.tearDown()}
}
