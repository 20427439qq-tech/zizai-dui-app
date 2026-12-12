package cn.goodsilk.zzdoa

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Exercises the shared real attachment/frame layout with mixed text and unequal media widths. */
class MediaAlignmentAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private fun all(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::all).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::all).orEmpty().filter{it.isVisibleToUser}}
 private fun bounds(name:String):Rect{repeat(60){nodes().firstOrNull{it.contentDescription?.toString()=="查看附件：$name"}?.let{return Rect().also(it::getBoundsInScreen)};SystemClock.sleep(100)};throw AssertionError("Missing media $name")}
 fun test01OwnMediaRightOthersLeftInGroupAndDirect(){
  ArchiveApi(c).clearSession();val api=ArchiveApi(c)
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  val evidence=File(c.getExternalFilesDir(null),"test-evidence").apply{mkdirs()};val results=JSONArray()
  for(group in listOf(true,false)){
   instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.fillMaxSize().background(Color(0xFFF6F7FA)).padding(horizontal=10.dp,vertical=24.dp),verticalArrangement=Arrangement.spacedBy(18.dp)){
    Text(if(group)"群聊媒体对齐验收"else "私聊媒体对齐验收")
    for(mine in listOf(true,false))ChatMessageFrame(mine,if(mine)"我"else "对方",false,false,{},chrome=ChatBubbleChrome.Media,readCount=0,group=group){
     Text("这是一条包含文字、不同宽度图片和视频的合成消息")
     ChatAttachmentCard(Asset(if(mine)"own-image"else "other-image",if(mine)"自己图片.jpg"else "对方图片.jpg","image/jpeg",100,"synthetic","chat_attachment","archived",null,720,1280),api,mine)
     ChatAttachmentCard(Asset(if(mine)"own-video"else "other-video",if(mine)"自己视频.mp4"else "对方视频.mp4","video/mp4",100,"synthetic","chat_attachment","archived",null,1280,720,12000),api,mine)
    }
   }}}};instrumentation.waitForIdleSync();SystemClock.sleep(350)
   val ownImage=bounds("自己图片.jpg");val ownVideo=bounds("自己视频.mp4");val otherImage=bounds("对方图片.jpg");val otherVideo=bounds("对方视频.mp4");val mid=c.resources.displayMetrics.widthPixels/2
   File(evidence,if(group)"group-media-alignment.png"else "direct-media-alignment.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}
   results.put(JSONObject().put("group",group).put("ownImage",ownImage.toShortString()).put("ownVideo",ownVideo.toShortString()).put("otherImage",otherImage.toShortString()).put("otherVideo",otherVideo.toShortString()))
   File(evidence,"media-alignment.json").writeText(results.toString(2))
   assertTrue("Own picture and video must share the right edge",kotlin.math.abs(ownImage.right-ownVideo.right)<=2)
   assertTrue("Other picture and video must share the left edge",kotlin.math.abs(otherImage.left-otherVideo.left)<=2)
   assertTrue("Own media must be next to the right-side avatar",ownImage.right>mid&&ownVideo.right>mid)
   assertTrue("Other media must be next to the left-side avatar",otherImage.left<mid&&otherVideo.left<mid)
  }
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};ArchiveApi(c).clearSession();super.tearDown()}
}
