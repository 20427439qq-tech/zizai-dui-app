package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import java.io.File
class VideoEditionAcceptanceTest:InstrumentationTestCase(){
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 fun testEditedTextAndExpandableOriginal(){val c=instrumentation.targetContext;ArchiveApi(c).clearSession();val activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  val raw="嗯，今天我们去工厂，去工厂看了3个样品。大概下周再确认，不是已经决定采购。"
  val item=ProcessingItem("合成日记.mp4","视频转写","done",null,raw,"synthetic-asr",null,null,null,"source","今天我们去工厂看了3个样品。\n\n大概下周再确认，不是已经决定采购。","done")
  val assignment=Assignment("synthetic-video","synthetic-owner","合成队友","01","2026-10-22","video_diary","合成日记","2026-10-22T00:00:00Z","on_time",true,1,processing=listOf(item))
  try{instrumentation.runOnMainSync{activity.setContent{ZzdTheme{AssignmentDialog(assignment,ArchiveApi(c),true){}}}};instrumentation.waitForIdleSync();for(i in 0 until 100){if(nodes().any{it.text?.toString()?.contains("查看原始转写")==true})break;SystemClock.sleep(100)};assertTrue(nodes().any{it.text?.toString()?.contains("整理稿")==true});val button=nodes().first{it.text?.toString()=="查看原始转写"};var target:AccessibilityNodeInfo?=button;while(target!=null&&!target.isClickable)target=target.parent;target!!.performAction(AccessibilityNodeInfo.ACTION_CLICK);instrumentation.waitForIdleSync();SystemClock.sleep(300);assertTrue(nodes().any{it.text?.toString()?.contains("嗯，今天")==true});val file=File(c.getExternalFilesDir(null),"test-evidence/video-edition.png");file.parentFile!!.mkdirs();file.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}finally{activity.finish()}
 }
}
