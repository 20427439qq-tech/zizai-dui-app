package cn.goodsilk.zzdoa

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.graphics.Rect
import android.test.InstrumentationTestCase
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

class ChatSearchAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private var api:ArchiveApi?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(android.os.Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun find(text:String)=nodes().lastOrNull{it.text?.toString()==text||it.contentDescription?.toString()==text}
 private fun await(text:String):AccessibilityNodeInfo{repeat(150){find(text)?.let{return it};SystemClock.sleep(100)};throw AssertionError("Missing $text")}
 private fun tap(text:String){var n:AccessibilityNodeInfo?=await(text);while(n!=null){if(n.isClickable&&n.isEnabled&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){SystemClock.sleep(180);return};n=n.parent};throw AssertionError("Not clickable $text")}
 private fun rect(n:AccessibilityNodeInfo)=Rect().apply{n.getBoundsInScreen(this)}
 private fun setQuery(value:String){val input=nodes().lastOrNull{it.isEditable}?:throw AssertionError("No search field");assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value)}))}
 private fun proof(name:String){val f=File(c.getExternalFilesDir(null),"test-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 private fun drag(from:Float,to:Float){val width=c.resources.displayMetrics.widthPixels;val height=c.resources.displayMetrics.heightPixels;val start=SystemClock.uptimeMillis();fun event(action:Int,at:Long,y:Float){val e=MotionEvent.obtain(start,at,action,width*.5f,height*y,0);instrumentation.uiAutomation.injectInputEvent(e,true);e.recycle()};event(MotionEvent.ACTION_DOWN,start,from);for(i in 1..15){SystemClock.sleep(16);event(MotionEvent.ACTION_MOVE,SystemClock.uptimeMillis(),from+(to-from)*i/15f)};event(MotionEvent.ACTION_UP,SystemClock.uptimeMillis(),to);SystemClock.sleep(350)}
 fun test01GroupHeaderSearchHistoryAndInfo(){
  val file=File(c.getExternalFilesDir(null),"qa-chat-search.json");val cfg=JSONObject(file.readText());file.delete()
  val client=ArchiveApi(c);api=client;val me=runBlocking{client.login(cfg.getString("name"),cfg.getString("password"))};assertTrue(me.isTest);val caps=runBlocking{client.capabilities()};val gid=cfg.getString("groupId");assertEquals(gid,caps.assignmentGroupId)
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{val density=LocalDensity.current;CompositionLocalProvider(LocalDensity provides Density(density.density,cfg.optDouble("fontScale",1.0).toFloat())){ConversationDialog(client,me,gid,"自在队全员群",false,caps){}}}}}
  await("搜索");await(cfg.getString("lastText"));val header=rect(await("自在队全员群"));assertTrue("Group title centered",kotlin.math.abs(header.exactCenterX()-c.resources.displayMetrics.widthPixels/2f)<10*c.resources.displayMetrics.density);proof("group-header-search")
  assertNull(find(cfg.getString("oldText")))
  tap("搜索");await("查找聊天内容");setQuery(cfg.getString("keyword"));await(cfg.getString("oldText"));proof("search-old-result");tap("定位消息  ›");await("回到最新消息");val target=await(cfg.getString("oldText"));proof("search-located")
  val image=instrumentation.uiAutomation.takeScreenshot();val area=rect(target);var pixels=0;for(x in area.left.coerceAtLeast(0) until area.right.coerceAtMost(image.width)){for(y in area.top.coerceAtLeast(0) until area.bottom.coerceAtMost(image.height)){val color=image.getPixel(x,y);if(android.graphics.Color.red(color)>245&&android.graphics.Color.green(color) in 205..240&&android.graphics.Color.blue(color) in 140..200)pixels++}};assertTrue("Keyword has gold highlight",pixels>20)
  await("私聊");await("计划")
  drag(.75f,.40f);assertNull(find("搜索"));assertNull(find("私聊"));assertNull(find("计划"));proof("search-hidden-after-up");drag(.40f,.75f);await("搜索");await("私聊");await("计划");proof("search-revealed-after-down")
  tap("群聊信息");await("聊天信息");await("群公告");assertNotNull(find("查找聊天内容"));assertNotNull(find("图片、视频与文件"));assertTrue(nodes().none{it.text?.toString() in listOf("添加成员","退出群聊","群二维码","群昵称","置顶聊天")});proof("group-info")
  tap("群公告");await("群公告");tap("返回");await("聊天信息")
  tap("查找聊天内容");await("查找聊天内容");tap("文档");setQuery(cfg.getString("fileKeyword"));await(cfg.getString("fileName"));proof("search-document-result");tap("定位消息  ›");await("回到最新消息");await(cfg.getString("fileName"));proof("search-document-located")
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};api?.let{runBlocking{runCatching{it.logout()}}};super.tearDown()}
}
