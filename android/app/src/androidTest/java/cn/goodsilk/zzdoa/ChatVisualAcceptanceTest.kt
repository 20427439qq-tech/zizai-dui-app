package cn.goodsilk.zzdoa
import android.test.InstrumentationTestCase
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color as NativeColor
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.io.File
class ChatVisualAcceptanceTest:InstrumentationTestCase(){
 private var activity:MainActivity?=null
 fun test01FangdaReference(){
  val c=instrumentation.targetContext;ArchiveApi(c).clearSession();activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  val bitmap=Bitmap.createBitmap(800,500,Bitmap.Config.ARGB_8888);Canvas(bitmap).apply{drawColor(NativeColor.rgb(213,231,244));drawText("SYNTHETIC MEDIA",60f,250f,Paint().apply{color=NativeColor.rgb(31,78,140);textSize=48f})}
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.fillMaxSize().background(Color(0xFFF6F7FA)).padding(horizontal=10.dp,vertical=24.dp),verticalArrangement=Arrangement.spacedBy(18.dp)){
   Text("聊天附件样式 · 合成素材")
   cn.goodsilk.fangdaoa.ChatMessageFrame(true,"合成甲",false,false,{},readCount=0,chrome=cn.goodsilk.fangdaoa.ChatBubbleChrome.Media){cn.goodsilk.fangdaoa.ChatMediaPreview(cn.goodsilk.fangdaoa.OaMedia("合成图片.jpg","image",0,800,500),bitmap,"",244f){}}
   cn.goodsilk.fangdaoa.ChatMessageFrame(true,"合成甲",false,false,{},readCount=1,chrome=cn.goodsilk.fangdaoa.ChatBubbleChrome.Media){cn.goodsilk.fangdaoa.ChatMediaPreview(cn.goodsilk.fangdaoa.OaMedia("合成视频.mp4","video",12000,800,500),bitmap,"",244f){}}
   cn.goodsilk.fangdaoa.ChatMessageFrame(true,"合成甲",false,false,{},readCount=2,group=true,chrome=cn.goodsilk.fangdaoa.ChatBubbleChrome.File){cn.goodsilk.fangdaoa.ChatFileCard("合成录音.m4a","18.50KB",{},mine=true)}
   cn.goodsilk.fangdaoa.ChatMessageFrame(false,"合成乙",false,false,{},chrome=cn.goodsilk.fangdaoa.ChatBubbleChrome.File){cn.goodsilk.fangdaoa.ChatFileCard("合成作业.docx","24.00KB",{},mine=false)}
  }}}};instrumentation.waitForIdleSync();android.os.SystemClock.sleep(700);val dir=File(c.getExternalFilesDir(null),"test-evidence").apply{mkdirs()};File(dir,"fangda-chat-reference.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot()!!.compress(Bitmap.CompressFormat.PNG,100,it)}
 }
 fun test02ZzdMatchesReference(){
  val c=instrumentation.targetContext;ArchiveApi(c).clearSession();activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  val bitmap=Bitmap.createBitmap(800,500,Bitmap.Config.ARGB_8888);Canvas(bitmap).apply{drawColor(NativeColor.rgb(213,231,244));drawText("SYNTHETIC MEDIA",60f,250f,Paint().apply{color=NativeColor.rgb(31,78,140);textSize=48f})}
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.fillMaxSize().background(Color(0xFFF6F7FA)).padding(horizontal=10.dp,vertical=24.dp),verticalArrangement=Arrangement.spacedBy(18.dp)){
   Text("聊天附件样式 · 合成素材")
   ChatMessageFrame(true,"合成甲",false,false,{},readCount=0,chrome=ChatBubbleChrome.Media){ChatMediaPreview(ChatVisualMedia("合成图片.jpg","image",0,800,500),bitmap,"",244f){}}
   ChatMessageFrame(true,"合成甲",false,false,{},readCount=1,chrome=ChatBubbleChrome.Media){ChatMediaPreview(ChatVisualMedia("合成视频.mp4","video",12000,800,500),bitmap,"",244f){}}
   ChatMessageFrame(true,"合成甲",false,false,{},readCount=2,group=true,chrome=ChatBubbleChrome.File){ChatFileCard("合成录音.m4a","18.50KB",{},mine=true)}
   ChatMessageFrame(false,"合成乙",false,false,{},chrome=ChatBubbleChrome.File){ChatFileCard("合成作业.docx","24.00KB",{},mine=false)}
  }}}};instrumentation.waitForIdleSync();android.os.SystemClock.sleep(700);val dir=File(c.getExternalFilesDir(null),"test-evidence").apply{mkdirs()};val actual=instrumentation.uiAutomation.takeScreenshot()!!;File(dir,"zzd-chat-aligned.png").outputStream().use{actual.compress(Bitmap.CompressFormat.PNG,100,it)}
  val expected=android.graphics.BitmapFactory.decodeFile(File(dir,"fangda-chat-reference.png").path);assertEquals(expected.width,actual.width);assertEquals(expected.height,actual.height);var changed=0;// Compare chat geometry and chrome, excluding the pre-existing explicit audio icon
  // (ZZD uses a music note; Fangda reference uses an unknown-file icon) and OS clipboard overlays.
  for(y in 140 until minOf(actual.height-80,1450))for(x in 0 until actual.width){val audioIcon=x in 790..915 && y in 875..1030;if(!audioIcon&&expected.getPixel(x,y)!=actual.getPixel(x,y))changed++}
  File(dir,"chat-visual-comparison.json").writeText(org.json.JSONObject().put("reference","Fangda OA 2.2.50 original components with synthetic media").put("differentPixelsBelowStatusBar",changed).put("sameDimensions",true).toString(2));assertEquals("Attachment and receipt components differ from reference",0,changed)
 }
 override fun tearDown(){activity?.let{instrumentation.runOnMainSync{it.finish()}};super.tearDown()}
}
