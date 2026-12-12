package cn.goodsilk.zzdoa

import android.content.Intent
import android.os.SystemClock
import android.graphics.Rect
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

class ChatInfoAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private var client:ArchiveApi?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(android.os.Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun find(t:String)=nodes().lastOrNull{it.text?.toString()==t||it.contentDescription?.toString()==t}
 private fun scroll(forward:Boolean=true){nodes().lastOrNull{it.isScrollable}?.performAction(if(forward)AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);SystemClock.sleep(250)}
 private fun await(t:String,withScroll:Boolean=false):AccessibilityNodeInfo{repeat(100){find(t)?.let{return it};if(withScroll&&it%5==4)scroll();SystemClock.sleep(100)};throw AssertionError("Missing $t")}
 private fun tap(t:String,withScroll:Boolean=false){var n:AccessibilityNodeInfo?=await(t,withScroll);while(n!=null){if(n.isClickable&&n.isEnabled&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){SystemClock.sleep(250);return};n=n.parent};throw AssertionError("Not clickable $t")}
 private fun rect(n:AccessibilityNodeInfo)=Rect().apply{n.getBoundsInScreen(this)}
 private fun assertAvatarBadge(name:String,number:String){
  val avatar=rect(await("头像：$name"));val badge=rect(await(number));val label=rect(await(name));val d=c.resources.displayMetrics.density
  assertTrue("Number must be contained by the avatar",avatar.contains(badge));assertTrue("Number belongs in avatar upper-left",badge.left-avatar.left<=6*d&&badge.top-avatar.top<=4*d);assertTrue("Name is below avatar",label.top>=avatar.bottom)
  assertEquals("No duplicate student number under name",1,nodes().count{it.text?.toString()==number})
 }
 private fun back(){instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);SystemClock.sleep(350)}
 private fun proof(name:String){val f=File(c.getExternalFilesDir(null),"test-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 private fun checkStatus(name:String,expected:Int){SystemClock.sleep(300);val image=instrumentation.uiAutomation.takeScreenshot();val output=File(c.getExternalFilesDir(null),"test-evidence/$name.png");output.parentFile!!.mkdirs();output.outputStream().use{image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};val density=c.resources.displayMetrics.density;val color=image.getPixel(image.width/2,(5*density).toInt());val tolerance=3
  assertTrue("$name status bar mismatch: ${Integer.toHexString(color)}",kotlin.math.abs(android.graphics.Color.red(color)-android.graphics.Color.red(expected))<=tolerance&&kotlin.math.abs(android.graphics.Color.green(color)-android.graphics.Color.green(expected))<=tolerance&&kotlin.math.abs(android.graphics.Color.blue(color)-android.graphics.Color.blue(expected))<=tolerance)
  var ink=0;for(x in 0 until image.width)for(y in 0 until image.height/20){val pixel=image.getPixel(x,y);if(android.graphics.Color.red(pixel)<150&&android.graphics.Color.green(pixel)<150&&android.graphics.Color.blue(pixel)<150)ink++};File(c.getExternalFilesDir(null),"test-evidence/$name-metrics.json").writeText(JSONObject().put("density",density).put("ink",ink).put("statusBarColor",Integer.toHexString(color)).toString());assertTrue("System status icons remain visible, ink=$ink density=$density",ink>20)
 }
 private fun login():Pair<ArchiveApi,Member>{val f=File(c.getExternalFilesDir(null),"qa-chat-info.json");val cfg=JSONObject(f.readText());f.delete();val api=ArchiveApi(c);client=api;val me=runBlocking{api.login(cfg.getString("name"),cfg.getString("password"))};assertTrue(me.isTest);return api to me}
 private fun start(){activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity}
 fun test01FiveTabsKeepLightStatusAndSystemIcons(){
  login();start();repeat(50){if(find("开启群聊@提醒")!=null){tap("稍后");return@repeat};if(find("输入消息")!=null)return@repeat;SystemClock.sleep(100)};await("输入消息");checkStatus("status-group",0xffededed.toInt());tap("返回");await("我的")
  tap("私聊");await("刷新");checkStatus("status-direct-tab",0xffededed.toInt())
  tap("学习");await("历史");checkStatus("status-checkin-tab",0xfff6f7fa.toInt())
  tap("活动");await("发布活动");checkStatus("status-activities-tab",0xffededed.toInt())
  tap("我的");await("我的服务",true);checkStatus("status-profile-tab",0xfff6f7fa.toInt())
  tap("群聊");await("输入消息");checkStatus("status-group-return",0xffededed.toInt())
  tap("群聊信息");await("群公告");checkStatus("status-info",0xffededed.toInt());tap("返回");await("输入消息");tap("返回");tap("学习");await("历史");checkStatus("status-checkin-after-dialog",0xfff6f7fa.toInt())
 }
 fun test02InfoChildrenReturnToInfoAndPreserveScroll(){
  val(api,me)=login();val caps=runBlocking{api.capabilities()};start();instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(api,me,caps.assignmentGroupId,"自在队全员群",false,caps){}}}}
  await("输入消息");tap("群聊信息");await("群公告");proof("info-members")
  val group=runBlocking{api.call("/social/groups/${caps.assignmentGroupId}")};val members=sortedChatInfoMembers(jsonRows(group.getJSONArray("members")),{it.optBoolean("isBot")},{it.optString("studentNo")});val human=members.last{!it.optBoolean("isBot")};val bot=members.first{it.optBoolean("isBot")}
  assertTrue(rect(await(bot.getString("name"))).top>=rect(await(human.getString("name"))).top)
  assertAvatarBadge(human.getString("name"),human.getString("studentNo"))
  tap("群公告");await("暂无群公告");checkStatus("status-announcement",0xffededed.toInt());back();await("聊天信息")
  tap("图片、视频与文件",true);await("查找聊天内容");back();await("聊天信息");await("群公告",true)
  tap("我的收藏",true);await("本会话收藏");back();await("聊天信息");val first=rect(await("我的收藏"));proof("info-scroll-before-peer")
  tap("按编号定位消息",true);await("按编号定位消息");back();await("聊天信息");assertTrue(kotlin.math.abs(rect(await("我的收藏")).top-first.top)<4)
  tap("我的群聊作业",true);await("我的群聊作业");back();await("聊天信息");assertTrue(kotlin.math.abs(rect(await("我的收藏")).top-first.top)<4)
  repeat(5){scroll(false)};await(bot.getString("name"));val memberBefore=rect(await(bot.getString("name")));tap(bot.getString("name"));await("输入消息");await(bot.getString("name"));assertNull(find("聊天信息"));checkStatus("status-peer-from-info",0xffededed.toInt());back();await("聊天信息");assertTrue(kotlin.math.abs(rect(await(bot.getString("name"))).top-memberBefore.top)<4);proof("info-restored-after-peer")
  val searchText=jsonRows(runBlocking{api.call("/social/conversations/${caps.assignmentGroupId}/messages")}.getJSONArray("items")).last{it.optString("text").isNotBlank()}.getString("text").take(40)
  tap("查找聊天内容",true);await("查找聊天内容");val input=nodes().last{it.isEditable};assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,android.os.Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,searchText)}));tap("定位消息  ›",true);await("回到最新消息");back();await("聊天信息");proof("info-restored-after-location")
 }
 fun test03ThirteenNumberedNamesAndAiAtLargeFont(){
  val(api,me)=login();start();val state=GroupChatInfoState();val rows=org.json.JSONArray();listOf(7,1,6,11,2,3,8,5,10,4,12,9,13).forEach{n->rows.put(JSONObject().put("memberId","fixture-$n").put("name","队友"+('甲'.code+n).toChar()).put("studentNo","%02d".format(n)).put("isBot",false))};rows.put(JSONObject().put("memberId","fixture-ai-1").put("name","自在拾光").put("isBot",true));rows.put(JSONObject().put("memberId","fixture-ai-2").put("name","自在账房").put("isBot",true));state.data=JSONObject().put("members",rows).put("name","合成成员布局验收")
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{val d=LocalDensity.current;CompositionLocalProvider(LocalDensity provides Density(d.density,1.5f)){GroupChatInfoPage(api,me,"fixture",true,state,{}, {}, {}, {}, {_,_->}){}}}}}
  await("自在账房");var last=Rect();for(n in 1..13){val badge=rect(await("%02d".format(n)));assertAvatarBadge("队友"+('甲'.code+n).toChar(),"%02d".format(n));if(n>1)assertTrue("Members sorted $n",badge.top>last.top||(badge.top==last.top&&badge.left>last.left));last=badge};val ai=rect(await("自在拾光"));assertTrue(ai.top>=last.top);assertTrue(rect(await("自在账房")).left>ai.left);proof("info-numbered-grid-large-font")
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};client?.let{runBlocking{runCatching{it.logout()}}};super.tearDown()}
}
