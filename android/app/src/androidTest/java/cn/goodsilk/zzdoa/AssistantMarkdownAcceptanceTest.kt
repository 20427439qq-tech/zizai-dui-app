package cn.goodsilk.zzdoa

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.os.Build
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.io.File

class AssistantMarkdownAcceptanceTest:InstrumentationTestCase(){
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun render(width:Int,fontScale:Float,name:String){
  val c=instrumentation.targetContext;ArchiveApi(c).clearSession()
  val doc=JSONObject(instrumentation.context.assets.open("assistant-markdown.json").bufferedReader().readText())
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{val density=LocalDensity.current;CompositionLocalProvider(LocalDensity provides Density(density.density,fontScale)){Column(Modifier.width(width.dp).padding(10.dp)){Text("合成排版验收 · 不连接正式服务器");AssistantMarkdownText(doc,"synthetic-peer")}}}}}
  instrumentation.waitForIdleSync()
  for(attempt in 0 until 50){if(nodes().any{it.text?.toString()?.contains("乐捐已到账")==true})break;SystemClock.sleep(100)}
  val texts=nodes().mapNotNull{it.text?.toString()};val all=texts.joinToString("\n")
  for(expected in listOf("乐捐已到账","1,000.00元","12,800.00元","已收款","工作计划","@合成队友"))assertTrue("Missing $expected in $all",all.contains(expected))
  assertFalse(all.contains("**"));assertFalse(all.contains("##"))
  val f=File(c.getExternalFilesDir(null),"assistant-markdown-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}
 }
 fun testHeadingsAmountsAndListsRenderWithoutMarkdownDelimiters(){render(360,1f,"normal")}
 fun testNarrowScreenAndLargerTextRemainReadable(){render(320,1.3f,"narrow-large-text")}
 fun testArticleLinkUsesOaCallbackInsteadOfDefaultBrowser(){
  val c=instrumentation.targetContext;ArchiveApi(c).clearSession();val captured=java.util.concurrent.atomic.AtomicReference<String>("")
  val url="https://zzd.goodsilk.cn/awards.html?id=12345678-abcd-1234-abcd-123456789012"
  val document=JSONObject().put("blocks",org.json.JSONArray().put(JSONObject().put("kind","paragraph").put("runs",org.json.JSONArray().put(JSONObject().put("text","合成文章入口").put("url",url)))))
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Box(Modifier.padding(top=80.dp)){AssistantMarkdownText(document,"synthetic",onOpenLink={captured.set(it)})}}}};instrumentation.waitForIdleSync();SystemClock.sleep(400)
  val node=nodes().first{it.text?.toString()=="合成文章入口"};val rect=android.graphics.Rect();node.getBoundsInScreen(rect);val now=SystemClock.uptimeMillis()
  for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)){val event=android.view.MotionEvent.obtain(now,now,action,rect.exactCenterX(),rect.exactCenterY(),0);instrumentation.uiAutomation.injectInputEvent(event,true);event.recycle()}
  for(n in 0 until 30){if(captured.get()==url)break;SystemClock.sleep(100)};assertEquals(url,captured.get())
 }
 override fun tearDown(){activity?.finish();super.tearDown()}
}
