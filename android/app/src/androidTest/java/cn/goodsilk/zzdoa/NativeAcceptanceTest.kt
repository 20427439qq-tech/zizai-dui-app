package cn.goodsilk.zzdoa

import androidx.activity.compose.setContent
import android.test.InstrumentationTestCase
import android.content.Intent
import android.graphics.*
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.FileProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

/** Isolated emulator tests. Private website acceptance credentials are supplied at runtime, never in source/APK. */
class NativeAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private val evidence get()=File(c.getExternalFilesDir(null),"test-evidence").apply{mkdirs()}
 private var activity:MainActivity?=null
 private fun start(){activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;instrumentation.waitForIdleSync()}
 private fun nodes(root:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(root)+(0 until root.childCount).flatMap{root.getChild(it)?.let(::nodes)?:emptyList()}
 private fun all()=instrumentation.uiAutomation.rootInActiveWindow?.let(::nodes).orEmpty()
 private fun find(text:String,exact:Boolean=true)=all().filter{n->val value=n.text?.toString().orEmpty();val desc=n.contentDescription?.toString().orEmpty();n.isVisibleToUser&&(if(exact)value==text||desc==text else value.contains(text)||desc.contains(text))}.lastOrNull()
 private fun await(text:String,scroll:Boolean=false,exact:Boolean=true):AccessibilityNodeInfo {
  repeat(100){find(text,exact)?.let{return it};if(scroll&&it%5==4)all().filter{it.isScrollable}.maxByOrNull{val r=Rect();it.getBoundsInScreen(r);r.height()}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);SystemClock.sleep(100)}
  proof("failed-control");File(evidence,"failed-ui.txt").writeText(all().joinToString("\n"){"${it.text} | ${it.contentDescription}"});fail("Visible control missing: $text");throw AssertionError()
 }
 private fun tap(text:String,scroll:Boolean=false,exact:Boolean=true){val n=await(text,scroll,exact);var target:AccessibilityNodeInfo?=n;while(target!=null){if(target.isClickable&&target.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();SystemClock.sleep(180);return};target=target.parent};val b=Rect();n.getBoundsInScreen(b);val now=SystemClock.uptimeMillis();instrumentation.sendPointerSync(MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,b.exactCenterX(),b.exactCenterY(),0));instrumentation.sendPointerSync(MotionEvent.obtain(now,now+70,MotionEvent.ACTION_UP,b.exactCenterX(),b.exactCenterY(),0));instrumentation.waitForIdleSync();SystemClock.sleep(180)}
 private fun proof(name:String){instrumentation.waitForIdleSync();SystemClock.sleep(250);val bitmap=instrumentation.uiAutomation.takeScreenshot();assertNotNull(bitmap);File(evidence,"$name.png").outputStream().use{bitmap!!.compress(Bitmap.CompressFormat.PNG,100,it)}}
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};super.tearDown()}
 fun test01DemoNavigationAndDetails(){
  ArchiveApi(c).clearSession();start();tap("查看界面演示");await("暂无群聊");proof("demo-information")
  listOf("群聊","私聊","打卡","活动","我的").forEach{assertNotNull(await(it))}
  tap("私聊");await("合成队友甲");proof("demo-directory");tap("合成队友甲");await("输入消息");proof("demo-private-chat");tap("返回");tap("资料");await("联系方式");await("电话：未填写");proof("demo-contact-detail");tap("返回")
  tap("活动");await("暂无活动");proof("demo-activities")
  tap("学习");await("今日作业安排");proof("demo-tasks")
  tap("我的");tap("作业档案");await("28 条作业记录",scroll=true);proof("demo-archive")
  tap("工作计划 · 合成示例",scroll=true);await("作业详情");await("作业附件");proof("demo-detail")
  tap("处理状态");await("新图片、视频压缩后归档；历史记录以文件信息为准。",scroll=true)
  tap("归档信息");await("归档依据",scroll=true)
  tap("返回");await("作业档案");tap("返回");tap("我的乐捐与规则");await("待查询");await("已确认规则");proof("ledger-pending")
  assertTrue("No false current balance",find("0 元")==null)
 }
 fun test02DraftPersistenceAndIdentityIsolation(){
  val store=DraftStore(c);store.list(Demo.member.id).forEach(store::discard)
  val file=File(c.filesDir,"captures/technical-fixture.jpg").apply{parentFile!!.mkdirs()}
  val bitmap=Bitmap.createBitmap(320,200,Bitmap.Config.ARGB_8888);Canvas(bitmap).apply{drawColor(Color.WHITE);drawText("SYNTHETIC TEST",20f,80f,Paint().apply{color=Color.BLUE;textSize=22f})};file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.JPEG,90,it)}
  val uri=FileProvider.getUriForFile(c,c.packageName+".files",file)
  val first=store.attach(Demo.member.id,Rules.today().toString(),"work_plan",uri)
  val next=store.attach(Demo.member.id,Rules.today().toString(),"work_plan",uri)
  assertEquals(first.id,next.id);assertEquals(2,next.files.size);assertFalse(first.files.first().id==next.files.last().id)
  val restored=DraftStore(c).list(Demo.member.id).single();assertEquals(2,restored.files.size);assertEquals(digest(file.readBytes()),restored.files.first().sha256)
  assertTrue(DraftStore(c).list("unrelated-member").isEmpty())
  runBlocking{try{PendingSubmissionGateway().submit(restored){_,_->};fail("Must not claim uploaded")}catch(e:ApiFailure){assertEquals(501,e.status)}}
  ArchiveApi(c).clearSession();start();tap("查看界面演示");tap("学习");await("2 份本地草稿 · 尚未正式提交",scroll=true);tap("工作计划",scroll=true);await("technical-fixture.jpg",scroll=true);proof("draft-persisted")
  file.delete()
 }
 fun test03LiveWebsiteLoginQueryAndLogout(){
  val config=File(c.filesDir,"qa-test-access.json");assertTrue("Private runtime test credentials required",config.exists())
  val private=JSONObject(config.readText());val api=ArchiveApi(c)
  try {
   runBlocking{
    val member=api.login(private.getString("name"),private.getString("password"));assertTrue(member.isTest)
    val cat=api.catalog();assertEquals(7,cat.types.size);assertTrue(cat.members.any{it.id==member.id})
    val range=Rules.range("30",cat.today)
    val result=api.query(ArchiveFilter(range.first.toString(),range.second.toString()));assertEquals(range.first.toString(),result.start);assertEquals(range.second.toString(),result.end)
    val combined=api.query(ArchiveFilter(cat.today.withDayOfYear(1).toString(),cat.today.toString(),member.id,"written_assignment"));assertTrue(combined.items.all{it.memberId==member.id&&it.type=="written_assignment"})
    assertTrue(api.capabilities().upload)
    val sealed=c.getSharedPreferences("private_session",0).getString("sealed","").orEmpty();assertTrue(sealed.isNotEmpty());assertFalse(sealed.contains(private.getString("password")));assertFalse(sealed.contains("zzd_session"))
    val proof=JSONObject().put("origin",ArchiveApi.ORIGIN).put("testIdentity",true).put("types",cat.types.size).put("startDate",result.start).put("endDate",result.end).put("records",result.total).put("combinedFilter",true).put("uploadEnabled",true).put("cookieEncryptedAtRest",true).put("targetDebuggable",(c.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)
    File(evidence,"live-api-proof.json").writeText(proof.toString(2))
   }
   start();tap("我的");tap("作业档案");await("条作业记录",scroll=true,exact=false);proof("live-archive")
   tap("返回");await("档案与成员：作业网站",scroll=true);proof("live-profile");tap("退出登录",scroll=true);await("登录自在队")
   runBlocking{try{api.me();fail("Server must reject logged out cookie")}catch(e:ApiFailure){assertEquals(401,e.status)}}
  }finally{config.delete();api.clearSession()}
 }
 fun test04RealOaUploadWebsiteArchiveAndOssDownload(){
  val config=File(c.filesDir,"qa-upload-access.json");assertTrue(config.exists())
  val private=JSONObject(config.readText());val api=ArchiveApi(c)
  try{
   val member=runBlocking{api.login(private.getString("name"),private.getString("password"))};assertTrue(member.isTest)
   val store=DraftStore(c)
   store.forTask(member.id,Rules.today().toString(),"work_plan")?.let(store::discard)
   val file=File(c.filesDir,"captures/oa-integration-synthetic.jpg").apply{parentFile!!.mkdirs()}
   val bitmap=Bitmap.createBitmap(480,320,Bitmap.Config.ARGB_8888)
   Canvas(bitmap).apply{drawColor(Color.WHITE);drawText("OA INTEGRATION TEST",20f,90f,Paint().apply{color=Color.BLUE;textSize=26f})}
   file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.JPEG,92,it)}
   val draft=store.forTask(member.id,Rules.today().toString(),"work_plan")?.takeIf{it.files.any{f->f.name=="oa-integration-synthetic.jpg"}}?:store.attach(member.id,Rules.today().toString(),"work_plan",FileProvider.getUriForFile(c,c.packageName+".files",file))
   start();tap("学习");tap("工作计划",scroll=true);await("oa-integration-synthetic.jpg",scroll=true)
   tap("检查并提交作业",scroll=true)
   await("作业已归档，附件已发送到自在队全员群。",scroll=true);proof("oa-upload-archived")
   val restored=DraftStore(c).forTask(member.id,draft.date,draft.type)!!
   val id=restored.archivedSubmissionId;assertNotNull(id)
   runBlocking{
    val record=api.detail(id!!);assertTrue(record.isTest);assertEquals(member.id,record.memberId)
    assertTrue(record.processing.isNotEmpty());val asset=record.assets.single{it.kind!="extracted_text"};assertEquals(draft.files.single().bytes,asset.sourceBytes);assertEquals("compressed",asset.compressionStatus);assertTrue(draft.files.single().sha256!=asset.sha256)
    val downloaded=api.download(asset){_,_->};assertEquals(asset.sha256,digest(downloaded.readBytes()));assertEquals(asset.bytes,downloaded.length())
    val replay=api.gateway(api.capabilities()).submit(restored){_,_->};assertEquals(id,replay)
    val proof=JSONObject().put("origin",ArchiveApi.ORIGIN).put("submissionId",id).put("attachmentId",asset.id).put("memberId",member.id).put("isTest",true).put("bytes",asset.bytes).put("sha256",asset.sha256).put("assignmentDate",record.date).put("assignmentType",record.type).put("persistedReceipt",true).put("idempotentReplay",true).put("realOssDownloadVerified",true).put("automaticTextTaskQueued",true)
    File(evidence,"oa-upload-proof.json").writeText(proof.toString(2));downloaded.delete()
   }
   instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);instrumentation.waitForIdleSync();tap("我的");tap("作业档案");await("条作业记录",scroll=true,exact=false);proof("oa-upload-shared-archive")
   file.delete()
  }finally{config.delete();api.clearSession()}
 }
 fun test05LiveSocialAndActivities(){
  val config=File(c.filesDir,"qa-social-access.json");assertTrue(config.exists());val input=JSONObject(config.readText());val people=input.getJSONArray("members");val a=ArchiveApi(c);val b=ArchiveApi(c);val outsider=ArchiveApi(c)
  try{runBlocking{
   val ma=a.login(people.getJSONObject(0).getString("name"),people.getJSONObject(0).getString("password"));assertTrue(ma.isTest);assertTrue(ma.isSuperadmin)
   val mb=b.login(people.getJSONObject(1).getString("name"),people.getJSONObject(1).getString("password"));assertTrue(mb.isTest)
   outsider.login(people.getJSONObject(2).getString("name"),people.getJSONObject(2).getString("password"))
   val title="原生验收群 "+System.currentTimeMillis();val group=a.call("/social/groups","POST",requestData().put("name",title).put("memberIds",org.json.JSONArray(listOf(mb.id))));val id=group.getString("conversationId")
   a.call("/social/conversations/$id/messages","POST",requestData().put("text","安卓真实会话验收"))
   val read=b.call("/social/conversations/$id/messages");assertEquals("安卓真实会话验收",read.getJSONArray("items").getJSONObject(0).getString("text"))
   val chatFile=File(c.filesDir,"captures/native-chat-acceptance.txt").apply{parentFile!!.mkdirs();writeText("ANDROID CHAT OSS ACCEPTANCE "+System.currentTimeMillis())}
   val draft=prepareChatFile(c,FileProvider.getUriForFile(c,c.packageName+".files",chatFile));val assetId=a.uploadChatAttachment(id,draft)
   a.call("/social/conversations/$id/messages","POST",requestData().put("text","安卓附件验收").put("attachmentIds",org.json.JSONArray(listOf(assetId))))
   val asset=jsonRows(b.call("/social/conversations/$id/messages").getJSONArray("items")).flatMap{jsonRows(it.optJSONArray("attachments"))}.first{it.getString("attachmentId")==assetId};val downloaded=b.download(chatAsset(asset),{_,_->},chat=true);assertEquals(draft.sha256,digest(downloaded.readBytes()));downloaded.delete();File(draft.path).delete();chatFile.delete()
   try{outsider.call("/social/conversations/$id/messages");fail("nonmember must not read")}catch(e:ApiFailure){assertEquals(403,e.status)}
   a.login(people.getJSONObject(0).getString("name"),people.getJSONObject(0).getString("password"))
   start();await(title);proof("live-information");tap(title);await("安卓真实会话验收");proof("live-conversation");tap("资料");await("群名称与公告");proof("live-group-settings");tap("返回");tap("返回");tap("私聊");await(mb.name);proof("live-directory")
   val at=java.time.Instant.now();val activity=a.call("/activities","POST",requestData().put("title","原生活动验收").put("description","合成测试，不通知正式队友").put("location","测试地点").put("startsAt",at.plusSeconds(86400).toString()).put("endsAt",at.plusSeconds(90000).toString()).put("signupDeadline",at.plusSeconds(80000).toString()).put("capacity",2));val aid=activity.getString("activityId")
   b.call("/activities/$aid/registration","POST",requestData());assertEquals(1,a.call("/activities/$aid").getInt("registrationCount"))
   tap("活动");await("原生活动验收");proof("live-activities");tap("原生活动验收");await("活动报名",scroll=true);proof("live-activity-detail");tap("返回")
   a.call("/activities/$aid","PATCH",requestData().put("revision",1).put("cancelled",true));a.call("/social/groups/$id","PATCH",requestData().put("revision",1).put("operation","disband"))
   File(evidence,"native-social-proof.json").writeText(JSONObject().put("testOnly",true).put("twoMemberMessages",true).put("nonMemberDenied",true).put("activityRegistration",true).put("fiveTabs",true).put("nativeChatOssUploadDownloadSha256",true).toString(2))
  }}finally{config.delete();a.clearSession();b.clearSession();outsider.clearSession()}
 }
 fun test06FormalDirectoryNameLogin(){
  val config=File(c.filesDir,"qa-formal-access.json");assertTrue(config.exists());val input=JSONObject(config.readText());val api=ArchiveApi(c)
  try{runBlocking{
   val me=api.login(input.getString("name"),input.getString("password"));assertFalse(me.isTest)
   val rows=jsonRows(api.call("/social/directory").getJSONArray("members"));assertEquals(13,rows.count{it.optString("studentNo").matches(Regex("[0-9]{2}"))});assertEquals(11,rows.count{!it.isNull("phone")&&it.optString("phone").isNotBlank()});assertFalse(rows.any{it.optString("studentNo").startsWith("TEST-")})
   val peer=rows.first{it.getString("memberId")!=me.id};start();tap("私聊");await(peer.getString("name"),scroll=true);assertTrue(find(me.name)==null);proof("live-formal-directory")
   tap("活动");assertTrue(find("发布")==null);proof("live-member-activities")
   tap("我的");tap("退出登录",scroll=true);await("姓名")
  }}finally{config.delete();api.clearSession()}
 }
 fun test07SeparateGroupAndPrivateEntrances(){
  val config=File(c.filesDir,"qa-chat-sections.json");assertTrue(config.exists());val people=JSONObject(config.readText()).getJSONArray("members");val a=ArchiveApi(c);val b=ArchiveApi(c);var groupId=""
  try{runBlocking{
   val ma=a.login(people.getJSONObject(0).getString("name"),people.getJSONObject(0).getString("password"));val mb=b.login(people.getJSONObject(1).getString("name"),people.getJSONObject(1).getString("password"));assertTrue(ma.isTest&&mb.isTest)
   val groupName="分栏验收群 "+System.currentTimeMillis();groupId=a.call("/social/groups","POST",requestData().put("name",groupName).put("memberIds",org.json.JSONArray(listOf(mb.id)))).getString("conversationId")
   val direct=a.call("/social/conversations","POST",requestData().put("memberId",mb.id)).getString("conversationId");val marker="私聊分栏验收 "+System.currentTimeMillis();b.call("/social/conversations/$direct/messages","POST",requestData().put("text",marker))
   val summaries=jsonRows(a.call("/social/conversations").getJSONArray("items"));val summary=summaries.first{it.getString("conversationId")==direct};assertEquals(mb.id,summary.getString("peerMemberId"));assertTrue(summary.getInt("unreadCount")>0)
   a.login(people.getJSONObject(0).getString("name"),people.getJSONObject(0).getString("password"));start();await("群聊");await(groupName);assertTrue(find(mb.name)==null);assertTrue(find(marker)==null);proof("live-groups-only")
   tap("私聊");await(mb.name);await(marker);assertTrue(find(groupName)==null);proof("live-private-list")
   tap(mb.name);await(marker);await("输入消息");assertTrue(find("队友资料")==null);proof("live-direct-one-tap");tap("返回")
   val after=jsonRows(a.call("/social/conversations").getJSONArray("items")).first{it.getString("conversationId")==direct};assertEquals(0,after.getInt("unreadCount"))
   a.call("/social/groups/$groupId","PATCH",requestData().put("revision",1).put("operation","disband"));groupId=""
   File(evidence,"chat-sections-proof.json").writeText(JSONObject().put("testOnly",true).put("groupsOnly",true).put("privateOnly",true).put("tapPeerOpensConversation",true).put("peerIdStable",true).put("unreadClearedAfterVisibleRead",true).toString(2))
  }}finally{if(groupId.isNotBlank())runBlocking{runCatching{a.call("/social/groups/$groupId","PATCH",requestData().put("revision",1).put("operation","disband"))}};config.delete();a.clearSession();b.clearSession()}
 }
 fun test08VersionMenuAndCurrentCheck(){
  val config=File(c.filesDir,"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  try{runBlocking{api.login(input.getString("name"),input.getString("password"))};start();await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v${BuildConfig.VERSION_NAME}");await("进入首页自动检查新版",exact=false,scroll=true);proof("version-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("current-version");tap("确定");tap("退出登录",scroll=true)}finally{config.delete();api.clearSession()}
 }
 fun test09UpgradeFromOlderVersion(){
  val config=File(c.filesDir,"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{api.login(input.getString("name"),input.getString("password"))};config.delete();start();await("发现新版本 0.3.2");await("当前版本 0.3.1");proof("update-prompt");tap("确定");await("Allow from this source");proof("install-permission-guidance")
 }

 fun test10GroupAssistants(){
  val config=File(c.filesDir,"qa-assistants.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  try{runBlocking{api.login(input.getString("name"),input.getString("password"))};start();await(input.getString("groupName"));tap(input.getString("groupName"));await("@自在拾光");await("@自在账房");proof("assistant-chips")
   fun composeMessage(value:String){val inputNode=all().first{it.isEditable};val args=android.os.Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);assertTrue(inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args));instrumentation.waitForIdleSync()}
   tap("@自在拾光");composeMessage("@自在拾光 2025年 回忆");tap("发送");await("未找到",scroll=true,exact=false);proof("memory-no-fiction")
   tap("@自在账房");composeMessage("@自在账房 查账");tap("发送");await("当前群乐捐账本",scroll=true,exact=false);proof("finance-ledger-reply")
   tap("资料");await("自在拾光",scroll=true);await("AI 助手",scroll=true,exact=false);proof("assistant-group-members");tap("返回");tap("返回");tap("我的");tap("我的乐捐与规则",scroll=true);await("余额",exact=false,scroll=true);proof("my-ledger-live")
  }finally{config.delete();runBlocking{runCatching{api.logout()}};api.clearSession()}
 }

 fun test11PublishedUpgrade(){
  val config=File(c.filesDir,"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c);runBlocking{api.login(input.getString("name"),input.getString("password"))};config.delete();start();await("发现新版本 ${BuildConfig.VERSION_NAME}");await("当前版本 0.3.2");await("自在拾光",exact=false);proof("upgrade-040-prompt");tap("确定");var ready=false;for(attempt in 0 until 200){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System install or permission page not shown",ready);proof("upgrade-040-install-ready")
 }

 fun test12ChatSystemInsets(){
  val config=File(c.filesDir,"qa-assistants.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  try{runBlocking{api.login(input.getString("name"),input.getString("password"))};start();await(input.getString("groupName"));tap(input.getString("groupName"));await("输入消息");val field=all().first{it.isEditable};val rect=Rect();field.getBoundsInScreen(rect);val nav=androidx.core.view.ViewCompat.getRootWindowInsets(activity!!.window.decorView)?.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom?:0;val height=c.resources.displayMetrics.heightPixels;File(evidence,"chat-insets.json").writeText(JSONObject().put("editableBottom",rect.bottom).put("windowHeight",height).put("navigationBar",nav).toString(2));val footer=Rect();await("服务端接收后会显示消息；不代表对方已读。").getBoundsInScreen(footer);proof("chat-insets-fixed");assertTrue("Chat input overlaps system navigation",rect.bottom<=height-nav);assertTrue("Chat footer overlaps system navigation",footer.bottom<=height-nav)
   field.performAction(AccessibilityNodeInfo.ACTION_CLICK);SystemClock.sleep(700);val keyboardRect=Rect();all().first{it.isEditable}.getBoundsInScreen(keyboardRect);proof("chat-keyboard-fixed");assertTrue("Chat input did not move above keyboard",keyboardRect.bottom<rect.bottom-300)
  }finally{config.delete();runBlocking{runCatching{api.logout()}};api.clearSession()}
 }

 fun test13AutomaticContributionScreenshot(){
  val config=File(c.filesDir,"qa-scheduler.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  try{
   val member=runBlocking{api.login(input.getString("name"),input.getString("password"))};assertTrue(member.isTest)
   val filename=input.getString("fixtureFilename")
   start();tap("学习");await("刷新提交状态");await("已按时提交",scroll=true);proof("automatic-task-status");tap("我的");tap("我的乐捐与规则",scroll=true);await("自动查漏已启用",scroll=true,exact=false);tap("上传付款截图",scroll=true,exact=false);if(find("List view")!=null)tap("List view");await(filename,scroll=true);proof("payment-document-picker");tap(filename,scroll=true);await("付款截图已入账，群内已生成收款通知。",scroll=true);proof("automatic-payment-confirmed")
   val book=runBlocking{jsonRows(api.call("/ledger/me").getJSONArray("books")).first{it.optString("conversationId")==input.getString("groupId")}};assertEquals(300000L,book.getLong("receivedCents"));assertTrue(jsonRows(book.getJSONArray("ownCharges")).all{it.optBoolean("paid")})
   tap("返回");tap("群聊");tap(input.getString("groupName"));await("收到",scroll=true,exact=false);proof("automatic-payment-group-notice")
  }finally{config.delete();runBlocking{runCatching{api.logout()}};api.clearSession()}
 }
 fun test14PublishedUpgradeFrom041(){
  val config=File(c.filesDir,"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c);runBlocking{api.login(input.getString("name"),input.getString("password"))};config.delete();start();await("发现新版本 ${BuildConfig.VERSION_NAME}");await("当前版本 0.4.1");await("每人每项",exact=false);proof("upgrade-050-prompt");tap("确定");var ready=false;for(attempt in 0 until 200){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System install or permission page not shown",ready);proof("upgrade-050-install-ready")
 }

 fun test15LiveChatMediaAndReadReceipts(){
  val config=File(c.filesDir,"qa-chat-access.json");val input=JSONObject(config.readText());val people=input.getJSONArray("members");val a=ArchiveApi(c);val b=ArchiveApi(c);var groupId=""
  try{
   val ma=runBlocking{a.login(people.getJSONObject(0).getString("name"),people.getJSONObject(0).getString("password"))};val mb=runBlocking{b.login(people.getJSONObject(1).getString("name"),people.getJSONObject(1).getString("password"))};assertTrue(ma.isTest&&mb.isTest)
   val title="附件与回执验收 "+System.currentTimeMillis();groupId=runBlocking{a.call("/social/groups","POST",requestData().put("name",title).put("memberIds",org.json.JSONArray(listOf(mb.id)))).getString("conversationId")}
   fun rows(api:ArchiveApi,id:String)=runBlocking{jsonRows(api.call("/social/conversations/$id/messages").getJSONArray("items"))}
   fun send(api:ArchiveApi,id:String,text:String,asset:String?=null)=runBlocking{api.call("/social/conversations/$id/messages","POST",requestData().put("text",text).put("attachmentIds",org.json.JSONArray(if(asset==null)emptyList<String>()else listOf(asset))))}
   val assets=mutableListOf<Asset>()
   for(name in listOf("synthetic-image.png","synthetic-video.webm","synthetic-audio.wav","synthetic-file.docx")){
    val file=File(c.filesDir,"captures/chat-fixtures/$name");assertTrue(file.isFile);val draft=runBlocking{prepareChatFile(c,FileProvider.getUriForFile(c,c.packageName+".files",file))};val aid=runBlocking{a.uploadChatAttachment(groupId,draft)};send(a,groupId,"",aid);val asset=chatAsset(rows(b,groupId).flatMap{jsonRows(it.optJSONArray("attachments"))}.single{it.getString("attachmentId")==aid});assets.add(asset)
    val actual=runBlocking{b.download(asset,{_,_->},true)};assertEquals(draft.sha256,digest(actual.readBytes()));actual.delete();File(draft.path).delete()
    if(asset.mime.startsWith("image/")||asset.mime.startsWith("video/")){assertTrue(asset.previewAvailable);assertTrue(asset.width>0&&asset.height>0);if(asset.mime.startsWith("video/"))assertTrue(asset.durationMillis>0);val thumb=runBlocking{b.download(asset,{_,_->},true,true)};assertTrue(thumb.length() in 1..524288);assertNotNull(android.graphics.BitmapFactory.decodeFile(thumb.path))}
   }
   assertTrue(rows(a,groupId).all{it.getInt("readCount")==0})
   // Only entering the visible conversation sends the reading acknowledgment.
   start();await(title);tap(title);await("查看附件：synthetic-image.png");await("synthetic-file.docx");SystemClock.sleep(1000);assertTrue(rows(a,groupId).all{it.getInt("readCount")==1});proof("chat-live-incoming-media")
   tap("查看附件：synthetic-image.png");await("保存归档文件");proof("chat-live-image-preview");tap("关闭预览")
   tap("查看附件：synthetic-video.webm");await("保存归档文件");proof("chat-live-video-preview");tap("关闭预览")
   tap("synthetic-audio.wav");await("暂停录音");proof("chat-live-audio-playback");tap("关闭预览")
   assertChatDocumentOpened(assets.last().name, assets.last().mime, assets.last().sha256)
   val own="群聊回执刷新验收 "+System.currentTimeMillis();send(b,groupId,own);await(own);await("对方未读");proof("chat-group-unread")
   val latest=rows(a,groupId).last().getInt("seq");runBlocking{a.call("/social/conversations/$groupId/read","POST",requestData().put("lastReadSeq",latest))};await("1人已读");proof("chat-group-read-count")
   instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);SystemClock.sleep(500);val background="后台不计阅读 "+System.currentTimeMillis();send(a,groupId,background);SystemClock.sleep(4500);assertEquals(0,rows(a,groupId).last().getInt("readCount"));start();await(title);tap(title);await(background);SystemClock.sleep(500);assertEquals(1,rows(a,groupId).last().getInt("readCount"));tap("返回")
   val direct=runBlocking{a.call("/social/conversations","POST",requestData().put("memberId",mb.id)).getString("conversationId")};val directText="私聊附件回执 "+System.currentTimeMillis();send(a,direct,directText);assertEquals(0,rows(a,direct).last().getInt("readCount"));tap("私聊");tap(ma.name);await(directText);SystemClock.sleep(500);assertEquals(1,rows(a,direct).last().getInt("readCount"))
   val privateOwn="私聊灰勾刷新 "+System.currentTimeMillis();send(b,direct,privateOwn);await(privateOwn);await("对方未读");proof("chat-direct-unread");runBlocking{a.call("/social/conversations/$direct/read","POST",requestData().put("lastReadSeq",rows(a,direct).last().getInt("seq")))};await("对方已读");proof("chat-direct-read-grey-check")
   File(evidence,"chat-live-proof.json").writeText(JSONObject().put("origin",ArchiveApi.ORIGIN).put("testIdentitiesOnly",true).put("realOssFourOriginalsSha256",true).put("imageAndVideoThumbnails",true).put("getDoesNotRead",true).put("foregroundVisibleRead",true).put("backgroundDoesNotRead",true).put("senderReceiptRefresh",true).put("groupDistinctReader",1).put("privateGreyCheck",true).put("imageVideoAudioAndFileOpened",true).toString(2))
  }finally{if(groupId.isNotEmpty())runCatching{runBlocking{val g=a.call("/social/groups/$groupId");a.call("/social/groups/$groupId","PATCH",requestData().put("operation","disband").put("revision",g.getInt("revision")))}};config.delete();a.clearSession();b.clearSession()}
 }
 private fun assertChatDocumentOpened(name: String, mime: String, sha: String) {
   val opened = java.util.concurrent.ArrayBlockingQueue<Intent>(1)
   val viewer = object : android.app.Instrumentation.ActivityMonitor() {
    override fun onStartActivity(intent: Intent): android.app.Instrumentation.ActivityResult? {
     if (intent.action != Intent.ACTION_VIEW || intent.data?.authority != c.packageName + ".files") return null
     opened.offer(Intent(intent))
     return android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_OK, null)
    }
   }
   instrumentation.addMonitor(viewer)
   try {
    tap(name)
    val request = opened.poll(15, java.util.concurrent.TimeUnit.SECONDS)
     ?: throw AssertionError("群聊文档第一次点击应调用系统打开动作")
    val uri = requireNotNull(request.data)
    assertEquals("content", uri.scheme)
    assertEquals(mime, request.type)
    assertTrue(request.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    assertEquals(uri, request.clipData!!.getItemAt(0).uri)
    c.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)!!.use {
     assertTrue(it.moveToFirst())
     assertEquals(name, it.getString(0))
    }
    assertEquals(sha, c.contentResolver.openInputStream(uri)!!.use { digest(it.readBytes()) })
    proof("chat-live-file-direct-open")
   } finally {
    instrumentation.removeMonitor(viewer)
   }
 }

 fun testGroupDocumentLaunchesViewerFromFirstTap() = withSyntheticGroupDocument(::assertChatDocumentOpened)

 fun testGroupDocumentCanChooseAnotherAppWhenViewerDoesNotOpen() {
  withSyntheticGroupDocument { name, mime, sha ->
   assertChatDocumentOpened(name, mime, sha)
   await("保存文件")
   val choices = java.util.concurrent.ArrayBlockingQueue<Intent>(1)
   val monitor = object : android.app.Instrumentation.ActivityMonitor() {
    override fun onStartActivity(intent: Intent): android.app.Instrumentation.ActivityResult? {
     if (intent.action != Intent.ACTION_CHOOSER) return null
     choices.offer(Intent(intent))
     return android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_OK, null)
    }
   }
   instrumentation.addMonitor(monitor)
   try {
    tap("选择打开应用")
    val chooser = choices.poll(10, java.util.concurrent.TimeUnit.SECONDS)
     ?: throw AssertionError("选别的应用应打开系统选择器")
    @Suppress("DEPRECATION")
    val request = requireNotNull(chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
    val uri = requireNotNull(request.data)
    assertEquals(Intent.ACTION_VIEW, request.action)
    assertEquals(mime, request.type)
    assertEquals(uri, chooser.clipData!!.getItemAt(0).uri)
    assertTrue(chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    assertEquals(sha, c.contentResolver.openInputStream(uri)!!.use { digest(it.readBytes()) })
   } finally {
    instrumentation.removeMonitor(monitor)
   }
  }
 }

 private fun withSyntheticGroupDocument(checkDocument: (String, String, String) -> Unit) {
  val config = File(c.filesDir, "qa-chat-access.json")
  val members = JSONObject(config.readText()).getJSONArray("members")
  val sender = ArchiveApi(c)
  val viewer = ArchiveApi(c)
  var groupId = ""
  var messageId = ""
  try {
   val first = members.getJSONObject(0)
   assertTrue(runBlocking { sender.login(first.getString("name"), first.getString("password")) }.isTest)
   groupId = runBlocking { sender.capabilities() }.assignmentGroupId
   assertTrue(groupId.isNotBlank())
   val groupName = runBlocking { sender.call("/social/groups/$groupId") }.getString("name")
   val file = File(c.filesDir, "captures/chat-fixtures/synthetic-file.docx")
   val id = java.util.UUID.randomUUID().toString()
   val name = "合成群聊文档-${id.take(8)}.docx"
   val mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
   val sha = digest(file.readBytes())
   val draft = DraftFile(id, name, mime, file.length(), sha, file.path)
   messageId = runBlocking {
    val attachment = sender.uploadChatAttachment(groupId, draft)
    sender.call("/social/conversations/$groupId/messages", "POST",
     requestData().put("text", "").put("attachmentIds", org.json.JSONArray(listOf(attachment))))
   }.getString("messageId")
   val second = members.getJSONObject(1)
   assertTrue(runBlocking { viewer.login(second.getString("name"), second.getString("password")) }.isTest)
   assertEquals(groupId, runBlocking { viewer.capabilities() }.assignmentGroupId)
   start()
   for (attempt in 0 until 100) {
    if (find("稍后") != null) {
     tap("稍后")
     break
    }
    if (find(groupName) != null) break
    SystemClock.sleep(100)
   }
   tap(groupName)
   checkDocument(name, mime, sha)
  } finally {
   if (messageId.isNotBlank()) runBlocking {
    sender.call("/social/conversations/$groupId/message-actions", "POST",
     requestData().put("operation", "recall").put("messageIds", org.json.JSONArray(listOf(messageId))))
   }
   config.delete()
   sender.clearSession()
   viewer.clearSession()
  }
 }

 fun test16PublishedUpgradeFrom050(){
  val config=File(c.filesDir,"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c);runBlocking{api.login(input.getString("name"),input.getString("password"))};config.delete();start();await("发现新版本 ${BuildConfig.VERSION_NAME}");await("当前版本 0.5.0");await("空心圈",exact=false);proof("upgrade-060-prompt");tap("确定");var ready=false;for(attempt in 0 until 200){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System install or permission page not shown",ready);proof("upgrade-060-install-ready")
 }

 fun test18ChatFullScreenAndKeyboard(){
  val automation=instrumentation.uiAutomation;val info=automation.serviceInfo;info.flags=info.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;automation.serviceInfo=info
  ArchiveApi(c).clearSession();start();tap("查看界面演示");tap("私聊");tap("合成队友甲");await("输入消息");SystemClock.sleep(1000);if(find("Got it")!=null)tap("Got it");await("输入消息");proof("chat-fullscreen-before-keyboard")
  assertNull("Bottom explanatory strip must be removed",find("服务端接收后会显示消息；不代表对方已读。"));val root=Rect();instrumentation.uiAutomation.rootInActiveWindow.getBoundsInScreen(root);val height=c.resources.displayMetrics.heightPixels;assertEquals("Chat must start at physical top",0,root.top);assertEquals("Chat must reach physical bottom",height,root.bottom)
  tap("输入消息");var imeTop:Int?=null;repeat(40){if(imeTop==null){instrumentation.runOnMainSync{val inset=androidx.core.view.ViewCompat.getRootWindowInsets(activity!!.window.decorView);if(inset?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())==true)imeTop=height-inset.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom};SystemClock.sleep(100)}};SystemClock.sleep(600);instrumentation.runOnMainSync{val inset=androidx.core.view.ViewCompat.getRootWindowInsets(activity!!.window.decorView);if(inset?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())==true)imeTop=height-inset.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom};proof("chat-fullscreen-keyboard-state");assertNotNull("Software keyboard must be visible",imeTop);val field=all().first{it.isEditable};val b=Rect();field.getBoundsInScreen(b);assertTrue("Input must remain above keyboard",b.bottom<=imeTop!!);assertTrue("No extra strip above keyboard",imeTop!!-b.bottom<=c.resources.displayMetrics.density*24);proof("chat-fullscreen-keyboard");File(evidence,"chat-fullscreen-proof.json").writeText(JSONObject().put("screenHeight",height).put("windowTop",root.top).put("windowBottom",root.bottom).put("noFooter",true).put("inputBottom",b.bottom).put("keyboardTop",imeTop).toString(2))
 }

 fun test19LiveExtractedAssignmentText(){
  val config=File(c.filesDir,"qa-extraction-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  try{val me=runBlocking{api.login(input.getString("name"),input.getString("password"))};assertTrue(me.isTest);val selected=runBlocking{api.detail(input.getString("assignmentId"))};assertTrue(selected.processing.any{it.status=="done"&&!it.text.isNullOrBlank()});assertTrue(selected.assets.any{it.kind=="extracted_text"&&it.status=="archived"});start();instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{AssignmentDialog(selected,api,false){}}}};await("处理状态");tap("处理状态");await("文字已归档",scroll=true);await("机器提取文字",scroll=true,exact=false);proof("assignment-extracted-text-live");File(evidence,"native-extraction-proof.json").writeText(JSONObject().put("realWebsite",true).put("testIdentityOnly",true).put("processingCompleted",true).put("derivativeTxtInAssets",true).put("machineReviewNoticeVisible",true).toString(2))}finally{config.delete();api.clearSession()}
 }
 fun test20PublishedUpgradeFrom060(){
  val config=File(c.filesDir,"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c);runBlocking{api.login(input.getString("name"),input.getString("password"))};config.delete();start();await("发现新版本 ${BuildConfig.VERSION_NAME}");await("当前版本 0.6.0");await("全屏",exact=false);proof("upgrade-070-prompt");tap("确定");var ready=false;for(attempt in 0 until 200){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System install or permission page not shown",ready);proof("upgrade-070-install-ready")
 }

 fun test21GroupHomeworkEntryAndCompressedMedia(){
  val input=JSONObject(File(c.filesDir,"qa-homework-access.json").readText());val api=ArchiveApi(c)
  val me=runBlocking{api.login(input.getString("name"),input.getString("password"))};assertTrue(me.isTest)
  val gid=input.getString("groupId");val sid=input.getString("assignmentId")
  val detail=runBlocking{api.detail(sid)};val image=detail.assets.first{it.mime.startsWith("image/")};assertEquals("compressed",image.compressionStatus);assertTrue(image.sourceBytes>image.bytes)
  start();await("群聊");tap(input.getString("groupName"),exact=false);await("发作业");proof("homework-group-attachments")
  tap("发作业");await("选择作业类型");tap("视频日记");await("群聊交作业");await("检查并提交作业",scroll=true);proof("homework-group-editor")
  tap("返回");await("输入消息");tap("返回");tap("我的");tap("作业档案");await("作业档案");proof("homework-archive")
 }

 fun test22CompressedVideoGroupPreview(){
  val input=JSONObject(File(c.filesDir,"qa-homework-access.json").readText());val api=ArchiveApi(c)
  assertTrue(runBlocking{api.login(input.getString("name"),input.getString("password"))}.isTest)
  val rows=runBlocking{jsonRows(api.call("/social/conversations/${input.getString("groupId")}/messages").getJSONArray("items"))}
  val asset=chatAsset(rows.flatMap{jsonRows(it.optJSONArray("attachments"))}.first{it.optString("contentType").startsWith("video/")})
  val file=runBlocking{api.download(asset,{_,_->},true)}
  val reader=android.media.MediaMetadataRetriever();try{reader.setDataSource(file.path);assertNotNull(reader.getFrameAtTime(1000000));assertTrue((reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt()?:0)<=1280)}finally{reader.release();file.delete()}
  start();tap(input.getString("groupName"),exact=false);await("发作业")
  val label="查看附件：${asset.name}";for(i in 0 until 12){if(find(label)!=null)break;all().filter{it.isScrollable}.lastOrNull()?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);SystemClock.sleep(200)}
  tap(label);await("保存归档文件");SystemClock.sleep(1500);assertTrue(find("设备暂不能播放",exact=false)==null);proof("homework-compressed-video-playing");tap("关闭预览")
 }

 fun test23PublishedUpgradeFrom070(){
  val config=File(c.filesDir,"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c);runBlocking{api.login(input.getString("name"),input.getString("password"))};config.delete();start();await("发现新版本 0.8.0");await("当前版本 0.7.0");await("压缩",exact=false);proof("upgrade-080-prompt");tap("确定");var ready=false;for(attempt in 0 until 200){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-080-install-ready")
 }

 fun test24DirectAllMemberGroupAndGreetings(){
  val input=JSONObject(File(c.filesDir,"qa-homework-access.json").readText());val api=ArchiveApi(c)
  assertTrue(runBlocking{api.login(input.getString("name"),input.getString("password"))}.isTest)
  start();await(input.getString("groupName"));await("输入消息");await("发作业")
  assertTrue(find("搜索群聊")==null);assertTrue(find("创建群聊",exact=false)==null);assertTrue(find("＋")!=null);val attachmentBounds=Rect();find("＋")!!.getBoundsInScreen(attachmentBounds);assertTrue(attachmentBounds.top>c.resources.displayMetrics.heightPixels/2)
  proof("direct-all-member-group")
  tap("资料");await("群资料");assertTrue(find("退出群聊")==null);assertTrue(find("解散群聊")==null);assertTrue(find("添加成员")==null);proof("fixed-group-members")
  tap("返回");await("输入消息");tap("返回");await("我的");tap("私聊");await("点击队友姓名私聊",exact=false);tap("群聊");await("输入消息");proof("group-tab-direct-reentry")
 }
 fun test25PublishedUpgradeFrom080(){
  val config=File(c.filesDir,"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{api.login(input.getString("name"),input.getString("password"))};config.delete();start();await("发现新版本 0.9.0");await("当前版本 0.8.0");await("早安",exact=false);proof("upgrade-090-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-090-install-ready")
 }

 fun test26AtMemberPickerSingleMultiSearchAndCancel(){
  val input=JSONObject(File(c.filesDir,"qa-homework-access.json").readText());val api=ArchiveApi(c)
  val me=runBlocking{api.login(input.getString("name"),input.getString("password"))};assertTrue(me.isTest)
  val group=runBlocking{api.call("/social/groups/${input.getString("groupId")}")};val people=jsonRows(group.getJSONArray("members"));val person=people.first{!it.optBoolean("isBot")}.getString("name")
  val before=runBlocking{api.call("/social/conversations/${input.getString("groupId")}/messages")}.getJSONArray("items").length()
  fun edit(value:String){val node=await(if(find("选择提醒的人")!=null)"搜索群成员"else "消息输入框");var editor=node;while(!editor.isEditable&&editor.parent!=null)editor=editor.parent;val args=android.os.Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);assertTrue(editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args));instrumentation.waitForIdleSync();SystemClock.sleep(250)}
  start();await("输入消息");edit("提及测试@");await("选择提醒的人");await("多选");await("选择提醒$person");proof("mention-sheet-initial")
  edit("拾光");await("选择提醒自在拾光");proof("mention-search-before-assert");assertTrue(find("选择提醒$person")==null);proof("mention-search-ai");tap("选择提醒自在拾光");await("提及测试 @自在拾光 ");proof("mention-insert-at-caret");instrumentation.sendStringSync("ok");await("提及测试 @自在拾光 ok")
  edit("多选测试@");await("选择提醒的人");tap("多选");tap("选择提醒$person");tap("选择提醒自在拾光");await("完成(2)");proof("mention-multi-selected");tap("完成(2)");await("多选测试 @$person @自在拾光 ");proof("mention-multi-inserted")
  edit("保留原文@");await("选择提醒的人");tap("关闭人员选择");await("保留原文@");proof("mention-cancel-preserves-text")
  assertEquals(before,runBlocking{api.call("/social/conversations/${input.getString("groupId")}/messages")}.getJSONArray("items").length())
  edit("");tap("返回");tap("私聊");await("点击队友姓名私聊",exact=false)
  val peer=people.first{!it.optBoolean("isBot")&&it.getString("memberId")!=me.id}.getString("name");tap(peer);await("输入消息");edit("私聊@");assertTrue(find("选择提醒的人")==null);proof("private-at-no-group-picker")
 }

 fun test27PublishedUpgradeFrom090(){
  val config=File(c.filesDir,"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{api.login(input.getString("name"),input.getString("password"))};config.delete();start();await("发现新版本 0.9.1");await("当前版本 0.9.0");await("成员选择面板",exact=false);proof("upgrade-091-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-091-install-ready")
 }

 fun test28MentionReminderLocatesHistoryAndClearsOneByOne(){
  val input=JSONObject(File(c.filesDir,"qa-mention-alerts.json").readText());val api=ArchiveApi(c)
  assertTrue(runBlocking{api.login(input.getString("name"),input.getString("password"))}.isTest)
  val gid=input.getString("groupId")
  fun pending()=runBlocking{api.call("/social/conversations/$gid/mentions")}.getInt("pendingCount")
  assertEquals(2,pending());start();await("有人@我",exact=false);proof("mention-pending-banner")
  start();await("有人@我",exact=false);assertEquals(2,pending());proof("mention-survives-reentry")
  tap("有人@我",exact=false);await(input.getString("firstText"));await("回到最新消息");assertTrue(all().any{it.stateDescription?.toString()?.contains("提及："+input.getString("name"))==true});
  for(attempt in 0 until 100){if(pending()==1)break;SystemClock.sleep(100)};assertEquals(1,pending());proof("mention-old-message-located")
  tap("有人@我",exact=false);await(input.getString("secondText"));for(attempt in 0 until 100){if(pending()==0)break;SystemClock.sleep(100)};assertEquals(0,pending());proof("mention-second-message-located")
  tap("回到最新消息");await(input.getString("secondText"));assertTrue(find("有人@我",exact=false)==null);proof("mention-back-to-latest")
 }
 fun test29PublishedUpgradeFrom091(){
  val config=File(c.filesDir,"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{api.login(input.getString("name"),input.getString("password"))};config.delete();start();await("发现新版本 0.9.2");await("当前版本 0.9.1");await("有人@我",exact=false);proof("upgrade-092-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-092-install-ready")
 }

 fun test31PublishedUpgradeFrom093(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.4")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.4");await("当前版本 0.9.3");await("长按消息",exact=false);proof("upgrade-094-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-094-install-ready")
 }
 fun test32Current094VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.4");await("长按消息",exact=false);proof("version-094-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-094-current");tap("确定")}finally{api.clearSession()}
 }
 fun test33PublishedUpgradeFrom094(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.5")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.5");await("当前版本 0.9.4");await("首批消息",exact=false);proof("upgrade-095-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-095-install-ready")
 }
 fun test34Current095VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.5");await("首批消息",exact=false);proof("version-095-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-095-current");tap("确定")}finally{api.clearSession()}
 }
 fun test35PublishedUpgradeFrom094To096(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.6")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.6");await("当前版本 0.9.4");await("移除聊天顶部",exact=false);proof("upgrade-096-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-096-install-ready")
 }
 fun test36Current096VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.6");await("移除聊天顶部",exact=false);proof("version-096-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-096-current");tap("确定")}finally{api.clearSession()}
 }
 fun test37PublishedUpgradeFrom096To097(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.7")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.7");await("当前版本 0.9.6");await("图库",exact=false);proof("upgrade-097-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-097-install-ready")
 }
 fun test38Current097VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.7");await("圆环",exact=false);proof("version-097-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-097-current");tap("确定")}finally{api.clearSession()}
 }
 fun test39PublishedUpgradeFrom096To098(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.8")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.8");await("当前版本 0.9.6");await("图库",exact=false);proof("upgrade-098-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-098-install-ready")
 }

 fun test40Current098VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.8");await("圆环",exact=false);proof("version-098-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-098-current");tap("确定")}finally{api.clearSession()}
 }
 fun test41PublishedUpgradeFrom098To099(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.9")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.9");await("当前版本 0.9.8");await("超时",exact=false);proof("upgrade-099-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-099-install-ready")
 }

 fun test42Current099VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.9");await("超时",exact=false);proof("version-099-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-099-current");tap("确定")}finally{api.clearSession()}
 }
 fun test43PublishedUpgradeFrom099To0910(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.10")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.10");await("当前版本 0.9.9");await("对齐",exact=false);proof("upgrade-0910-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0910-install-ready")
 }


 fun test44Current0910VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.10");await("对齐",exact=false);proof("version-0910-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0910-current");tap("确定")}finally{api.clearSession()}
 }
 fun test45PublishedUpgradeFrom0910To0911(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.11")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.11");await("当前版本 0.9.10");await("打卡页",exact=false);proof("upgrade-0911-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0911-install-ready")
 }



 fun test46Current0911VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.11");await("打卡页",exact=false);proof("version-0911-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0911-current");tap("确定")}finally{api.clearSession()}
 } fun test47PublishedUpgradeFrom0911To0912(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.12")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.12");await("当前版本 0.9.11");await("活动升级",exact=false);proof("upgrade-0912-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0912-install-ready")
 }



 fun test48Current0912VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.12");await("活动升级",exact=false);proof("version-0912-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0912-current");tap("确定")}finally{api.clearSession()}
 } fun test49PublishedUpgradeFrom0912To0913(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.13")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.13");await("当前版本 0.9.12");await("全员发起活动",exact=false);proof("upgrade-0913-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0913-install-ready")
 }



 fun test50Current0913VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.13");await("全员发起活动",exact=false);proof("version-0913-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0913-current");tap("确定")}finally{api.clearSession()}
 } fun test51PublishedUpgradeFrom0913To0914(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.14")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.14");await("当前版本 0.9.13");await("活动封面",exact=false);proof("upgrade-0914-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0914-install-ready")
 }



 fun test52Current0914VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.14");await("活动封面",exact=false);proof("version-0914-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0914-current");tap("确定")}finally{api.clearSession()}
 }
 fun test53PublishedUpgradeFrom0914To0915(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.15")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.15");await("当前版本 0.9.14");await("活动报名",exact=false);proof("upgrade-0915-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0915-install-ready")
 }



 fun test54Current0915VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.15");await("活动报名",exact=false);proof("version-0915-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0915-current");tap("确定")}finally{api.clearSession()}
 }
 fun test55PublishedUpgradeFrom0915To0916(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.16")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.16");await("当前版本 0.9.15");await("活动地点与起止日期",exact=false);proof("upgrade-0916-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0916-install-ready")
 }



 fun test56Current0916VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.16");await("活动地点与起止日期",exact=false);proof("version-0916-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0916-current");tap("确定")}finally{api.clearSession()}
 }
 fun test57PublishedUpgradeFrom0916To0917(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.17")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.17");await("当前版本 0.9.16");await("活动封面新增提示词弹窗",exact=false);proof("upgrade-0917-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0917-install-ready")
 }



 fun test58Current0917VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.17");await("活动封面新增提示词弹窗",exact=false);proof("version-0917-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0917-current");tap("确定")}finally{api.clearSession()}
 }
 fun test59Current0918VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.18");await("顶部左侧新增放大镜",exact=false);proof("version-0918-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0918-current");tap("确定")}finally{/* Keep this test-domain session for the immediate UI inspection; the runbook logs it out afterwards. */}
 }
 fun test60PublishedUpgradeFrom0918To0919(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.19")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.19");await("当前版本 0.9.18");await("全员群直接发送照片",exact=false);proof("upgrade-0919-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0919-install-ready")
 }



 fun test61Current0919VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.19");await("全员群直接发送照片",exact=false);proof("version-0919-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0919-current");tap("确定")}finally{api.clearSession()}
 }
 fun test62PublishedUpgradeFrom0919To0920(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.20")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.20");await("当前版本 0.9.19");await("作业详情默认直接显示识别文字",exact=false);proof("upgrade-0920-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0920-install-ready")
 }



 fun test63Current0920VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.20");await("作业详情默认直接显示识别文字",exact=false);proof("version-0920-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0920-current");tap("确定")}finally{runBlocking{runCatching{api.me();api.logout()}}}
 } fun test64PublishedUpgradeFrom0920To0921(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.21")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.21");await("当前版本 0.9.20");await("群聊图片和附件的已读圈紧贴文件",exact=false);proof("upgrade-0921-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0921-install-ready")
 }



 fun test65Current0921VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.21");await("群聊图片和附件的已读圈紧贴文件",exact=false);proof("version-0921-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0921-current");tap("确定")}finally{runBlocking{runCatching{api.me();api.logout()}}}
 }

 fun test66PublishedUpgradeFrom0921To0922(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.22")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.22");await("当前版本 0.9.21");await("自在拾光和自在账房支持连续追问",exact=false);proof("upgrade-0922-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0922-install-ready")
 }
 fun test67Current0922VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.22");await("自在拾光和自在账房支持连续追问",exact=false);proof("version-0922-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0922-current");tap("确定")}finally{runBlocking{runCatching{api.me();api.logout()}}}
 }
 fun test68PublishedUpgradeFrom0922To0923(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.23")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.23");await("当前版本 0.9.22");await("新增“我的→AI记忆”",exact=false);proof("upgrade-0923-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0923-install-ready")
 }
 fun test69Current0923VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.23");await("新增“我的→AI记忆”",exact=false);proof("version-0923-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0923-current");tap("确定")}finally{runBlocking{runCatching{api.me();api.logout()}}}
 }
 fun test70PublishedUpgradeFrom0923To0924(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.24")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.24");await("当前版本 0.9.23");await("修复群聊顶部辅助入口逐行堆叠",exact=false);proof("upgrade-0924-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0924-install-ready")
 }
 fun test71Current0924VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.24");await("修复群聊顶部辅助入口逐行堆叠",exact=false);proof("version-0924-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0924-current");tap("确定")}finally{runBlocking{runCatching{api.me();api.logout()}}}
 }
 fun test72PublishedUpgradeFrom0924To0925(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.25")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.25");await("当前版本 0.9.24");await("全员群标题居中",exact=false);proof("upgrade-0925-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0925-install-ready")
 }
 fun test73Current0925VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.25");await("全员群标题居中",exact=false);proof("version-0925-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0925-current");tap("确定")}finally{runBlocking{runCatching{api.me();api.logout()}}}
 }
 fun test74PublishedUpgradeFrom0925To0926(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());val api=ArchiveApi(c)
  runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};config.delete();start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("发现新版本 0.9.26")!=null)break;SystemClock.sleep(100)};await("发现新版本 0.9.26");await("当前版本 0.9.25");await("聊天信息按学号排序",exact=false);proof("upgrade-0926-prompt");tap("确定")
  var ready=false;for(attempt in 0 until 600){if(find("Allow from this source")!=null||find("Do you want to update this app?")!=null){ready=true;break};SystemClock.sleep(100)};assertTrue("System installer not shown",ready);proof("upgrade-0926-install-ready")
 }
 fun test75Current0926VersionNotes(){
  val config=File(c.getExternalFilesDir(null),"qa-update-access.json");val input=JSONObject(config.readText());config.delete();val api=ArchiveApi(c)
  try{runBlocking{assertTrue(api.login(input.getString("name"),input.getString("password")).isTest)};start();for(attempt in 0 until 40){if(find("开启群聊@提醒")!=null){tap("稍后");break};if(find("输入消息")!=null)break;SystemClock.sleep(100)};await("输入消息");tap("返回");tap("我的");tap("版本说明",scroll=true);await("当前版本 v0.9.26");await("聊天信息按学号排序",exact=false);proof("version-0926-notes");tap("返回");tap("检查更新",scroll=true);await("已是最新版本");proof("version-0926-current");tap("确定")}finally{runBlocking{runCatching{api.me();api.logout()}}}
 }
}
