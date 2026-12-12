package cn.goodsilk.zzdoa

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import org.json.JSONObject
import java.io.File

/** Uses the real conversation screen with a synthetic identity; never sends formal-group messages. */
class ChatComposerAcceptanceTest:InstrumentationTestCase() {
 private var activity:MainActivity?=null
 private val c get()=instrumentation.targetContext
 private fun all(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::all).orEmpty()}
 private fun nodes()=instrumentation.uiAutomation.rootInActiveWindow?.let(::all).orEmpty()
 private fun find(s:String)=nodes().lastOrNull{it.isVisibleToUser&&(it.text?.toString()==s||it.contentDescription?.toString()==s)}
 private fun await(s:String):AccessibilityNodeInfo {repeat(50){find(s)?.let{return it};SystemClock.sleep(100)};proof("failed-composer");fail("Visible composer control missing: $s");throw AssertionError()}
 private fun tap(s:String){var n:AccessibilityNodeInfo?=await(s);while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();SystemClock.sleep(150);return};n=n.parent};fail("Control cannot be clicked: $s")}
 private fun proof(name:String){val dir=File(c.getExternalFilesDir(null),"test-evidence").apply{mkdirs()};File(dir,"$name-nodes.txt").writeText(nodes().joinToString("\n"){"${it.className} | ${it.contentDescription} | ${it.text} | edit=${it.isEditable} | ${it.actionList}"});File(dir,"$name.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot()!!.compress(Bitmap.CompressFormat.PNG,100,it)}}
 private fun render(){
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ConversationDialog(ArchiveApi(c),Demo.member,"demo-all-members","自在队全员群",true){}}}}
  instrumentation.waitForIdleSync()
 }
 private fun input():AccessibilityNodeInfo {var n:AccessibilityNodeInfo?=await("消息输入框");while(n!=null){if(n.isEditable)return n;n=n.parent};return nodes().first{it.isEditable}}

 private fun type(value:String){val n=input();val b=Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);proof("before-type");assertTrue(n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b));instrumentation.waitForIdleSync();repeat(40){if(input().text?.toString()==value)return;SystemClock.sleep(50)};assertEquals(value,input().text?.toString())}
 private fun expectInput(text:String){repeat(50){if(input().text?.toString()==text)return;SystemClock.sleep(100)};proof("input-mismatch");assertEquals(text,input().text?.toString())}
 fun test01ReferenceLayout(){
  render();await("语音输入");await("表情");await("更多功能");val input=input();val bounds=Rect();input.getBoundsInScreen(bounds);val height=bounds.height()/c.resources.displayMetrics.density
  assertTrue("Editable touch target follows compact reference with Android minimum touch expansion: $height",height in 38f..50f);assertNull("Empty input keeps plus instead of a send pill",find("发送"));proof("composer-idle")
 }
 fun test02EmojiSelectionAndKeyboard(){
  render();type("甲乙");input().performAction(AccessibilityNodeInfo.ACTION_CLICK);instrumentation.waitForIdleSync();SystemClock.sleep(250);val selection=Bundle();selection.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT,1);selection.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT,1);assertTrue(input().performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION,selection))
  tap("表情");await("常用表情");tap("表情：微笑");expectInput("甲😊乙");proof("composer-emoji")
  tap("删除前一个表情");expectInput("甲乙");tap("切换键盘");assertNull(find("常用表情"));await("发送");proof("composer-keyboard")
 }
 fun test03PanelsPreserveText(){
  render();tap("更多功能");await("图片");await("视频");await("音频");await("文件");proof("composer-attachments")
  tap("表情");await("常用表情");tap("表情：庆祝");await("发送");assertEquals("🎉",input().text.toString());tap("切换键盘");tap("语音输入");await("按住说话");tap("键盘输入");assertEquals("🎉",input().text.toString());proof("composer-preserved")
 }
 fun test04LongPressActionsAndQuote(){
  render();val m=JSONObject().put("messageId","synthetic-message").put("messageCode","22AZ").put("senderName","合成队友").put("text","长按操作验收")
  instrumentation.runOnMainSync{activity!!.setContent{val state=remember{ChatActionsState()};ZzdTheme{Column(Modifier.fillMaxSize()){
   ChatMessageFrame(false,"合成队友",false,false,{},onLongPress={state.choose(m)}){Text("长按操作验收")}
   state.quote?.let{Text("引用："+it.getString("text"))}
   if(state.selecting)ChatSelectionBar(state)
   ChatMessageActionsHost(ArchiveApi(c),Demo.member,"demo-all-members",true,state,{},{})
  }}}};instrumentation.waitForIdleSync()
  fun longPress(){var n:AccessibilityNodeInfo?=await("长按操作验收");var done=false;while(n!=null){if(n.isLongClickable&&n.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)){done=true;break};n=n.parent};assertTrue("Bubble must support long press",done);await("消息操作菜单")}
  longPress();listOf("复制","编号","转发","收藏","删除","多选","引用").forEach{await(it)};proof("message-actions-menu");tap("引用");await("引用：长按操作验收")
  longPress();tap("多选");await("1/50");tap("取消");longPress();tap("编号");instrumentation.waitForIdleSync();proof("message-number-copied")
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};super.tearDown()}
}
