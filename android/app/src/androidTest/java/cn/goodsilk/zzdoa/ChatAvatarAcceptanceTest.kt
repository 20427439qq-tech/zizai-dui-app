package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
/** Real HTTPS integration uses two dedicated test members and their test-only group. */
class ChatAvatarAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> =listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun await(s:String):AccessibilityNodeInfo {repeat(120){nodes().firstOrNull{it.text?.toString()==s||it.contentDescription?.toString()==s}?.let{return it};SystemClock.sleep(100)};error("Missing $s")}
 private fun tap(s:String){var n:AccessibilityNodeInfo?=await(s);while(n!=null){if(n.isEnabled&&n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK))return;n=n.parent};error("Not clickable")}
 private fun proof(n:String){val f=File(c.getExternalFilesDir(null),"chat-polish-evidence/$n.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 fun testHumanAvatarOpensPrivateChatAndBackRestoresGroup(){
  val cfg=File(c.getExternalFilesDir(null),"qa-avatar.json");val members=JSONObject(cfg.readText()).getJSONArray("members");cfg.delete();val owner=members.getJSONObject(0);val other=members.getJSONObject(1)
  val api=ArchiveApi(c);val initial=runBlocking{api.login(owner.getString("name"),owner.getString("password"))};assertTrue(initial.isTest);val caps=runBlocking{api.capabilities()};val group=runBlocking{api.call("/social/groups/${caps.assignmentGroupId}")};assertTrue(jsonRows(group.getJSONArray("members")).any{it.getString("memberId")==other.getString("id")})
  val peer=runBlocking{api.login(other.getString("name"),other.getString("password"))};assertTrue(peer.isTest);assertEquals(caps.assignmentGroupId,runBlocking{api.capabilities()}.assignmentGroupId)
  val seed="技术测试·头像私聊·"+System.currentTimeMillis();runBlocking{api.call("/social/conversations/${caps.assignmentGroupId}/messages","POST",requestData().put("text",seed))}
  val me=runBlocking{api.login(owner.getString("name"),owner.getString("password"))};assertTrue(me.isTest)
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(api,me,caps.assignmentGroupId,group.getString("name"),false,caps){}}}};await(seed);proof("group-before-avatar")
  tap("与${peer.name}私聊")
  repeat(120){if(nodes().none{it.text?.toString()==group.getString("name")})return@repeat;SystemClock.sleep(100)}
  await(peer.name);assertTrue(nodes().none{it.text?.toString()==group.getString("name")});proof("human-private-chat")
  instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);await(group.getString("name"));await(seed);proof("group-restored")
  assertEquals("读经录音",Rules.types["chant_audio"])
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};ArchiveApi(c).clearSession();super.tearDown()}
}
