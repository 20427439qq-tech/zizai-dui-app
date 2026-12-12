package cn.goodsilk.zzdoa

import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.util.UUID

class IncomingShareAcceptanceTest:InstrumentationTestCase() {
 private val context get()=instrumentation.targetContext
 private val mime="application/vnd.openxmlformats-officedocument.wordprocessingml.document"
 private val one=Uri.parse("content://cn.goodsilk.zzdoa.test.share/one")
 private val two=Uri.parse("content://cn.goodsilk.zzdoa.test.share/two")
 private var activity:IncomingShareActivity?=null
 private fun share(uri:Uri=one)=Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,uri)
  .apply { clipData=ClipData.newUri(instrumentation.context.contentResolver,"文档",uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
 private fun nodes(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap { n.getChild(it)?.let(::nodes).orEmpty() }
 private fun all():List<AccessibilityNodeInfo> { if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::nodes).orEmpty() }
 private fun await(text:String):AccessibilityNodeInfo {
  repeat(250) { all().firstOrNull { it.isVisibleToUser&&(it.text?.toString()==text||it.contentDescription?.toString()==text) }?.let { return it };SystemClock.sleep(100) }
  error("Missing control: $text")
 }
 private fun tap(text:String) {
  await(text)
  repeat(100) {
   var n:AccessibilityNodeInfo?=all().firstOrNull { it.isVisibleToUser&&(it.text?.toString()==text||it.contentDescription?.toString()==text) }
   while(n!=null) { if(n.isEnabled&&n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();return};n=n.parent }
   SystemClock.sleep(100)
  }
  error("Not clickable: $text")
 }
 private fun fill(index:Int,value:String) {
  repeat(100) {
   val node=all().filter { it.isEditable }.getOrNull(index)
   if(node?.isEnabled==true && node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,android.os.Bundle().apply {
    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value)
   })) { instrumentation.waitForIdleSync();return }
   SystemClock.sleep(100)
  }
  error("Login field did not become editable: $index")
 }
 private fun proof(name:String) {
  val file=File(context.getExternalFilesDir(null),"test-evidence/share-$name.png");file.parentFile!!.mkdirs()
  file.outputStream().use { instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
 }
 private fun launch(intent:Intent=share()):IncomingShareActivity {
  return (instrumentation.startActivitySync(intent.setClass(context,IncomingShareActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as IncomingShareActivity).also { activity=it }
 }
 fun test01SystemResolvesSingleMultipleAndGenericMimeTypes() {
  for(action in listOf(Intent.ACTION_SEND,Intent.ACTION_SEND_MULTIPLE))for(type in listOf(mime,"application/pdf","application/octet-stream","image/jpeg","text/plain","*/*")) {
   val rows=context.packageManager.queryIntentActivities(Intent(action).setType(type),PackageManager.MATCH_DEFAULT_ONLY)
   assertEquals("Share handler missing or duplicated: $action $type",1,rows.count { it.activityInfo.packageName==context.packageName && it.activityInfo.name.endsWith("IncomingShareActivity") })
  }
  context.startActivity(Intent.createChooser(share(),"选择分享应用").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  await("自在队OA");proof("system-chooser");instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
 }
 fun test02CopiesContentAndRestoresWithoutTheSourceGrant()=runBlocking {
  val store=IncomingShareStore(context);val id=UUID.randomUUID().toString();val batch=store.receive(share(),id)
  assertEquals(1,batch.files.size);assertEquals("分享验收-one.docx",batch.files.single().name)
  val bytes=instrumentation.context.assets.open("incoming-share.docx").use { it.readBytes() }
  assertEquals(digest(bytes),batch.files.single().sha256)
  assertTrue(File(batch.files.single().path).readBytes().contentEquals(bytes))
  assertEquals(batch,store.load(id));store.discard(batch)
  val clip=Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime).apply { clipData=ClipData.newUri(instrumentation.context.contentResolver,"文件",one).apply { addItem(ClipData.Item(two)) } }
  val multi=store.receive(clip,UUID.randomUUID().toString());assertEquals(2,multi.files.size);store.discard(multi)
 }
 fun test03RejectsPrivateUrisEmptyFilesAndExcessAttachments()=runBlocking {
  val store=IncomingShareStore(context)
  val bad=listOf(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,Uri.parse("file:///data/data/private")),
   Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,Uri.parse("content://${context.packageName}.files/updates/private")),
   Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,Uri.parse("content://0@${context.packageName}.files/updates/private")),
   share(Uri.parse("content://cn.goodsilk.zzdoa.test.share/empty")),
   Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime).putParcelableArrayListExtra(Intent.EXTRA_STREAM,ArrayList((1..10).map { Uri.parse("content://fixture/$it") })))
  for(intent in bad) { try { store.receive(intent,UUID.randomUUID().toString());fail("Invalid source was accepted") }catch(_:IllegalArgumentException){} }
 }
 fun test04ColdShareWaitsForLoginAndCancelDoesNotSend() {
  ArchiveApi(context).clearSession()
  val a=launch();await("分享内容已保存在本机，登录后继续选择聊天发送。")
  assertTrue(all().none { it.text?.toString()=="查看界面演示" })
  val model=ViewModelProvider(a)[IncomingShareModel::class.java]
  val id=model.batchId;val batch=IncomingShareStore(context).load(id)
  assertEquals(1,batch.files.size);assertTrue(batch.uploaded.isEmpty());assertTrue(batch.messageId.isBlank())
  proof("cold-login");tap("取消")
  repeat(60) { if(!File(context.filesDir,"incoming-shares/$id").exists())return;SystemClock.sleep(100) }
  fail("Cancelled files were not removed")
 }
 fun test05LoggedInShareConfirmsThenUploadsAndDownloadsTheSameWord() {
  val config=JSONObject(File(context.filesDir,"qa-share-access.json").readText())
  val api=ArchiveApi(context);val me=runBlocking { api.login(config.getString("name"),config.getString("password")) }
  assertTrue("Only isolated test identities may send",me.isTest)
  val groupId=config.getString("groupId")
  val target=runBlocking { jsonRows(api.call("/social/conversations").getJSONArray("items")).first { it.getString("conversationId")==groupId } }
  val a=launch();await(target.getString("name"));proof("choose-chat")
  val model=ViewModelProvider(a)[IncomingShareModel::class.java]
  assertTrue(model.state.value.batch!!.uploaded.isEmpty())
  tap(target.getString("name"));await("发送到“${target.getString("name")}”");proof("confirm")
  assertTrue(model.state.value.batch!!.messageId.isEmpty())
  tap("发送到“${target.getString("name")}”");await("已发送");proof("sent")
  val sent=model.state.value.batch!!;assertTrue(sent.messageId.isNotEmpty())
  val messages=runBlocking { jsonRows(api.call("/social/conversations/$groupId/messages").getJSONArray("items")) }
  val message=messages.single { it.getString("messageId")==sent.messageId }
  val asset=chatAsset(message.getJSONArray("attachments").getJSONObject(0))
  val downloaded=runBlocking { api.download(asset,{_,_->},chat=true) }
  assertEquals(sent.files.single().sha256,digest(downloaded.readBytes()))
  // Simulate process loss after server commit but before local acknowledgement: reuse the persisted request ID.
  IncomingShareStore(context).save(sent.copy(messageId=""))
  lateinit var retryModel:IncomingShareModel
  instrumentation.runOnMainSync { retryModel=IncomingShareModel(context.applicationContext as Application);retryModel.initialize(Intent(),sent.id) }
  repeat(100) { if(retryModel.state.value.receiving)SystemClock.sleep(50) }
  instrumentation.runOnMainSync { retryModel.send(me,groupId,target.getString("name")) }
  repeat(300) { if(retryModel.state.value.sending)SystemClock.sleep(100) }
  assertEquals(retryModel.state.value.error,sent.messageId,retryModel.state.value.batch!!.messageId)
  val after=runBlocking { jsonRows(api.call("/social/conversations/$groupId/messages").getJSONArray("items")) }
  assertEquals(1,after.count { it.getString("messageId")==sent.messageId })
  File(context.getExternalFilesDir(null),"test-evidence/share-live-proof.json").writeText(JSONObject()
   .put("testOnly",true).put("messageId",sent.messageId).put("fileName",sent.files.single().name)
   .put("sha256",sent.files.single().sha256).put("downloadHashMatched",true).put("retryReturnedSameMessage",true)
   .put("uploadWaitedForConfirmation",true).toString(2))
  instrumentation.runOnMainSync { model.close { a.finish() } }
 }
 fun test06MultiShareSurvivesLoginAndActivityRecreation() {
  val config=JSONObject(File(context.filesDir,"qa-share-access.json").readText())
  ArchiveApi(context).clearSession()
  val intent=Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime)
   .putParcelableArrayListExtra(Intent.EXTRA_STREAM,arrayListOf(one,two))
   .apply { clipData=ClipData.newUri(instrumentation.context.contentResolver,"文件",one).apply { addItem(ClipData.Item(two)) } }
   .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  val a=launch(intent);await("分享内容已保存在本机，登录后继续选择聊天发送。")
  val model=ViewModelProvider(a)[IncomingShareModel::class.java];val id=model.batchId
  fill(0,config.getString("name"));fill(1,config.getString("password"))
  tap("登录自在队");await("选择聊天或群")
  assertTrue(runBlocking { ArchiveApi(context).me() }.isTest)
  assertEquals(2,model.state.value.batch!!.files.size);assertTrue(model.state.value.batch!!.uploaded.isEmpty())
  instrumentation.runOnMainSync { a.recreate() };SystemClock.sleep(400);await("选择聊天或群")
  assertEquals(id,model.batchId);assertEquals(2,model.state.value.batch!!.files.size)
  proof("multi-after-login-rotation");tap("取消")
  repeat(60) { if(!File(context.filesDir,"incoming-shares/$id").exists())return;SystemClock.sleep(100) }
  fail("Recreated Activity did not clear cancelled local files")
 }
 override fun tearDown() { activity?.let { a -> instrumentation.runOnMainSync { if(!a.isFinishing)a.finish() } };super.tearDown() }
}
