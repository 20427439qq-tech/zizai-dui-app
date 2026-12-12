package cn.goodsilk.zzdoa

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.graphics.Rect
import android.test.InstrumentationTestCase
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.work.WorkManager
import android.app.NotificationManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

class PushRegistrationAcceptanceTest:InstrumentationTestCase(){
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
 fun testSafeFailureStatusAndIndependentLocalNotification(){
  val file=File(c.getExternalFilesDir(null),"qa-push-registration.json");val cfg=JSONObject(file.readText());file.delete()
  val client=ArchiveApi(c);api=client
  val me=runBlocking{client.login(cfg.getString("name"),cfg.getString("password"))};assertTrue(me.isTest)
  createMentionChannel(c);PushStore(c).wantNotifications(true)
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.verticalScroll(rememberScrollState())){PushPermissionControl(client,me,ViewModelProvider(activity!!)[PushModel::class.java])}}}}
  await("重试登记");await("测试本机通知")
  repeat(100){if(nodes().any{it.text?.toString()?.contains("未完成（")==true||it.text?.toString()?.contains("正在等待华为推送令牌")==true})return@repeat;SystemClock.sleep(100)}
  assertTrue("Failure step/error should be readable",nodes().any{it.text?.toString()?.contains("未完成（")==true||it.text?.toString()?.contains("正在等待华为推送令牌")==true})
  tap("测试本机通知");SystemClock.sleep(300)
  val notice=c.getSystemService(NotificationManager::class.java).activeNotifications.single{it.id==90222}
  assertEquals("自在队OA · 本机通知测试",notice.notification.extras.getCharSequence("android.title").toString())
  assertTrue(notice.notification.extras.getCharSequence("android.text").toString().contains("不代表云端推送已接通"));proof("push-registration-diagnostic")
  val store=PushStore(c);store.queueRevocation();WorkManager.getInstance(c).cancelUniqueWork("zzd-push-device-sync");c.getSystemService(NotificationManager::class.java).cancel(90222)
 }
 override fun tearDown(){PushStore(c).wantNotifications(false);WorkManager.getInstance(c).cancelUniqueWork("zzd-push-device-sync");activity?.let{a->instrumentation.runOnMainSync{a.finish()}};api?.let{runBlocking{runCatching{it.logout()}}};super.tearDown()}
}
