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
class AssistantDialogueAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(android.os.Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty()}
 private fun find(s:String)=nodes().lastOrNull{it.isVisibleToUser&&(it.text?.toString()==s||it.contentDescription?.toString()==s)}
 private fun await(s:String):AccessibilityNodeInfo{repeat(180){find(s)?.let{return it};SystemClock.sleep(200)};proof("assistant-failure");throw AssertionError("Missing $s")}
 private fun tap(s:String){var n:AccessibilityNodeInfo?=await(s);while(n!=null){if(n.isEnabled&&n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();SystemClock.sleep(300);return};n=n.parent};throw AssertionError("Not clickable $s")}
 private fun input(text:String){val n=nodes().last{it.isEditable&&it.isVisibleToUser};val b=Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text);assertTrue(n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b))}
 private fun proof(name:String){val f=File(c.getExternalFilesDir(null),"test-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 fun test01DirectoryDirectQuestionAndQuote(){
  val cfg=File(c.getExternalFilesDir(null),"qa-assistant-dialogue.json");val config=JSONObject(cfg.readText());cfg.delete()
  val api=ArchiveApi(c);val me=runBlocking{api.login(config.getString("name"),config.getString("password"))};assertTrue(me.isTest)
  val caps=runBlocking{api.capabilities()};assertEquals(config.getString("groupId"),caps.assignmentGroupId)
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{var chat by remember{mutableStateOf("")};var title by remember{mutableStateOf("")};if(chat.isBlank())DirectoryScreen(api,me,false){id,name->chat=id;title=name}else ConversationDialog(api,me,chat,title,false,caps,onOpenAssistant={id,name->chat=id;title=name}){chat=""}}}}
  await("自在拾光 · AI");await("自在账房 · AI");proof("assistant-directory");tap("自在账房 · AI");await("自在账房")
  input("技术测试：我还欠多少乐捐？");tap("发送");await("技术测试：我还欠多少乐捐？");
  repeat(180){if(nodes().any{it.text?.toString()?.contains("乐捐账本 · 本人")==true})return@repeat;SystemClock.sleep(200)}
  val answer=nodes().firstOrNull{it.isVisibleToUser&&it.text?.toString()?.contains("乐捐账本 · 本人")==true}?:throw AssertionError("No assistant answer")
  proof("assistant-private-answer");var n:AccessibilityNodeInfo?=answer
  while(n!=null){if(n.isLongClickable&&n.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))break;n=n.parent};await("引用");tap("引用");input("再看看哪些项目");tap("发送");await("再看看哪些项目");proof("assistant-private-quote")
  val bot=runBlocking{api.call("/social/assistants")}.getJSONArray("items");val finance=jsonRows(bot).first{it.getString("assistantKey")=="finance"};val dm=runBlocking{api.call("/social/conversations","POST",requestData().put("memberId",finance.getString("memberId")))}.getString("conversationId")
  repeat(80){val rows=jsonRows(runBlocking{api.call("/social/conversations/$dm/messages")}.getJSONArray("items"));if(rows.any{it.optBoolean("senderIsBot")&&it.optJSONObject("reply")!=null})return@repeat;SystemClock.sleep(150)}
  assertTrue(jsonRows(runBlocking{api.call("/social/conversations/$dm/messages")}.getJSONArray("items")).any{it.optString("text")=="再看看哪些项目"&&it.optJSONObject("reply")!=null})
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};ArchiveApi(c).clearSession();super.tearDown()}
}
