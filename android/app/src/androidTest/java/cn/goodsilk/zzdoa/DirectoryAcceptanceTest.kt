package cn.goodsilk.zzdoa
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile
class DirectoryAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private val cfg get()=JSONObject(File(c.getExternalFilesDir(null),"qa-directory.json").readText())
 private var activity:MainActivity?=null;private var client:ArchiveApi?=null
 private fun person(role:String)=jsonRows(cfg.getJSONArray("people")).first{it.getString("role")==role}
 private fun all(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> =listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::all).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::all).orEmpty().filter{it.isVisibleToUser}}
 private fun await(s:String):AccessibilityNodeInfo{repeat(150){nodes().lastOrNull{it.text?.toString()==s||it.contentDescription?.toString()==s}?.let{return it};SystemClock.sleep(100)};proof("failed");throw AssertionError("Missing $s")}
 private fun tap(s:String){var n:AccessibilityNodeInfo?=await(s);while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();SystemClock.sleep(150);return};n=n.parent};throw AssertionError("Cannot tap $s")}
 private fun edit(i:Int,text:String){repeat(50){val ns=nodes().filter{it.isEditable};if(ns.size>i){assertTrue(ns[i].performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,android.os.Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text)}));instrumentation.waitForIdleSync();return};SystemClock.sleep(100)};throw AssertionError("No edit $i")}
 private fun proof(name:String){val out=File(c.getExternalFilesDir(null),"directory-evidence").apply{mkdirs()};File(out,"$name.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)};File(out,"$name-nodes.txt").writeText(nodes().joinToString("\n"){"${it.text}|${it.contentDescription}"})}
 private fun render(content:@androidx.compose.runtime.Composable ()->Unit){activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)){content()}}}};instrumentation.waitForIdleSync()}
 private fun login():Pair<ArchiveApi,Member>{val p=person("approver");val api=ArchiveApi(c);client=api;val me=runBlocking{api.login(p.getString("name"),p.getString("password"))};assertTrue(me.isTest);assertTrue(me.isSuperadmin);return api to me}
 fun test01EmptyChatAvatarAndMissingContactReminder(){val(api,me)=login();val target=person("applicant");runBlocking{val p=api.call("/social/directory/"+target.getString("id")).getJSONObject("member");api.call("/social/directory/"+target.getString("id"),"PATCH",requestData().put("phone","").put("address","").put("expectedUpdatedAt",p.opt("updatedAt")?:JSONObject.NULL))};val opened=runBlocking{api.call("/social/conversations","POST",requestData().put("memberId",target.getString("id")))}.getString("conversationId");assertFalse(jsonRows(runBlocking{api.call("/social/conversations")}.getJSONArray("items")).any{it.getString("conversationId")==opened})
  render{DirectoryScreen(api,me,false){_,_->}};await("搜索姓名、学号");assertFalse(me.canManagePasswords);assertFalse(nodes().any{it.text?.toString() in setOf("重置","二次改密")});edit(0,target.getString("name"));await(target.getString("studentNo"));await("资料");SystemClock.sleep(300);assertFalse(nodes().any{it.text?.toString()=="暂无消息"});proof("directory-incomplete");tap("资料");await("编辑联系方式");await("电话或地址尚未填写完整");proof("contact-before-edit")
 }
 fun test02EditRereadAndExcelSave(){val(api,me)=login();val target=person("applicant");val p=runBlocking{api.call("/social/directory/"+target.getString("id"))}.getJSONObject("member");render{ContactDialog(api,me,p,false,{}, {_,_->})};tap("编辑联系方式");edit(0,"0012345");edit(1,"合成最新地址 19号");tap("保存");await("联系方式已保存");await("电话：0012345");await("地址：合成最新地址 19号");proof("contact-saved")
  val latest=runBlocking{api.call("/social/directory/"+target.getString("id"))}.getJSONObject("member");assertFalse(contactIncomplete(latest));assertEquals("0012345",latest.getString("phone"))
  val file=File(c.cacheDir,"chat-outgoing/directory-native.xlsx").apply{parentFile!!.mkdirs();delete()};val uri=FileProvider.getUriForFile(c,c.packageName+".files",file);var picker=false
  val monitor=object:android.app.Instrumentation.ActivityMonitor(){override fun onStartActivity(intent:Intent):android.app.Instrumentation.ActivityResult?{if(intent.action==Intent.ACTION_CREATE_DOCUMENT){picker=true;assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",intent.type);return android.app.Instrumentation.ActivityResult(Activity.RESULT_OK,Intent().setData(uri))};return null}}
  instrumentation.addMonitor(monitor);try{tap("全部导出");await("已导出全部队友的最新姓名、电话和地址");assertTrue(picker);assertTrue(file.length()>100);ZipFile(file).use{zip->val sheet=zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).bufferedReader().readText();assertTrue(sheet.contains(target.getString("name")));assertTrue(sheet.contains("0012345"));assertTrue(sheet.contains("合成最新地址 19号"));assertFalse(sheet.contains("<f>"))};proof("export-saved");File(c.getExternalFilesDir(null),"directory-evidence/native-export.xlsx").writeBytes(file.readBytes())}finally{instrumentation.removeMonitor(monitor)}
  render{DirectoryScreen(api,me,false){_,_->}};await("搜索姓名、学号");edit(0,target.getString("name"));await("资料");SystemClock.sleep(300);proof("directory-complete")
 }
 fun test03SinglePrivateHeaderAndNoOrdinaryPasswordControls(){val api=ArchiveApi(c);client=api;val p=person("applicant");val me=runBlocking{api.login(p.getString("name"),p.getString("password"))};assertTrue(me.isTest);assertFalse(me.canManagePasswords)
  render{FullPage("私聊",{},actions={PasswordPolicyControl(api,me)}){DirectoryScreen(api,me,false){_,_->}}}
  await("搜索姓名、学号");SystemClock.sleep(500)
  assertEquals(1,nodes().count{it.text?.toString()=="私聊"})
  assertFalse(nodes().any{it.text?.toString() in setOf("本人资料","重置","二次改密")})
  proof("directory-single-header-no-password-controls")
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};client?.let{runBlocking{it.logout()}};super.tearDown()}
}
