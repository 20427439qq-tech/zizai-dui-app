package cn.goodsilk.zzdoa

import android.content.Intent
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

/** Samples the first accessibility-visible message frame on the real conversation screen. */
class ChatInitialPositionAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun visibleTexts()=instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}.mapNotNull{it.text?.toString()}.toSet()
 private fun proof(name:String){val f=File(c.getExternalFilesDir(null),"test-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 fun test01FirstVisibleFrameIsLatestAndReopenHasNoScroll(){
  val configFile=File(c.getExternalFilesDir(null),"qa-chat-position.json");val config=JSONObject(configFile.readText());configFile.delete();val api=ArchiveApi(c)
  val me=runBlocking{api.login(config.getString("name"),config.getString("password"))};assertTrue(me.isTest)
  val caps=runBlocking{api.capabilities()};val groupId=config.optString("conversationId").ifBlank{config.getString("groupId")}
  val title=if(config.has("conversationId")){assertEquals("direct",jsonRows(runBlocking{api.call("/social/conversations")}.getJSONArray("items")).first{it.getString("conversationId")==groupId}.getString("kind"));"技术测试私聊"}else{assertEquals(caps.assignmentGroupId,groupId);runBlocking{api.call("/social/groups/$groupId")}.getString("name")};val path="/social/conversations/$groupId/messages";val marker="技术测试·直接打开最新·"+System.currentTimeMillis()
  runBlocking{api.call(path,"POST",requestData().put("text",marker))};val rows=jsonRows(runBlocking{api.call(path)}.getJSONArray("items"));assertTrue("Long history required",rows.size>=20)
  val knownTexts=rows.map{it.optString("text")}.filter{it.isNotBlank()}.toSet();assertEquals(marker,rows.last().getString("text"))
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  val samples=org.json.JSONArray()
  repeat(2){entry->
   instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Text("正在进入技术测试会话")}}};instrumentation.waitForIdleSync();repeat(40){if("正在进入技术测试会话" !in visibleTexts())SystemClock.sleep(25)}
   instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(api,me,groupId,title,false,caps){}}}}
   var first:Set<String>?=null
   val until=SystemClock.uptimeMillis()+15000
   while(SystemClock.uptimeMillis()<until){val messages=visibleTexts().intersect(knownTexts);if(messages.isNotEmpty()){first=messages;break};SystemClock.sleep(8)}
   samples.put(JSONObject().put("entry",entry).put("firstFrameIncludesLatest",marker in first.orEmpty()).put("visibleMessageCount",first?.size?:0))
   File(c.getExternalFilesDir(null),"test-evidence/chat-initial-frames.json").apply{parentFile!!.mkdirs()}.writeText(samples.toString(2))
   proof("chat-initial-$entry")
   assertTrue("First visible message frame must include the latest message, without scrolling through history",marker in first.orEmpty())
   repeat(12){assertTrue("Latest message must remain visible after entry",marker in visibleTexts());SystemClock.sleep(25)}
   val controls=visibleTexts();assertTrue("Top buttons marked for removal must be absent",controls.intersect(setOf("编号","收藏","资料","@自在拾光","@自在账房")).isEmpty());if(!config.has("conversationId")){assertTrue("Homework entry is retained","交作业" in controls)}
  }
 }
 fun test02NotificationTargetRemainsLocatedAndReturnLatest(){
  val configFile=File(c.getExternalFilesDir(null),"qa-chat-position.json");val config=JSONObject(configFile.readText());configFile.delete();val api=ArchiveApi(c)
  val me=runBlocking{api.login(config.getString("name"),config.getString("password"))};assertTrue(me.isTest);val caps=runBlocking{api.capabilities()};val groupId=config.getString("groupId");assertEquals(caps.assignmentGroupId,groupId)
  val latest=jsonRows(runBlocking{api.call("/social/conversations/$groupId/messages")}.getJSONArray("items")).last().getString("text");val targetText=config.getString("firstText");assertNotSame(latest,targetText)
  val consumed=java.util.concurrent.atomic.AtomicBoolean(false);val target=PushTarget(me.id,groupId,config.getString("firstMessageId"),"qa-initial-position-notice")
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(api,me,groupId,"技术测试群",false,caps,notificationTarget=target,onNotificationConsumed={consumed.set(true)}){}}}}
  repeat(120){if(targetText !in visibleTexts()||!consumed.get())SystemClock.sleep(100)}
  assertTrue("Notification opens original older message",targetText in visibleTexts());assertTrue(consumed.get());proof("chat-notification-target")
  var n:AccessibilityNodeInfo?=instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().last{it.text?.toString()=="回到最新消息"};while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK))break;n=n.parent}
  repeat(100){if(latest !in visibleTexts())SystemClock.sleep(50)};assertTrue(latest in visibleTexts());repeat(10){assertTrue(latest in visibleTexts());SystemClock.sleep(25)};proof("chat-return-latest")
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};ArchiveApi(c).clearSession();super.tearDown()}
}
