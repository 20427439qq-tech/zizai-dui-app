package cn.goodsilk.zzdoa

import android.content.Intent
import android.os.SystemClock
import android.graphics.Rect
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

class ChatSpacingAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private var api:ArchiveApi?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(android.os.Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun find(text:String)=nodes().lastOrNull{it.text?.toString()==text}
 private fun await(text:String):AccessibilityNodeInfo{repeat(150){find(text)?.let{return it};SystemClock.sleep(100)};throw AssertionError("Missing $text")}
 private fun tap(text:String){var n:AccessibilityNodeInfo?=await(text);while(n!=null){if(n.isClickable&&n.isEnabled&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){SystemClock.sleep(200);return};n=n.parent};throw AssertionError("Not clickable $text")}
 private fun rect(n:AccessibilityNodeInfo)=Rect().apply{n.getBoundsInScreen(this)}
 private fun proof(name:String){val f=File(c.getExternalFilesDir(null),"test-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 private fun exercise(scale:Float){
  val cfgFile=File(c.getExternalFilesDir(null),"qa-chat-spacing.json");val cfg=JSONObject(cfgFile.readText());cfgFile.delete()
  val client=ArchiveApi(c);api=client;val me=runBlocking{client.login(cfg.getString("name"),cfg.getString("password"))};assertTrue(me.isTest)
  val caps=runBlocking{client.capabilities()};val gid=cfg.getString("groupId");assertEquals(caps.assignmentGroupId,gid)
  assertTrue(jsonRows(runBlocking{client.call("/chat-homework")}.getJSONArray("items")).isNotEmpty())
  val rows=jsonRows(runBlocking{client.call("/social/conversations/$gid/messages")}.getJSONArray("items"));assertTrue(rows.size>=20)
  val target=rows[rows.size/3];val consumed=java.util.concurrent.atomic.AtomicBoolean(false)
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{val density=LocalDensity.current;CompositionLocalProvider(LocalDensity provides Density(density.density,scale)){ConversationDialog(client,me,gid,"技术验收聊天",false,caps,notificationTarget=PushTarget(me.id,gid,cfg.getString("firstMessageId"),"spacing-test-${System.currentTimeMillis()}"),onNotificationConsumed={consumed.set(true)}){}}}}}
  await("回到最新消息");repeat(120){if(!consumed.get())SystemClock.sleep(50)};assertTrue(consumed.get());SystemClock.sleep(250)
  val header=rect(await("技术验收聊天"));val controls=nodes().filter{val t=it.text?.toString().orEmpty();t.startsWith("发作业")||t in listOf("群聊作业归档记录","作业记录","加载更早消息","更早消息")};assertTrue(controls.size>=3)
  proof("chat-spacing-$scale")
  val span=controls.maxOf{rect(it).bottom}-header.bottom;val density=c.resources.displayMetrics.density
  File(c.getExternalFilesDir(null),"test-evidence/chat-spacing-metrics-$scale.json").writeText(JSONObject().put("fontScale",scale).put("helperSpanDp",span/density).toString())
  assertTrue("Conversation helpers must occupy one compact row; span=${span/density}dp",span/density<=84)
  val tops=controls.map{rect(it).top};assertTrue("Helper controls share the same row",tops.max()-tops.min()<12*density)
  val latest=rect(await("回到最新消息"));assertTrue("Return-latest floats in message area",latest.top>c.resources.displayMetrics.heightPixels/2)
  tap("作业记录");await("我的群聊作业");tap("返回");tap("发作业");await("选择作业类型");tap("取消")
  tap("更早消息");SystemClock.sleep(500);tap("回到最新消息");repeat(120){if(find("回到最新消息")!=null)SystemClock.sleep(50)};assertNull(find("回到最新消息"));proof("chat-spacing-latest-$scale")
 }
 fun test01CompactControlsAndHistory(){exercise(1f)}
 fun test02LargeFontKeepsOneRow(){exercise(1.5f)}
 fun test03PrivateChatHasNoHomeworkToolbar(){
  val file=File(c.getExternalFilesDir(null),"qa-chat-spacing.json");val cfg=JSONObject(file.readText());file.delete()
  val client=ArchiveApi(c);api=client;val me=runBlocking{client.login(cfg.getString("name"),cfg.getString("password"))};assertTrue(me.isTest)
  val bots=jsonRows(runBlocking{client.call("/social/assistants")}.getJSONArray("items"));val bot=bots.first{it.getString("assistantKey")=="finance"}
  val dm=runBlocking{client.call("/social/conversations","POST",requestData().put("memberId",bot.getString("memberId")))}.getString("conversationId");val caps=runBlocking{client.capabilities()}
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(client,me,dm,"技术验收私聊",false,caps){}}}}
  await("输入消息");SystemClock.sleep(500);val labels=nodes().map{it.text?.toString()};assertTrue(labels.none{it in listOf("发作业","作业记录","群聊作业归档记录")});proof("chat-spacing-private")
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};api?.let{runBlocking{runCatching{it.logout()}}};super.tearDown()}
}
