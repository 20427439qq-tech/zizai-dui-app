package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

class HomeworkLeaveAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private var api:ArchiveApi?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(android.os.Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun find(t:String)=nodes().lastOrNull{it.text?.toString()==t||it.contentDescription?.toString()==t}
 private fun await(t:String):AccessibilityNodeInfo{repeat(160){find(t)?.let{return it};SystemClock.sleep(100)};proof("missing");throw AssertionError("Missing $t; "+nodes().joinToString("|"){"${it.text}/${it.contentDescription}"})}
 private fun tap(t:String){var n:AccessibilityNodeInfo?=await(t);while(n!=null){if(n.isClickable&&n.isEnabled&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){SystemClock.sleep(250);return};n=n.parent};throw AssertionError("Not clickable $t")}
 private fun reveal(t:String){repeat(10){if(find(t)!=null)return;nodes().firstOrNull{it.isScrollable}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);SystemClock.sleep(250)};await(t)}
 private fun proof(name:String){SystemClock.sleep(350);val f=File(c.getExternalFilesDir(null),"leave-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 private fun stop(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};activity=null;api?.let{runBlocking{it.logout()}};api=null;SystemClock.sleep(250)}
 private fun start(client:ArchiveApi,me:Member,caps:Capabilities,home:Boolean=false){activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{if(home)Box(Modifier.fillMaxSize().background(Color(0xFFEDEDED)).statusBarsPadding()){CheckinHome(client,me,runBlocking{client.catalog()},false,caps,{}, {})}else ConversationDialog(client,me,caps.assignmentGroupId,"自在队全员群",false,caps){}}}}}
 fun testApplicantFormGroupReminderApprovalAndRejection(){
  val cfg=JSONObject(File(c.getExternalFilesDir(null),"qa-leave.json").readText());val people=jsonRows(cfg.getJSONArray("people"));val person=people.first{it.getString("role")=="applicant"};val approver=people.first{it.getString("role")=="approver"};val gid=cfg.getString("groupId")
  fun login(p:JSONObject):Pair<ArchiveApi,Member>{val client=ArchiveApi(c);api=client;val me=runBlocking{client.login(p.getString("name"),p.getString("password"))};assertTrue(me.isTest);return client to me}
  var (client,me)=login(person);var caps=runBlocking{client.capabilities()};assertEquals(gid,caps.assignmentGroupId);start(client,me,caps,true);tap("请假");await("请假人：${me.name}");await("请假项目：work_plan");proof("apply-form");tap("请假项目：work_plan")
  reveal("请假原因（必填）");val edit=nodes().first{it.className?.toString()=="android.widget.EditText"};assertTrue(edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"合成技术验收出差，不计正式业务") }));reveal("提交请假");tap("提交请假");await("待审批 · 申请已发送到全员群");proof("submitted-pending")
  val leave=jsonRows(runBlocking{client.call("/social/conversations/$gid/homework-leaves")}.getJSONArray("items")).first();assertEquals(me.id,leave.getString("memberId"));assertEquals("pending",leave.getString("status"));val mid=leave.getString("messageId");stop()
  val pair=login(approver);client=pair.first;me=pair.second;caps=runBlocking{client.capabilities()};start(client,me,caps);await("${person.getString("name")}申请，待审批");proof("yellow-reminder");tap("${person.getString("name")}申请，待审批");await("通过");await("驳回");proof("located-approval-card");repeat(20){if(runBlocking{client.call("/social/conversations/$gid/mentions")}.getInt("pendingCount")==0)return@repeat;SystemClock.sleep(150)};assertEquals(0,runBlocking{client.call("/social/conversations/$gid/mentions")}.getInt("pendingCount"));tap("通过");await("请假状态：approved");proof("approved-card");val approved=jsonRows(runBlocking{client.call("/social/conversations/$gid/homework-leaves")}.getJSONArray("items")).first{it.getString("messageId")==mid};assertEquals("approved",approved.getString("status"));assertFalse(approved.optBoolean("canDecide"));stop()
  val again=login(person);client=again.first;me=again.second;val check=runBlocking{client.call("/checkins")};assertEquals(approved.getString("requestId"),jsonRows(check.getJSONArray("items")).first{it.getString("type")=="work_plan"}.getString("homeworkLeave"));caps=runBlocking{client.capabilities()};start(client,me,caps,true);await("已请假 · 免打卡");proof("checkin-approved-leave");val second=runBlocking{client.call("/social/conversations/$gid/homework-leaves","POST",requestData().put("startsOn",Rules.today().toString()).put("endsOn",Rules.today().toString()).put("types",org.json.JSONArray(listOf("steps"))).put("reason","合成驳回验收"))};stop()
  val final=login(approver);client=final.first;me=final.second;caps=runBlocking{client.capabilities()};start(client,me,caps);tap("${person.getString("name")}申请，待审批");tap("驳回");await("请假状态：rejected");proof("rejected-card");val finalRows=jsonRows(runBlocking{client.call("/social/conversations/$gid/homework-leaves")}.getJSONArray("items"));assertEquals("rejected",finalRows.first{it.getString("requestId")==second.getString("requestId")}.getString("status"));File(c.getExternalFilesDir(null),"leave-evidence/proof.json").writeText(JSONObject().put("testOnly",true).put("nativeFormSubmit",true).put("yellowBannerLocate",true).put("nativeApprove",true).put("nativeReject",true).put("checkinExemptionVisible",true).put("formalGroupMessages",0).toString(2))
 }
 override fun tearDown(){stop();super.tearDown()}
}
