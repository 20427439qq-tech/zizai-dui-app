package cn.goodsilk.zzdoa

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.accessibilityservice.AccessibilityServiceInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import java.io.File

class DialogInsetsAcceptanceTest:InstrumentationTestCase(){
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun await(label:String):AccessibilityNodeInfo{repeat(100){nodes().firstOrNull{it.text?.toString()==label}?.let{return it};SystemClock.sleep(100)};error("Missing $label")}
 private fun tap(label:String){val node=await(label);val b=Rect();node.getBoundsInScreen(b);val t=SystemClock.uptimeMillis();instrumentation.sendPointerSync(MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,b.exactCenterX(),b.exactCenterY(),0));instrumentation.sendPointerSync(MotionEvent.obtain(t,t+60,MotionEvent.ACTION_UP,b.exactCenterX(),b.exactCenterY(),0));instrumentation.waitForIdleSync()}
 private fun proof(label:String,file:String,keyboard:Boolean=false){
  val n=await(label);instrumentation.waitForIdleSync();SystemClock.sleep(450)
  val text=Rect();n.getBoundsInScreen(text);var button=n
  var parent=n.parent
  while(parent!=null){if(parent.isClickable){button=parent;break};parent=parent.parent}
  val bounds=Rect();button.getBoundsInScreen(bounds)
  val bitmap=instrumentation.uiAutomation.takeScreenshot();var safeBottom=bitmap.height
  val windows=instrumentation.uiAutomation.windows.map{w->val b=Rect();w.getBoundsInScreen(b);Triple(w.type,w.title?.toString(),b)}
  for((type,_,b)in windows){if((type==AccessibilityWindowInfo.TYPE_INPUT_METHOD||(type==AccessibilityWindowInfo.TYPE_SYSTEM&&b.bottom>=bitmap.height-4))&&b.top>bitmap.height/3&&b.width()>bitmap.width/2)safeBottom=minOf(safeBottom,b.top)}
  val folder=File(instrumentation.targetContext.getExternalFilesDir(null),"dialog-insets-evidence").apply{mkdirs()}
  File(folder,file+".png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
  File(folder,file+".txt").writeText("label=$label text=$text button=$bounds safeBottom=$safeBottom screen=${bitmap.width}x${bitmap.height} windows=$windows")
  val minimum=(14*instrumentation.targetContext.resources.displayMetrics.scaledDensity).toInt()
  assertTrue("$label text clipped: $text minimum=$minimum",text.height()>=minimum)
  assertTrue("$label below usable window: $bounds safeBottom=$safeBottom",bounds.bottom<=safeBottom)
  if(keyboard)assertTrue("Keyboard was not opened",windows.any{it.first==AccessibilityWindowInfo.TYPE_INPUT_METHOD})
  bitmap.recycle()
 }
 private fun launch(fontScale:Float=1f){
  val c=instrumentation.targetContext;val api=ArchiveApi(c);val content=DailyNote(priorities=listOf(DailyPriority("合成重点","验证布局",false)))
  ArchiveApi::class.java.getDeclaredField("client").apply{isAccessible=true}.set(api,OkHttpClient.Builder().addInterceptor{chain->
   check(chain.request().url.encodedPath=="/api/v1/daily-notes")
   val value=JSONObject().put("revision",1).put("content",content.json()).put("clock",JSONObject().put("localDate","2026-11-21"))
   Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(value.toString().toResponseBody("application/json".toMediaType())).build()
  }.build())
  val owner="synthetic-insets-"+System.nanoTime()
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{val d=LocalDensity.current;CompositionLocalProvider(LocalDensity provides Density(d.density,fontScale)){DailyNotesScreen(api,Member(owner,"99","合成队员",true),"2026-11-21",false,Capabilities(upload=true),{},{})}}}}
 }
 override fun setUp(){super.setUp();val a=instrumentation.uiAutomation;a.serviceInfo=a.serviceInfo.apply{flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS}}
 fun testEditorAndPreviewButtonsStayInsideVisibleWindow(){launch();await("合成重点");proof("预览并提交","editor-before-preview");tap("预览并提交");proof("确认提交","preview-confirm");proof("返回修改","preview-back")}
 fun testKeyboardAndLargeTextKeepEditorActionVisible(){launch(1.3f);await("合成重点");tap("合成重点");repeat(30){if(instrumentation.uiAutomation.windows.none{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD})SystemClock.sleep(100)};proof("预览并提交","editor-keyboard-large",true)}
 fun testPortraitMediaKeepsSaveAndCloseVisible(){
  val c=instrumentation.targetContext
  val file=File(c.cacheDir,"synthetic-portrait.png")
  val bitmap=Bitmap.createBitmap(600,1600,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.LTGRAY)}
  file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
  val asset=Asset("synthetic","布局验收图片".repeat(20)+".png","image/png",file.length(),"","original","archived",null)
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{val d=LocalDensity.current;CompositionLocalProvider(LocalDensity provides Density(d.density,1.3f)){MediaPreview(file,asset,{}, {})}}}}
  proof("保存归档文件","portrait-save");proof("关闭预览","portrait-close")
 }
 fun testTeamListLastRowAndSourceCanBeReached(){
  val c=instrumentation.targetContext;val api=ArchiveApi(c)
  val report=JSONObject().put("checkedAt","2026-11-21T10:00:00Z").put("chargeCents",0)
   .put("totals",JSONObject().put("expected",30).put("passed",30))
   .put("columns",org.json.JSONArray().put(JSONObject().put("type","work_plan").put("title","工作计划")))
   .put("rows",org.json.JSONArray((1..30).map{JSONObject().put("id","synthetic-$it").put("studentNo",it.toString()).put("name","合成队员$it").put("statuses",JSONObject().put("work_plan","passed"))}))
  ArchiveApi::class.java.getDeclaredField("client").apply{isAccessible=true}.set(api,OkHttpClient.Builder().addInterceptor{chain->
   check(chain.request().url.encodedPath=="/api/v1/checkins/team")
   Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(report.toString().toResponseBody("application/json".toMediaType())).build()
  }.build())
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{TeamCheckinDialog(api,false,{})}}}
  await("作业核对");await("姓名")
  repeat(40){if(nodes().none{it.text?.toString()=="来源：作业归档、请假与乐捐账本"}){nodes().firstOrNull{it.isScrollable&&it.actionList.any{a->a.id==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD}}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);SystemClock.sleep(100)}}
  proof("来源：作业归档、请假与乐捐账本","team-list-end");proof("关闭","team-close")
 }
 override fun tearDown(){activity?.let{instrumentation.runOnMainSync{it.finish()}};super.tearDown()}
}
