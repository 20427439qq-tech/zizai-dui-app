package cn.goodsilk.zzdoa

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

class SimpleDetailAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private fun all(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::all).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::all).orEmpty().filter{it.isVisibleToUser}}
 private fun find(s:String)=nodes().lastOrNull{it.text?.toString()==s||it.contentDescription?.toString()==s}
 private fun await(s:String):AccessibilityNodeInfo{repeat(120){find(s)?.let{return it};SystemClock.sleep(100)};proof("failed-detail");throw AssertionError("Missing $s")}
 private fun tap(s:String){var n:AccessibilityNodeInfo?=await(s);while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){SystemClock.sleep(200);return};n=n.parent};throw AssertionError("Not clickable $s")}
 private fun proof(name:String){SystemClock.sleep(500);val dir=File(c.getExternalFilesDir(null),"simple-detail-evidence").apply{mkdirs()};File(dir,"$name.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)};File(dir,"$name-nodes.txt").writeText(nodes().joinToString("\n"){"${it.className}|${it.contentDescription}|${it.text}"})}
 private fun start():Pair<ArchiveApi,Member>{val f=File(c.getExternalFilesDir(null),"qa-detail.json");val j=JSONObject(f.readText());f.delete();val api=ArchiveApi(c);val me=runBlocking{api.login(j.getString("name"),j.getString("password"))};assertTrue(me.isTest);activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;SystemClock.sleep(1200);return api to me}
 private fun show(api:ArchiveApi,d:Assignment,demo:Boolean=true){instrumentation.runOnMainSync{activity!!.setContent{MaterialTheme{AssignmentDialog(d,api,demo){}}}}}
 fun test01TextFirstCopiesWholeTextAndKeepsSourcesSeparate(){val(api,me)=start();val text="合成正文：今天学习与散步。\n"+"甲".repeat(22000)+"完整正文末尾";val a=Asset("11111111-1111-4111-8111-111111111111","private-source.jpg","image/jpeg",100,"a".repeat(64),"photo","archived",null);val d=Assignment("22222222-2222-4222-8222-222222222222",me.id,me.name,me.studentNo,"2026-10-17","work_plan","工作计划","2026-10-17T06:25:09Z","on_time",true,3,listOf(a,a.copy(id="33333333-3333-4333-8333-333333333333"),a.copy(id="44444444-4444-4444-8444-444444444444",kind="extracted_text",mime="text/plain")),listOf(ProcessingItem(a.name,"图片文字识别","done",null,"第二份正文",null,null,null,null,"33333333-3333-4333-8333-333333333333"),ProcessingItem(a.name,"图片文字识别","done",null,text,"private-model","其他姓名","99",null,a.id)));show(api,d)
  await("识别文字");await("原作业");await("已按时提交 · 14:25");assertNull(find(me.name+" · "+me.studentNo));assertNull(find("处理进度"));assertNull(find("归档信息"));assertNull(find("private-model"));assertTrue(nodes().any{it.text?.toString()?.startsWith("合成正文：")==true});proof("text-default")
  tap("复制文字");val clipboard=c.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager;assertEquals(text,clipboard.primaryClip!!.getItemAt(0).coerceToText(c).toString());tap("第2份");await("第二份正文");tap("原作业");await("查看图片");assertNull(find("第3份"));proof("original-source-only")
 }
 fun test02PendingAndFailureDoNotChangeSubmittedState(){val(api,me)=start();val p=ProcessingItem("source.jpg","图片文字识别","running",null,null,null,null,null,null);val d=Assignment("55555555-5555-4555-8555-555555555555",me.id,me.name,me.studentNo,"2026-10-17","work_plan","工作计划","2026-10-17T06:25:09Z","on_time",true,1,processing=listOf(p));show(api,d);await("作业已提交，文字识别中…");await("已按时提交 · 14:25");proof("text-pending");show(api,d.copy(id="66666666-6666-4666-8666-666666666666",processing=listOf(p.copy(status="failed",errorCode="MODEL_RATE_LIMIT"))));await("作业已提交，文字暂未识别成功。");await("重新识别");assertNull(find("处理进度"));proof("text-failed")}
 fun test03LiveHomeworkTextAndOriginalDownload(){val(api,me)=start();val id="9320cb23-7181-4bd3-b354-697341382c1a";val d=runBlocking{api.detail(id)};assertEquals(me.id,d.memberId);assertTrue(d.processing.any{!it.text.isNullOrBlank()});tap("返回");tap("学习");await("今日作业");var n:AccessibilityNodeInfo?=all(await("作业项目：work_plan")).first{it.text?.toString()=="查看"};while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK))break;n=n.parent};await("识别文字");await("复制文字");assertNull(find("处理状态"));proof("live-text-default");val bounds=android.graphics.Rect();await("复制文字").getBoundsInScreen(bounds);assertTrue("Copy action outside viewport: $bounds",bounds.top>=0&&bounds.bottom<=c.resources.displayMetrics.heightPixels);tap("原作业");await("查看图片");tap("查看图片");await("关闭预览");proof("live-original-preview");tap("关闭预览")}
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};val api=ArchiveApi(c);runBlocking{runCatching{api.me();api.logout()}};super.tearDown()}
}
