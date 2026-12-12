package cn.goodsilk.zzdoa

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.Modifier
import java.io.File

/** Synthetic rendering evidence only; never represents a real WeChat authorization. */
class WeRunAcceptanceTest:InstrumentationTestCase() {
 private var activity:MainActivity?=null
 private val context get()=instrumentation.targetContext
 private fun all(node:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(node)+(0 until node.childCount).flatMap{node.getChild(it)?.let(::all)?:emptyList()}
 private fun find(text:String)=instrumentation.uiAutomation.rootInActiveWindow?.let(::all)?.lastOrNull{it.isVisibleToUser&&it.text?.toString()==text}
 private fun await(text:String,scroll:Boolean=false):AccessibilityNodeInfo {repeat(80){find(text)?.let{return it};if(scroll&&it%5==4)instrumentation.uiAutomation.rootInActiveWindow?.let(::all)?.lastOrNull{it.isScrollable}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);SystemClock.sleep(100)};fail("Missing visible control: $text");throw AssertionError()}
 private fun tap(text:String){var n:AccessibilityNodeInfo?=await(text,true);while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();return};n=n.parent};fail("Not clickable: $text")}
 private fun screenshot(name:String){SystemClock.sleep(300);val dir=File(context.getExternalFilesDir(null),"werun-evidence").apply{mkdirs()};File(dir,"$name.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot()!!.compress(Bitmap.CompressFormat.PNG,100,it)}}
 private fun start(day:WeRunDay,bound:Boolean=false){
  activity=instrumentation.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Box(Modifier.fillMaxSize().systemBarsPadding()){WeRunContent(WeRunState(true,bound,day,emptyList()),false,"","合成样本 · 未连接真实微信",false,"",{}, {
   activity!!.setContent{ZzdTheme{TaskEditor(ArchiveApi(context),Demo.member,Rules.today().toString(),"steps",DraftStore(context),true,Capabilities(),onBack={},onCaptureActive={})}}
  },{},{},{},{})}}}}
  instrumentation.waitForIdleSync()
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};super.tearDown()}
 fun test01MissingReadingAndRetainedScreenshotEntry(){
  start(WeRunDay("2026-10-16",null,null));await("待同步");await("生成5分钟绑定码");assertNull(find("0 步"));screenshot("missing-reading")
  tap("继续截图打卡");await("准备附件");await("选择照片、音视频或文档");screenshot("screenshot-entry-retained")
 }
 fun test02SyncedReadingAndSourceTime(){
  start(WeRunDay("2026-10-16",11001,"2026-10-16T10:20:30Z"),true)
  await("11001 步");await("已达到 10,000 步");await("成功同步时间：2026-10-16 18:20:30");screenshot("synced-synthetic-reading")
 }
 fun test03ActualTaskNavigationKeepsScreenshotUpload(){
  activity=instrumentation.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  tap("查看界面演示");await("输入消息");tap("返回");tap("学习");tap("微信运动验证 · 截图打卡保留")
  await("界面演示不读取微信运动，请使用已指定的验证帐号。")
  tap("继续截图打卡");await("准备附件");await("选择照片、音视频或文档");screenshot("actual-tasks-screenshot-entry")
 }
}
