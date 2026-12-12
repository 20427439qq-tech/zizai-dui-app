package cn.goodsilk.zzdoa

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

/** Uses only the dedicated isTest account and its configured test group on the real HTTPS site. */
class ChatLiveActionsAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes()=instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty()
 private fun find(s:String)=nodes().lastOrNull{it.isVisibleToUser&&(it.text?.toString()==s||it.contentDescription?.toString()==s)}
 private fun await(s:String):AccessibilityNodeInfo{repeat(120){find(s)?.let{return it};SystemClock.sleep(100)};proof("live-failed");error("Missing chat control: $s")}
 private fun tap(s:String){repeat(60){var n:AccessibilityNodeInfo?=await(s);while(n!=null){if(n.isEnabled&&n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();SystemClock.sleep(250);return};n=n.parent};SystemClock.sleep(100)};error("Not clickable: $s")}
 private fun longPress(s:String){await(s);var n:AccessibilityNodeInfo?=nodes().firstOrNull{it.isVisibleToUser&&(it.text?.toString()==s||it.contentDescription?.toString()==s)};while(n!=null){if(n.isLongClickable&&n.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)){await("消息操作菜单");return};n=n.parent};error("Not long clickable: $s")}
 private fun proof(name:String){val f=File(c.getExternalFilesDir(null),"test-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 private fun editField(last:Boolean=false):AccessibilityNodeInfo {repeat(70){val fields=nodes().filter{it.isEditable};if(fields.isNotEmpty())return if(last)fields.last()else fields.first();SystemClock.sleep(100)};proof("live-missing-editor");error("Editable field not ready")}
 private fun stage(s:String){File(c.getExternalFilesDir(null),"test-evidence/live-stage.txt").writeText(s)}
 private fun waitUntil(block:()->Boolean){repeat(100){if(block())return;SystemClock.sleep(150)};assertTrue(block())}
 fun test01LiveGroupActions(){
  val configFile=File(c.getExternalFilesDir(null),"qa-chat-composer.json");val config=JSONObject(configFile.readText());configFile.delete()
  val api=ArchiveApi(c);val me=runBlocking{api.login(config.getString("name"),config.getString("password"))};assertTrue("Never test formal group",me.isTest)
  val groupId=config.getString("groupId");val caps=runBlocking{api.capabilities()};assertEquals(caps.assignmentGroupId,groupId)
  val group=runBlocking{api.call("/social/groups/$groupId")};assertTrue(jsonRows(group.getJSONArray("members")).any{it.getString("memberId")==me.id})
  val path="/social/conversations/$groupId";val seed="技术测试·菜单与编号·"+System.currentTimeMillis();val sent=runBlocking{api.call("$path/messages","POST",requestData().put("text",seed))};val mid=sent.getString("messageId");val code=sent.getString("messageCode")
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(api,me,groupId,group.getString("name"),false,caps){}}}};await(seed)
  longPress(seed);proof("live-message-menu");tap("编号");val clip=c.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString();assertEquals(code,clip)
  longPress(seed);tap("引用");val reply="技术测试·引用回复·"+System.currentTimeMillis();val input=editField();val b=Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,reply);assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b));tap("发送");await(reply)
  fun rows()=runBlocking{api.call("$path/messages")}.getJSONArray("items")
  stage("quote-server-receipt");waitUntil{jsonRows(rows()).any{it.optString("text")==reply}};val posted=jsonRows(rows()).first{it.optString("text")==reply};assertEquals(mid,posted.getJSONObject("reply").getString("messageId"));proof("live-quote-sent")
  longPress(seed);tap("收藏");waitUntil{jsonRows(runBlocking{api.call("/social/favorites")}.getJSONArray("items")).any{it.getString("messageId")==mid}}
  proof("live-favorite-saved")
  longPress(reply);tap("删除");await("删除1条消息？");tap("删除");waitUntil{jsonRows(rows()).none{it.getString("messageId")==posted.getString("messageId")}};assertTrue(jsonRows(rows()).any{it.getString("messageId")==mid});proof("live-personal-delete")
  longPress(seed);tap("转发");await("转发消息");tap(group.getString("name"));await("转发给${group.getString("name")}？");tap("转发");waitUntil{jsonRows(rows()).any{it.optJSONObject("forward")?.optString("messageId")==mid}}
  longPress(seed);tap("多选");await("1/50");proof("live-multiselect");tap("取消")
  // Header shortcuts were deliberately removed; the member picker remains the AI entry.
  stage("member-picker-input");val field=editField();val q=Bundle();q.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"@");assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,q));await("选择提醒的人")
  stage("member-picker-search");val search=editField(true);val filter=Bundle();filter.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"自在");assertTrue(search.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,filter));await("选择提醒自在拾光");await("选择提醒自在账房");proof("live-ai-member-picker");tap("关闭人员选择")


 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};ArchiveApi(c).clearSession();super.tearDown()}
}
