package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.io.File
class LinkCardAcceptanceTest:InstrumentationTestCase(){
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> =listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun tap(label:String,long:Boolean=false){var found:AccessibilityNodeInfo?=null;for(i in 0 until 100){found=nodes().firstOrNull{it.contentDescription?.toString()?.contains(label)==true};if(found!=null)break;SystemClock.sleep(100)};var n=found?:throw AssertionError("Missing $label; "+nodes().joinToString{"${it.text}/${it.contentDescription}"});while(if(long)!n.isLongClickable else !n.isClickable){n=n.parent?:throw AssertionError("No clickable card ancestor")};assertTrue(n.performAction(if(long)AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK));instrumentation.waitForIdleSync()}
 fun testCardWholeAreaClickFallbackAndLongPressPreserveMessageActions(){val c=instrumentation.targetContext;ArchiveApi(c).clearSession();val a=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  try{instrumentation.runOnMainSync{a.setContent{ZzdTheme{var action by remember{mutableStateOf("未操作")};Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(18.dp)){Text("合成链接卡片验收");ChatMessageFrame(true,"合成队友",false,false,{},chrome=ChatBubbleChrome.File){ChatLinkCard("https://example.com/article",JSONObject().put("title","读书交流：给每个人发言的机会").put("description","一个简短的交流安排，让分享更轻松。").put("source","阅读手记"),onClick={action="已打开：https://example.com/article"},onLongPress={action="复制链接 · 转发 · 收藏 · 撤回"})};ChatMessageFrame(false,"合成队友",false,false,{},chrome=ChatBubbleChrome.File){ChatLinkCard("https://unavailable.example/article",null,onClick={action="降级仍能打开"},onLongPress={action="消息菜单"})};Text(action)}}}};instrumentation.waitForIdleSync();SystemClock.sleep(500)
   tap("打开链接：读书交流：给每个人发言的机会");assertTrue(nodes().any{it.text?.toString()=="已打开：https://example.com/article"});tap("打开链接：网页链接");assertTrue(nodes().any{it.text?.toString()=="降级仍能打开"});tap("打开链接：读书交流：给每个人发言的机会",true);assertTrue(nodes().any{it.text?.toString()?.contains("复制链接 · 转发")==true})
   val f=File(c.getExternalFilesDir(null),"test-evidence/link-cards.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
  }finally{a.finish()}
 }
}
