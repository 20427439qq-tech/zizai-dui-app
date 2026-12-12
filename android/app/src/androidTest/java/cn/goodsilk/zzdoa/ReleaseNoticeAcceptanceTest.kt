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
import android.graphics.Bitmap
class ReleaseNoticeAcceptanceTest:InstrumentationTestCase(){
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> =listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun await(s:String):AccessibilityNodeInfo{repeat(100){nodes().firstOrNull{it.text?.toString()==s}?.let{return it};SystemClock.sleep(100)};throw AssertionError("Missing $s")}
 fun testVerifiedUpgradeNoticeOpensExactReleaseAndReturnsToChat(){
  val c=instrumentation.targetContext;ArchiveApi(c).clearSession();activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  val row=JSONObject().put("senderIsBot",true).put("releaseNotice",JSONObject().put("platform","android").put("versionName","0.9.42").put("versionCode",54).put("publishedAt","2026-10-20T01:00:00Z").put("releaseNotes",JSONArray().put("合成升级说明：同版只通知一次。")))
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.fillMaxSize().padding(top=50.dp)){Text("合成全员群");ChatReleaseNotice(row)}}}};instrumentation.waitForIdleSync()
  var n:AccessibilityNodeInfo?=await("查看升级说明");while(n!=null&&!n.isClickable)n=n.parent;assertTrue(n!!.performAction(AccessibilityNodeInfo.ACTION_CLICK));await("升级说明");await("APK v0.9.42");await("• 合成升级说明：同版只通知一次。")
  val f=File(c.getExternalFilesDir(null),"release-notice-evidence/details.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}
  n=await("返回");while(n!=null&&!n.isClickable)n=n.parent;assertTrue(n!!.performAction(AccessibilityNodeInfo.ACTION_CLICK));await("合成全员群");await("查看升级说明")
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};super.tearDown()}
}
