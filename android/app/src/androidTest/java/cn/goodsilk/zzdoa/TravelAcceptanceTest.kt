package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

class TravelAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null;private var api:ArchiveApi?=null
 private val cfg by lazy{JSONObject(File(c.getExternalFilesDir(null),"qa-travel.json").readText())}
 private fun person(role:String)=jsonRows(cfg.getJSONArray("people")).first{it.getString("role")==role}
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun find(t:String)=nodes().lastOrNull{it.text?.toString()==t||it.contentDescription?.toString()==t}
 private fun await(t:String):AccessibilityNodeInfo{repeat(160){find(t)?.let{return it};SystemClock.sleep(100)};proof("missing");throw AssertionError("Missing $t")}
 private fun tap(t:String){var n:AccessibilityNodeInfo?=await(t);while(n!=null){if(n.isClickable&&n.isEnabled&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){SystemClock.sleep(200);return};n=n.parent};throw AssertionError("Not clickable $t")}
 private fun reveal(t:String){repeat(12){if(find(t)!=null)return;nodes().firstOrNull{it.isScrollable}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);SystemClock.sleep(150)};await(t)}
 private fun edit(value:String){val node=nodes().first{it.className?.toString()=="android.widget.EditText"};assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,android.os.Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value)}));SystemClock.sleep(150)}
 private fun proof(name:String){val out=File(c.getExternalFilesDir(null),"travel-evidence").apply{mkdirs()};File(out,"$name.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};File(out,"$name-nodes.txt").writeText(nodes().joinToString("\n"){"${it.text}|${it.contentDescription}|${it.isEnabled}"})}
 private fun login(role:String):Pair<ArchiveApi,Member>{val client=ArchiveApi(c);api=client;val p=person(role);val me=runBlocking{client.login(p.getString("name"),p.getString("password"))};assertTrue(me.isTest);return client to me}
 private fun render(content:@androidx.compose.runtime.Composable ()->Unit){activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{content()}}};instrumentation.waitForIdleSync()}
 fun test00CheckinActionsShareRow(){val (client,me)=login("applicant");val caps=runBlocking{client.capabilities()};val catalog=runBlocking{client.catalog()}
  render{CheckinHome(client,me,catalog,false,caps,{}, {})};val leave=android.graphics.Rect();await("请假").getBoundsInScreen(leave);val travel=android.graphics.Rect();await("出国").getBoundsInScreen(travel);assertTrue(leave.right<=travel.left);assertEquals(leave.centerY(),travel.centerY());tap("出国");await("第1段国家");proof("entry-and-form")
 }
 fun test01ApplicantAddsJapanAndUsWithExplicitCity(){val (client,me)=login("applicant");val gid=cfg.getString("groupId")
  render{TravelPage(client,me,gid,false,onClose={})};await("第1段国家");repeat(50){if(!await("第1段国家").isEnabled)SystemClock.sleep(100)}
  tap("第1段国家");edit("日本");tap("日本");await("东京 · Asia/Tokyo");reveal("＋ 添加行程");tap("＋ 添加行程");reveal("第2段国家");tap("第2段国家");edit("美国");tap("美国");reveal("第2段时区");tap("第2段时区");edit("纽约");tap("纽约 · America/New_York");proof("multi-country-form");tap("提交出国申请");await("待审批 · 出国申请已发送到全员群");proof("submitted")
  val row=jsonRows(runBlocking{client.call("/social/conversations/$gid/travel-requests")}.getJSONArray("items")).first();assertEquals(2,row.getJSONArray("segments").length());assertEquals("JP",row.getJSONArray("segments").getJSONObject(0).getString("countryCode"));assertEquals("America/New_York",row.getJSONArray("segments").getJSONObject(1).getString("timeZone"));File(c.getExternalFilesDir(null),"travel-evidence/request.json").writeText(JSONObject().put("requestId",row.getString("requestId")).put("testOnly",true).toString(2))
 }
 fun test02ApproverLocatesAndApprovesThenFinanceAcknowledges(){val (client,me)=login("approver");val caps=runBlocking{client.capabilities()};val gid=cfg.getString("groupId");assertEquals(gid,caps.assignmentGroupId)
  render{ConversationDialog(client,me,gid,"合成出国测试群",false,caps){}}
  tap("${person("applicant").getString("name")}申请出国，待审批");await("通过");proof("approval-card");tap("通过");await("请假状态：approved");proof("approved")
  val rows=jsonRows(runBlocking{client.call("/social/conversations/$gid/messages")}.getJSONArray("items"));val ack=rows.filter{it.optBoolean("senderIsBot")&&it.optString("text").contains("【出国打卡已通过】")&&it.getJSONArray("mentions").toString().contains(person("applicant").getString("id"))};assertEquals(1,ack.size);assertTrue(ack.first().getString("text").contains("安全第一"));assertTrue(ack.first().getString("text").contains("慢12小时"))
  File(c.getExternalFilesDir(null),"travel-evidence/flow.json").writeText(JSONObject().put("testOnly",true).put("nativeApply",true).put("nativeApprove",true).put("financeAckCount",ack.size).put("formalGroupTestMessages",0).toString(2))
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};api?.let{runBlocking{it.logout()}};super.tearDown()}
}
