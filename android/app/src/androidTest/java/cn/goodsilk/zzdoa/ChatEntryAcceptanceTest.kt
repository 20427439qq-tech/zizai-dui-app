package cn.goodsilk.zzdoa
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

class ChatEntryAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private val cfg get()=JSONObject(File(c.getExternalFilesDir(null),"qa-chat-entry.json").readText())
 private var activity:MainActivity?=null
 private val clients=mutableListOf<ArchiveApi>()
 private fun all(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> =listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::all).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::all).orEmpty().filter{it.isVisibleToUser}}
 private fun find(s:String)=nodes().firstOrNull{it.text?.toString()==s||it.contentDescription?.toString()==s}
 private fun await(s:String):AccessibilityNodeInfo{repeat(120){find(s)?.let{return it};SystemClock.sleep(100)};proof("failed");throw AssertionError("Missing $s")}
 private fun tap(s:String){var n:AccessibilityNodeInfo?=await(s);while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();return};n=n.parent};throw AssertionError("Cannot tap $s")}
 private fun proof(s:String){val f=File(c.getExternalFilesDir(null),"chat-entry-evidence").apply{mkdirs()};File(f,"$s.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}}
 private fun login(index:Int):Pair<ArchiveApi,Member>{val p=cfg.getJSONArray("people").getJSONObject(index);val api=ArchiveApi(c);clients.add(api);val me=runBlocking{api.login(p.getString("name"),p.getString("password"))};assertTrue(me.isTest);return api to me}
 private fun render(api:ArchiveApi,me:Member){activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(api,me,cfg.getString("conversationId"),"技术验收会话",false){}}}};instrumentation.waitForIdleSync()}
 fun test01TallNewestMessageOpensAtItsBottom(){val(api,me)=login(0);render(api,me)
  var bottomVisible=false
  repeat(100){
   val n=nodes().firstOrNull{it.text?.toString()?.contains(cfg.getString("tailMarker"))==true}
   if(n!=null){val text=n.text.toString();n.refreshWithExtraData(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY,Bundle().apply{putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,text.length-1);putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,1)});val rect=n.extras.getParcelableArray(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY)?.firstOrNull() as? RectF
    val input=android.graphics.Rect();nodes().firstOrNull{it.isEditable}?.getBoundsInScreen(input)
    if(rect!=null&&rect.top>=0&&rect.bottom<=input.top&&rect.width()>0)bottomVisible=true
   }
   if(!bottomVisible)SystemClock.sleep(100)
  }
  proof("latest-tall-message");assertTrue("Newest long-message tail must be above composer and visible",bottomVisible)
 }
 fun test02ClosingMentionBannerDoesNotAcknowledgeAndNewMentionReappears(){val(api,me)=login(0);render(api,me);val path="/social/conversations/"+cfg.getString("conversationId");val before=runBlocking{api.call(path+"/mentions")}.getInt("pendingCount");assertEquals(2,before)
  tap("关闭@提醒");SystemClock.sleep(4500);assertNull(find("关闭@提醒"));assertEquals(before,runBlocking{api.call(path+"/mentions")}.getInt("pendingCount"));proof("mention-dismissed")
  val(peer,_)=login(1);runBlocking{peer.call(path+"/messages","POST",requestData().put("text","@${me.name} 合成新提醒·关闭后再次出现"))};await("关闭@提醒");proof("new-mention-reappears");tap("有人@我，3条，点击定位");await("回到最新消息");for(i in 0 until 80){if(runBlocking{api.call(path+"/mentions")}.getInt("pendingCount")==2)break;SystemClock.sleep(100)};assertEquals(2,runBlocking{api.call(path+"/mentions")}.getInt("pendingCount"));proof("mention-located")
 }
 fun test03ColdSessionIgnoresRestoredTabButRotationKeepsCurrentTab(){ArchiveApi(c).clearSession();activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;tap("查看界面演示");await("群聊信息");proof("startup-group");tap("返回");tap("活动");await("搜索活动")
  fun recreate(clearModels:Boolean){val old=activity!!;val monitor=instrumentation.addMonitor(MainActivity::class.java.name,null,false);instrumentation.runOnMainSync{if(clearModels)old.viewModelStore.clear();old.recreate()};activity=monitor.waitForActivityWithTimeout(10000) as? MainActivity ?: throw AssertionError("Activity not recreated");instrumentation.removeMonitor(monitor)}
  recreate(false);await("搜索活动");recreate(true);await("群聊信息");assertNull(find("搜索活动"));proof("cold-restored-session-group")
 }
 fun test04ReadingHistoryIsNotInterruptedAndReentryShowsNewest(){val(api,me)=login(0);render(api,me);await("群聊信息")
  SystemClock.sleep(1200)
  val start=SystemClock.uptimeMillis();val auto=instrumentation.uiAutomation
  auto.injectInputEvent(android.view.MotionEvent.obtain(start,start,android.view.MotionEvent.ACTION_DOWN,500f,900f,0),true)
  for(i in 1..12){val at=start+i*20;auto.injectInputEvent(android.view.MotionEvent.obtain(start,at,android.view.MotionEvent.ACTION_MOVE,500f,900f+i*60,0),true);SystemClock.sleep(20)}
  auto.injectInputEvent(android.view.MotionEvent.obtain(start,start+280,android.view.MotionEvent.ACTION_UP,500f,1620f,0),true);SystemClock.sleep(500)
  val(peer,_)=login(1);val marker="合成新消息·翻阅历史不跳转";runBlocking{peer.call("/social/conversations/"+cfg.getString("conversationId")+"/messages","POST",requestData().put("text",marker))}
  SystemClock.sleep(5000);assertNull("Reading position must not jump on incoming messages",find(marker));proof("history-reading-preserved")
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{androidx.compose.material3.Text("重新进入")}}};instrumentation.waitForIdleSync();SystemClock.sleep(200)
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(api,me,cfg.getString("conversationId"),"技术验收会话",false){}}}};await(marker);proof("reentry-latest")
 }
 fun testGroupMentionPickerInsertsEveryone(){
  ArchiveApi(c).clearSession()
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  tap("查看界面演示")
  await("群聊信息")
  val input=nodes().firstOrNull{it.isEditable} ?: throw AssertionError("Composer not found")
  assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{
   putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"@")
  }))
  tap("选择提醒所有人")
  assertEquals("@所有人 ",await("@所有人 ").text.toString())
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};clients.forEach{runBlocking{it.logout()}};ArchiveApi(c).clearSession();super.tearDown()}
}
