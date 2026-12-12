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

class ChatChromeAcceptanceTest:InstrumentationTestCase(){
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
 fun testSearchAndHomeworkBarScrollTogether(){
  val file=File(c.getExternalFilesDir(null),"qa-chat-scroll.json");val cfg=JSONObject(file.readText());file.delete()
  val client=ArchiveApi(c);api=client
  val me=runBlocking{client.login(cfg.getString("name"),cfg.getString("password"))};assertTrue(me.isTest)
  val caps=runBlocking{client.capabilities()};assertEquals(cfg.getString("groupId"),caps.assignmentGroupId)
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(client,me,caps.assignmentGroupId,"自在队全员群",false,caps){}}}}
  await("搜索");await("私聊");await("计划");await("输入消息");SystemClock.sleep(1400);proof("chrome-visible")
  repeat(2){
   drag(.75f,.40f);assertNull("Search hidden",find("搜索"));assertNull("Private shortcut hidden",find("私聊"));assertNull("Homework hidden",find("计划"));await("输入消息");proof("chrome-hidden-$it")
   drag(.40f,.75f);await("搜索");await("私聊");await("计划");await("输入消息");proof("chrome-revealed-$it")
  }
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};api?.let{runBlocking{runCatching{it.logout()}}};super.tearDown()}
}
