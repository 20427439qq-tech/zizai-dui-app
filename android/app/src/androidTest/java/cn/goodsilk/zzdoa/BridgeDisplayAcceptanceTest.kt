package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.io.File
/** Static native rendering only: no accounts, network, messages or financial writes. */
class BridgeDisplayAcceptanceTest:InstrumentationTestCase(){
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> =listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 fun testSharedTimeAndDirectoryAvatar(){
  val c=instrumentation.targetContext
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  val now=Instant.parse("2026-10-27T10:00:00Z")
  val stamps=listOf(ChatTimelineStamp("2026-10-27T17:17:00+08:00","zizai","label-1717"),ChatTimelineStamp("2026-10-27T17:17:00+08:00","zizai","label-1717"),ChatTimelineStamp("2026-10-27T17:17:00+08:00","zizai","label-1717"),ChatTimelineStamp("2026-10-27T17:33:00+08:00","zizai","label-1733"))
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
   Text("自在队全员群")
   stamps.forEachIndexed{i,s->chatTimelineLabel(s,stamps.getOrNull(i-1),now)?.let{Text(it)};ChatMessageFrame(false,listOf("周甲乙","吴示例","曹示例","周甲乙")[i],false,false,{}){Text(listOf("测试资料是这一版吗","对","这是一份测试文档","计划在测试群里分享样稿")[i])}}
   Text("私聊目录中的同一头像");Avatar("周甲乙",36)
  }}}}
  repeat(80){if(nodes().count{it.text?.toString()=="17:33"}!=1)SystemClock.sleep(100)}
  val labels=nodes().mapNotNull{it.text?.toString()};assertEquals(1,labels.count{it=="17:17"});assertEquals(1,labels.count{it=="17:33"});assertTrue(labels.containsAll(listOf("周甲乙","吴示例","曹示例")));assertFalse(labels.any{it.contains("微信原时间")||it.contains("学习委员")||it.contains("聊天段时间")});assertTrue(labels.contains("甲乙"))
  val f=File(c.getExternalFilesDir(null),"bridge-display-proof/native.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
 }
 override fun tearDown(){activity?.let{instrumentation.runOnMainSync{it.finish()}};super.tearDown()}
}
