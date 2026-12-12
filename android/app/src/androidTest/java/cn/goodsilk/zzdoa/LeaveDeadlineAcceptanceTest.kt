package cn.goodsilk.zzdoa

import android.content.Intent
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File
import java.time.Instant

/** Pure deadline states and real native form on an owned emulator; no real leave is submitted. */
class LeaveDeadlineAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun find(t:String)=nodes().lastOrNull{it.text?.toString()==t||it.contentDescription?.toString()==t}
 private fun await(t:String):AccessibilityNodeInfo{repeat(100){find(t)?.let{return it};SystemClock.sleep(100)};throw AssertionError("Missing $t")}
 private fun tap(t:String){var n:AccessibilityNodeInfo?=await(t);while(n!=null){if(n.isClickable&&n.isEnabled&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){SystemClock.sleep(250);return};n=n.parent};throw AssertionError("Not clickable $t")}
 private fun bounds(t:String)=android.graphics.Rect().also{await(t).getBoundsInScreen(it)}
 private fun proof(name:String){val out=File(c.getExternalFilesDir(null),"leave-deadline-evidence").apply{mkdirs()};File(out,"$name.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};File(out,"$name-nodes.txt").writeText(nodes().joinToString("\n"){"${it.text}|${it.contentDescription}|enabled=${it.isEnabled}|${android.graphics.Rect().also{r->it.getBoundsInScreen(r)}}"})}
 private fun render(content:@Composable ()->Unit){activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{content()}}};instrumentation.waitForIdleSync()}
 fun test01FormUsesTwoColumnsAndKeepsReasonAndSubmitVisible(){
  render{HomeworkLeavePage(ArchiveApi(c),Member("synthetic","qa","合成成员",true),"synthetic",true,onClose={})}
  tap("截止日期");tap("25");val ok=nodes().first{it.text?.toString() in setOf("OK","确定")}.text.toString();tap(ok);await("请假项目：weekly_sharing")
  val left=bounds("请假项目：work_plan");val right=bounds("请假项目：steps")
  assertTrue("Options must share a row",kotlin.math.abs(left.centerY()-right.centerY())<5);assertTrue("Second option must be on the right",right.left>left.right)
  await("请假原因（必填）");val submit=bounds("提交请假");val height=c.resources.displayMetrics.heightPixels
  assertTrue("Submit stays visible above bottom inset",submit.top>0&&submit.bottom<height)
  val tomorrow=minimumLeaveStart(Instant.now()).toString();await(tomorrow);proof("compact-form")
 }
 fun test02ExpiredSharingCannotBeSelectedWhilePhilosophyCan(){
  val options=leaveOptions("2026-10-25","2026-10-25",Instant.parse("2026-10-24T14:00:00Z"));var selected by mutableStateOf(emptyList<String>())
  render{Column(Modifier.fillMaxSize().padding(16.dp)){LeaveTypeGrid(options,selected,false){selected=it}}}
  assertFalse(await("请假项目：weekly_sharing").isEnabled);tap("请假项目：company_philosophy");assertTrue("company_philosophy" in selected);assertFalse("weekly_sharing" in selected);proof("sharing-expired")
 }
 fun test03LiveFormUsesServerDateAndSubmitsSharing(){
  val cfgFile=File(c.getExternalFilesDir(null),"qa-leave-deadline.json");val cfg=org.json.JSONObject(cfgFile.readText());cfgFile.delete()
  val people=jsonRows(cfg.getJSONArray("people"));val who=people.first{it.getString("role")=="applicant"};val approver=people.first{it.getString("role")=="approver"};val api=ArchiveApi(c)
  val me=kotlinx.coroutines.runBlocking{api.login(who.getString("name"),who.getString("password"))};assertTrue(me.isTest)
  val gid=cfg.getString("groupId");val path="/social/conversations/$gid/homework-leaves"
  val metadata=kotlinx.coroutines.runBlocking{api.call(path)};val minimum=metadata.getString("minimumStartsOn")
  render{HomeworkLeavePage(api,me,gid,false,onClose={})}
  await("由${approver.getString("name")}审批，通过后所选日期和项目免算乐捐。")
  tap("截止日期");tap("25");tap(nodes().first{it.text?.toString() in setOf("OK","确定")}.text.toString());tap("请假项目：weekly_sharing")
  val edit=nodes().first{it.className?.toString()=="android.widget.EditText"};assertTrue(edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,android.os.Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"合成测试分享会请假，不计正式业务")}))
  proof("live-sharing-form");tap("提交请假");await("待审批 · 申请已发送到全员群");proof("live-sharing-submitted")
  val row=jsonRows(kotlinx.coroutines.runBlocking{api.call(path)}.getJSONArray("items")).first();assertEquals(minimum,row.getString("startsOn"));assertEquals("2026-10-25",row.getString("endsOn"));assertEquals("weekly_sharing",row.getJSONArray("types").getString(0));assertEquals("pending",row.getString("status"))
  File(c.getExternalFilesDir(null),"leave-deadline-evidence/live-submit.json").writeText(org.json.JSONObject().put("testOnly",true).put("serverMinimumApplied",true).put("requestId",row.getString("requestId")).put("memberId",me.id).put("startsOn",minimum).put("endsOn",row.getString("endsOn")).put("types",row.getJSONArray("types")).toString(2))
  kotlinx.coroutines.runBlocking{api.logout()}
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};super.tearDown()}
}
