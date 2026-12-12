package cn.goodsilk.zzdoa
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import java.io.File
class ReleaseCountAcceptanceTest:InstrumentationTestCase(){
 private var activity:MainActivity?=null
 private fun all(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> =listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::all).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::all).orEmpty().filter{it.isVisibleToUser}}
 private fun await(text:String):AccessibilityNodeInfo{repeat(100){nodes().firstOrNull{it.text?.toString()==text}?.let{return it};SystemClock.sleep(100)};throw AssertionError("Missing $text")}
 fun testHeaderCountAndPinnedLayout(){
  val c=instrumentation.targetContext
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{VersionNotesScreen{}}}}
  instrumentation.waitForIdleSync()
  assertEquals(49,ReleaseNotes.entries(c).size)
  await("当前版本 v${BuildConfig.VERSION_NAME}")
  val title=Rect().also{await("版本说明").getBoundsInScreen(it)}
  val count=Rect().also{await("第 48 次更新").getBoundsInScreen(it)}
  assertTrue("Count must be on title's right",count.left>=title.right)
  assertTrue("Same header line",kotlin.math.abs(count.centerY()-title.centerY())<title.height())
  val screen=instrumentation.uiAutomation.takeScreenshot()
  assertTrue("Count within screen",count.right<=screen.width)
  val out=File(c.getExternalFilesDir(null),"release-count-evidence").apply{mkdirs()}
  File(out,"header.png").outputStream().use{screen.compress(Bitmap.CompressFormat.PNG,100,it)}
  File(out,"header-nodes.txt").writeText(nodes().joinToString("\n"){"${it.text}|${it.contentDescription}"})
  val scroll=nodes().first{it.isScrollable}
  assertTrue(scroll.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))
  SystemClock.sleep(300)
  val after=Rect().also{await("第 48 次更新").getBoundsInScreen(it)}
  assertEquals(count,after)
  File(out,"scrolled.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};super.tearDown()}
}
