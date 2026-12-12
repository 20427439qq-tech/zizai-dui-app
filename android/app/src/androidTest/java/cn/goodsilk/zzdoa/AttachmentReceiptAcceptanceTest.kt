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
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File

class AttachmentReceiptAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private fun all(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::all).orEmpty()}
 private fun rect(desc:String):Rect{repeat(30){if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();instrumentation.uiAutomation.rootInActiveWindow?.let(::all)?.firstOrNull{it.contentDescription?.toString()==desc&&it.isVisibleToUser}?.let{return Rect().also(it::getBoundsInScreen)};SystemClock.sleep(100)};throw AssertionError("Missing $desc")}
 fun test01ReceiptTracksAttachmentInsteadOfLongSubmissionText(){
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  val api=ArchiveApi(c);val density=c.resources.displayMetrics.density
  for(group in listOf(true,false))for(read in listOf(0,1)){
   instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.fillMaxSize().padding(horizontal=10.dp,vertical=24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
    for((name,mime,w,h) in listOf(Media("竖图.jpg","image/jpeg",720,1280),Media("视频.mp4","video/mp4",1280,720),Media("文档.docx","application/vnd.openxmlformats-officedocument.wordprocessingml.document",0,0))){
     ChatMessageFrame(true,"我",false,false,{},chrome=ChatBubbleChrome.Media,readCount=read,group=group){
      Text("我已经提交了这一份作业，这是比图片更宽的说明文字")
      ChatAttachmentCard(Asset(name,name,mime,100,"synthetic","chat_attachment","archived",null,w,h,12000),api,true)
     }
    }
   }}}};instrumentation.waitForIdleSync();SystemClock.sleep(250)
   for(name in listOf("竖图.jpg","视频.mp4","文档.docx")){
    val receipt=rect("附件回执：$name");val asset=rect("查看附件：$name");val gap=asset.left-receipt.right
    assertTrue("$name receipt gap=$gap must be 8dp",gap>=0&&gap<=10*density)
    assertTrue("Receipt must sit at the bottom of its attachment",receipt.bottom<=asset.bottom&&asset.bottom-receipt.bottom<=10*density)
   }
   val out=File(c.getExternalFilesDir(null),"test-evidence").apply{mkdirs()};File(out,"receipt-$group-$read.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}
  }
 }
 private data class Media(val name:String,val mime:String,val width:Int,val height:Int)
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};super.tearDown()}
}
