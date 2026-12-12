package cn.goodsilk.zzdoa

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import android.graphics.Rect
import java.io.File
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Base64
import org.json.JSONObject
import org.json.JSONArray

/** Synthetic native rendering only; no credentials, network or real group data. */
class BridgeImageQuoteAcceptanceTest:InstrumentationTestCase(){
 private var activity:BridgePresentationFixtureActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> =listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 fun testImportedRecallNoticeIsCenteredWithoutSenderBubble(){
  val c=instrumentation.targetContext
  activity=instrumentation.startActivitySync(Intent(c,BridgePresentationFixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as BridgePresentationFixtureActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ChatSourceSystemNotice(bridgeSystemNotice("system","\"来源昵称\" 撤回了一条消息","来源昵称","正式姓名")!!)}}}
  repeat(40){if(nodes().none{it.text?.toString()=="\"正式姓名\" 撤回了一条消息"})SystemClock.sleep(100)}
  val all=nodes();val bounds=Rect();all.single{it.text?.toString()=="\"正式姓名\" 撤回了一条消息"}.getBoundsInScreen(bounds)
  val screenshot=instrumentation.uiAutomation.takeScreenshot()
  assertTrue(kotlin.math.abs(bounds.centerX()-screenshot.width/2)<=2)
  assertFalse(all.any{it.contentDescription?.toString()?.startsWith("头像")==true})
 }
 fun testSearchPreviewUsesTheSameCapturedGlyphPixels(){
  val c=instrumentation.targetContext
  activity=instrumentation.startActivitySync(Intent(c,BridgePresentationFixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as BridgePresentationFixtureActivity
  val bitmap=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.BLUE)}
  val bytes=ByteArrayOutputStream().also{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}.toByteArray()
  val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
  val visual=JSONObject().put("version",1).put("kind","captured_inline_emoji").put("runs",JSONArray().put(JSONObject().put("kind","text").put("text","原文"))
   .put(JSONObject().put("kind","glyph").put("width",32).put("height",32).put("sha256",hash).put("pngBase64",Base64.getEncoder().encodeToString(bytes))))
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{SearchHighlightedText("原文\ufffc","原文",sourceVisualBody=visual)}}}
  repeat(40){if(nodes().none{it.contentDescription?.toString()=="微信原生表情"})SystemClock.sleep(100)}
  val bounds=Rect();nodes().single{it.contentDescription?.toString()=="微信原生表情"}.getBoundsInScreen(bounds)
  // Accessibility can be ready one frame before the new activity finishes its fade-in.
  var pixel=0
  for(attempt in 0 until 40){
   instrumentation.waitForIdleSync()
   pixel=instrumentation.uiAutomation.takeScreenshot().getPixel(bounds.centerX(),bounds.centerY())
   if(pixel==android.graphics.Color.BLUE)break
   SystemClock.sleep(100)
  }
  assertEquals(android.graphics.Color.BLUE,pixel)
 }
 fun testWideCapturedGlyphKeepsOriginalAspectWithinOneTextEm(){
  val c=instrumentation.targetContext
  activity=instrumentation.startActivitySync(Intent(c,BridgePresentationFixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as BridgePresentationFixtureActivity
  val bitmap=Bitmap.createBitmap(40,20,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.GREEN)}
  val bytes=ByteArrayOutputStream().also{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}.toByteArray()
  val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
  val visual=JSONObject().put("version",1).put("kind","captured_inline_emoji").put("runs",JSONArray()
   .put(JSONObject().put("kind","text").put("text","握手"))
   .put(JSONObject().put("kind","glyph").put("width",40).put("height",20).put("sha256",hash).put("pngBase64",Base64.getEncoder().encodeToString(bytes))))
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{MentionMessageText("握手\ufffc",null,"synthetic",sourceVisualBody=visual)}}}
  repeat(40){if(nodes().none{it.contentDescription?.toString()=="微信原生表情"})SystemClock.sleep(100)}
  val bounds=Rect();nodes().single{it.contentDescription?.toString()=="微信原生表情"}.getBoundsInScreen(bounds)
  assertTrue("native glyph must not grow to two text em",maxOf(bounds.width(),bounds.height())<=1.2f*16*c.resources.displayMetrics.scaledDensity+1)
  assertTrue(kotlin.math.abs(bounds.width().toFloat()/bounds.height()-2f)<.1f)
 }
 fun testCapturedNativeGlyphStaysInlineBetweenOriginalText(){
  val c=instrumentation.targetContext
  activity=instrumentation.startActivitySync(Intent(c,BridgePresentationFixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as BridgePresentationFixtureActivity
  val bitmap=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.rgb(34,153,68))}
  val bytes=ByteArrayOutputStream().also{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}.toByteArray()
  val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
  val visual=JSONObject().put("version",1).put("kind","captured_inline_emoji").put("runs",JSONArray()
   .put(JSONObject().put("kind","text").put("text","保留原文"))
   .put(JSONObject().put("kind","glyph").put("width",32).put("height",32).put("sha256",hash).put("pngBase64",Base64.getEncoder().encodeToString(bytes)))
   .put(JSONObject().put("kind","text").put("text","后半句")))
  assertEquals(3,capturedGlyphRuns("保留原文\ufffc后半句",visual)!!.size)
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{MentionMessageText("保留原文\ufffc后半句",null,"synthetic",sourceVisualBody=visual)}}}
  repeat(40){if(nodes().none{it.contentDescription?.toString()=="微信原生表情"})SystemClock.sleep(100)}
  val image=nodes().single{it.contentDescription?.toString()=="微信原生表情"};val bounds=Rect();image.getBoundsInScreen(bounds)
  assertTrue(bounds.width()>0&&bounds.height()>0)
  val screenshot=instrumentation.uiAutomation.takeScreenshot()
  assertEquals(android.graphics.Color.rgb(34,153,68),screenshot.getPixel(bounds.centerX(),bounds.centerY()))
  assertTrue(nodes().any{it.text?.toString()?.contains("保留原文")==true&&it.text?.toString()?.contains("后半句")==true})
  val f=File(c.getExternalFilesDir(null),"bridge-image-quote-proof/native-glyph-inline.png");f.parentFile!!.mkdirs();f.outputStream().use{screenshot.compress(Bitmap.CompressFormat.PNG,100,it)}
 }
 fun testImageQuoteUsesBuiltInNameAndOriginalThumbnail(){
  val c=instrumentation.targetContext
  activity=instrumentation.startActivitySync(Intent(c,BridgePresentationFixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as BridgePresentationFixtureActivity
  val bitmap=Bitmap.createBitmap(20,10,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.GREEN)}
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column{
   Text("这是昨天的统计图")
   ChatQuotedMessageFrame("谢示例","",true,"ABCD",true,bitmap,""){}
  }}}}
  repeat(40){if(nodes().none{it.contentDescription?.toString()=="引用原图缩略图"})SystemClock.sleep(100)}
  val all=nodes();val labels=all.mapNotNull{it.text?.toString()}
  assertTrue(labels.contains("谢示例："));assertTrue(labels.contains("这是昨天的统计图"))
  assertFalse(labels.any{it.contains("ABCD")||it.contains("09+")||it.contains("附件消息")})
  assertEquals(1,all.count{it.contentDescription?.toString()=="引用原图缩略图"})
  val f=File(c.getExternalFilesDir(null),"bridge-image-quote-proof/native.png");f.parentFile!!.mkdirs()
  f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}
 }
 fun testSourceVideoLabelKeepsActualTechnicalDuration(){
  val c=instrumentation.targetContext
  activity=instrumentation.startActivitySync(Intent(c,BridgePresentationFixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as BridgePresentationFixtureActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column{
   Text("技术时长：186.478秒")
   ChatMediaPreview(ChatVisualMedia("合成视频","video",186478,720,1280,"3:07"),null,"",176f){}
  }}}}
  repeat(40){if(nodes().none{it.text?.toString()=="3:07"})SystemClock.sleep(100)}
  val labels=nodes().mapNotNull{it.text?.toString()}
  assertTrue(labels.contains("3:07"));assertFalse(labels.contains("3:06"));assertTrue(labels.contains("技术时长：186.478秒"))
  val f=File(c.getExternalFilesDir(null),"bridge-image-quote-proof/video-label.png");f.parentFile!!.mkdirs()
  f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}
 }
 fun testChangedPreviewHashRefreshesOpenCard(){
  val c=instrumentation.targetContext
  activity=instrumentation.startActivitySync(Intent(c,BridgePresentationFixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as BridgePresentationFixtureActivity
  val green=Bitmap.createBitmap(20,10,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.GREEN)}
  val blue=Bitmap.createBitmap(20,10,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.BLUE)}
  var revision by mutableStateOf("old-preview-hash")
  var loads=0
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{
   val shown by rememberChatPreview<Bitmap>("same-original-id","same-original-hash","same-member",true,revision){loads++;if(revision=="old-preview-hash")green else blue}
   ChatQuotedMessageFrame("谢示例","",true,"ABCD",true,shown,""){}
  }}}
  repeat(40){if(nodes().none{it.contentDescription?.toString()=="引用原图缩略图"})SystemClock.sleep(100)}
  instrumentation.runOnMainSync{revision="corrected-preview-hash"}
  repeat(40){if(loads!=2||nodes().none{it.contentDescription?.toString()=="引用原图缩略图"})SystemClock.sleep(100)}
  assertEquals(2,loads)
  val image=nodes().single{it.contentDescription?.toString()=="引用原图缩略图"};val bounds=Rect();image.getBoundsInScreen(bounds)
  val screenshot=instrumentation.uiAutomation.takeScreenshot();assertEquals(android.graphics.Color.BLUE,screenshot.getPixel(bounds.centerX(),bounds.centerY()))
  val f=File(c.getExternalFilesDir(null),"bridge-image-quote-proof/refreshed-preview.png");f.parentFile!!.mkdirs();f.outputStream().use{screenshot.compress(Bitmap.CompressFormat.PNG,100,it)}
 }
 override fun tearDown(){activity?.let{instrumentation.runOnMainSync{it.finish()}};super.tearDown()}
}
