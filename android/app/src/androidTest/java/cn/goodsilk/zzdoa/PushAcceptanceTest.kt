package cn.goodsilk.zzdoa

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

/** Local OS notification harness only, never proof of Huawei cloud delivery. Isolated QA identities required. */
class PushAcceptanceTest:InstrumentationTestCase() {
 private val context get()=instrumentation.targetContext
 private val config get()=JSONObject(File(context.filesDir,"qa-push-route.json").readText())
 private fun nodes(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::nodes)?:emptyList()}
 private fun all()=instrumentation.uiAutomation.rootInActiveWindow?.let(::nodes).orEmpty()
 private fun await(text:String):AccessibilityNodeInfo {repeat(200){all().lastOrNull{it.isVisibleToUser&&(it.text?.toString()==text||it.contentDescription?.toString()==text)}?.let{return it};SystemClock.sleep(100)};error("Missing control: $text")}
 private fun tap(text:String){repeat(100){var n:AccessibilityNodeInfo?=await(text);while(n!=null){if(n.isEnabled&&n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();SystemClock.sleep(200);return};n=n.parent};SystemClock.sleep(100)};error("Not clickable: $text")}
 private fun proof(name:String){val target=File(context.getExternalFilesDir(null),"test-evidence/$name.png");target.parentFile!!.mkdirs();target.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 private fun enterLogin(){
  listOf(config.getString("name"),config.getString("password")).forEachIndexed{i,value->val b=android.os.Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);var changed=false;for(attempt in 0 until 150){val field=all().filter{it.isEditable}.getOrNull(i);if(field?.isEnabled==true&&field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b)){changed=true;break};SystemClock.sleep(100)};assertTrue("Login field was not editable: $i",changed)}
  instrumentation.waitForIdleSync();SystemClock.sleep(300);tap("登录自在队")
 }
 private fun loginApi():ArchiveApi {val api=ArchiveApi(context);assertTrue(runBlocking{api.login(config.getString("name"),config.getString("password"))}.isTest);return api}
 private fun pending(api:ArchiveApi)=runBlocking{api.call("/social/conversations/${config.getString("groupId")}/mentions")}.getInt("pendingCount")
 private fun post(which:String) {
  createMentionChannel(context)
  val intent=Intent(context,MainActivity::class.java).setAction(PushTarget.ACTION).putExtra("zzdMember",config.getString("memberId")).putExtra("zzdConversation",config.getString("groupId")).putExtra("zzdMessage",config.getString(which+"MessageId")).putExtra("zzdNotice",which+"-qa-notice").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
  val pending=PendingIntent.getActivity(context,if(which=="first")90031 else 90032,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  val notice=NotificationCompat.Builder(context,"zzd_mentions_v1").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("技术测试 · 点击定位").setContentText("本地通知点击测试，不是华为云送达测试。").setContentIntent(pending).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
  NotificationManagerCompat.from(context).notify(90030,notice)
 }
 fun test01PrepareColdNotification() {
  val api=loginApi();assertEquals(2,pending(api));api.clearSession();PushStore(context).clearTarget();post("first")
  // The shell now kills this isolated app process, then taps the real system notification.
 }
 fun test02LoginAfterColdTapAndLocate() {
  assertEquals(config.getString("firstMessageId"),PushStore(context).target()?.messageId)
  instrumentation.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
  var fields=emptyList<AccessibilityNodeInfo>();for(attempt in 0 until 150){fields=all().filter{it.isEditable};if(fields.size==2)break;SystemClock.sleep(100)};assertEquals(2,fields.size)
  enterLogin();await(config.getString("firstText"));await("回到最新消息")
  val api=loginApi();repeat(100){if(pending(api)==1)return@repeat;SystemClock.sleep(100)};assertEquals(1,pending(api));assertNull(PushStore(context).target());proof("push-cold-login-exact-message")
 }
 fun test03WarmNotificationClick() {
  val api=loginApi();assertEquals(1,pending(api));instrumentation.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK));await("输入消息");post("second")
  instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
  SystemClock.sleep(300);instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
  tap("技术测试 · 点击定位");await(config.getString("secondText"));await("回到最新消息")
  repeat(100){if(pending(api)==0)return@repeat;SystemClock.sleep(100)};assertEquals(0,pending(api));assertNull(PushStore(context).target());proof("push-warm-exact-message")
 }
 fun test04ExpiredWarmSessionReturnsToLoginAndPreservesTarget(){
  val api=loginApi();instrumentation.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK));await("输入消息")
  runBlocking{api.logout()};post("first")
  instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);SystemClock.sleep(300);instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
  tap("技术测试 · 点击定位");await("请重新登录，登录后将定位到提醒消息。");assertEquals(config.getString("firstMessageId"),PushStore(context).target()?.messageId)
  enterLogin();await(config.getString("firstText"));await("回到最新消息");for(attempt in 0 until 100){if(PushStore(context).target()==null)break;SystemClock.sleep(100)};assertNull(PushStore(context).target());proof("push-expired-session-relogin")
 }
 fun test05OtherAccountTargetDoesNotOpen(){
  loginApi()
  val intent=Intent(context,MainActivity::class.java).setAction(PushTarget.ACTION).putExtra("zzdMember","another-account").putExtra("zzdConversation",config.getString("groupId")).putExtra("zzdMessage",config.getString("firstMessageId")).putExtra("zzdNotice","mismatch-qa-notice").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
  instrumentation.startActivitySync(intent);await("这条通知属于其他账号，请切换到被提醒的账号。");proof("push-wrong-account-guard");tap("关闭提醒");assertNull(PushStore(context).target())
 }

}
