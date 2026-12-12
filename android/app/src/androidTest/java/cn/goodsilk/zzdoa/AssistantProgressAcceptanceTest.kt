package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
/** Synthetic progress only: no real group messages or model calls. */
class AssistantProgressAcceptanceTest:InstrumentationTestCase(){
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 fun testGenerationStageElapsedAndStaleState(){
  val at="2026-10-22T00:00:06.000Z";val row=JSONObject().put("name","自在拾光").put("stage","generating").put("text","正在根据资料组织回答").put("live",true).put("startedAt","2026-10-22T00:00:00.000Z").put("heartbeatAt","2026-10-22T00:00:05Z")
  assertEquals(8L,assistantProgressView(row,at,2000).elapsedSeconds);assertTrue(assistantProgressView(row,at,2000).live);assertFalse(assistantProgressView(row,at,12000).live)
  val c=instrumentation.targetContext;ArchiveApi(c).clearSession();activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  val generation=JSONObject().put("serverTime",at).put("items",JSONArray().put(row))
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.fillMaxSize().systemBarsPadding()){Text("自在队全员群",Modifier.padding(16.dp));AssistantContextBar("自在拾光",generation,SystemClock.elapsedRealtime()) {}}}}}
  instrumentation.waitForIdleSync();for(i in 0 until 100){if(nodes().any{it.text?.toString()?.contains("正在根据资料组织回答")==true})break;SystemClock.sleep(100)}
  assertTrue(nodes().any{it.text?.toString()?.contains("正在根据资料组织回答")==true});assertTrue(nodes().any{it.text?.toString()?.contains("已等待")==true});assertTrue(nodes().any{it.text?.toString()=="结束"})
  val f=File(c.getExternalFilesDir(null),"test-evidence/assistant-progress.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
 }
 override fun tearDown(){activity?.finish();super.tearDown()}
}
