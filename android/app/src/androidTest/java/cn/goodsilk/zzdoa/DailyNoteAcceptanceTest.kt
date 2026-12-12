package cn.goodsilk.zzdoa

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import android.view.MotionEvent
import androidx.activity.compose.setContent
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID

class DailyNoteAcceptanceTest:InstrumentationTestCase() {
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun await(label:String):AccessibilityNodeInfo {repeat(120){nodes().firstOrNull{it.text?.toString()==label||it.contentDescription?.toString()==label}?.let{return it};SystemClock.sleep(100)};error("Missing $label; "+nodes().joinToString{"${it.text}|${it.contentDescription}"})}
 private fun tap(label:String){val target=await(label);var n:AccessibilityNodeInfo?=target;while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();return};n=n.parent};val b=Rect();target.getBoundsInScreen(b);check(!b.isEmpty){"No target bounds for $label"};val time=SystemClock.uptimeMillis();instrumentation.sendPointerSync(MotionEvent.obtain(time,time,MotionEvent.ACTION_DOWN,b.exactCenterX(),b.exactCenterY(),0));instrumentation.sendPointerSync(MotionEvent.obtain(time,time+60,MotionEvent.ACTION_UP,b.exactCenterX(),b.exactCenterY(),0));instrumentation.waitForIdleSync()}
 private fun shot(name:String){instrumentation.waitForIdleSync();SystemClock.sleep(450);val c=instrumentation.targetContext;val folder=File(c.getExternalFilesDir(null),"ririxin-evidence").apply{mkdirs()};File(folder,name).outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}}
 fun testPrivatePersistenceAccountIsolationAndLongImagePages(){
  val c=instrumentation.targetContext;val owner="synthetic-note-"+UUID.randomUUID();val date="2026-11-20"
  val n=DailyNote(listOf(DailyPriority("核对库存","安排交付",true)),"完成两份核对","先核对再承诺","联系仓库","私人想法不提交")
  val store=DailyNoteStore(c,owner,date);store.save(DailyNoteDraft(n,3,true,10));assertEquals(n,store.load()!!.note)
  store.save(DailyNoteDraft(DailyNote(result="旧编辑"),2,true,9));assertEquals(n,store.load()!!.note)
  assertNull(DailyNoteStore(c,owner+"-other",date).load());assertNull(DailyNoteStore(c,owner,"2026-11-19").load())
  val long=n.copy(result=("今天的真实结果，需要完整保留。\n").repeat(80),learning=("错误的办法也保留。\n").repeat(100))
  val images=dailyNoteImages(c,long,date,Member(owner,"99","合成队员",true));assertTrue(images.size>1);assertTrue(images.size<=20)
  val folder=File(c.getExternalFilesDir(null),"ririxin-evidence").apply{mkdirs()}
  images.forEachIndexed{i,file->val b=BitmapFactory.decodeFile(file.path);assertEquals(1160,b.width);assertEquals(1560,b.height);assertTrue(file.length()>10000);b.recycle();file.copyTo(File(folder,"long-page-${i+1}.jpg"),overwrite=true)}
  images.first().parentFile!!.deleteRecursively()
  val review=dailyNoteImages(c,n,date,Member(owner,"98","日日新合成验收",true))
  review.forEachIndexed{i,file->file.copyTo(File(folder,"review-e2e-${i+1}.jpg"),overwrite=true)}
  review.first().parentFile!!.deleteRecursively()
 }
 fun testHomeButtonsCloudSaveRestorePreviewAndBackgroundSnapshot(){
  val c=instrumentation.targetContext;val owner="synthetic-note-ui-"+UUID.randomUUID();val date="2026-11-20";var queued=false
  var cloud=DailyNote(result="今天核对了两份记录",learning="先核对再承诺",nextStep="联系仓库",notes="PRIVATE_ONLY_DO_NOT_PUBLISH").copy(priorities=listOf(DailyPriority("核对库存","确认数量",false),DailyPriority(),DailyPriority()))
  var revision=1
  val member=Member(owner,"99","合成队员",true)
  val api=ArchiveApi(c)
  fun view()=JSONObject().put("date",date).put("revision",revision).put("content",cloud.json()).put("clock",JSONObject().put("localDate",date))
  ArchiveApi::class.java.getDeclaredField("client").apply{isAccessible=true}.set(api,OkHttpClient.Builder().addInterceptor{chain->
   val req=chain.request();val path=req.url.encodedPath
   val data=when(path){
    "/api/v1/auth/me"->JSONObject().put("memberId",owner).put("studentNo","99").put("name","合成队员").put("isTest",true).put("csrfToken","synthetic-csrf").put("sessionPolicy","until_logout")
    "/api/v1/daily-notes"->if(req.url.queryParameter("date")!=date)JSONObject().put("revision",0).put("content",JSONObject.NULL).put("clock",JSONObject().put("localDate",date)) else {
     if(req.method=="PUT"){val b=okio.Buffer();req.body!!.writeTo(b);val input=JSONObject(b.readUtf8());check(input.getInt("revision")==revision);cloud=DailyNote.parse(input.getJSONObject("content"));revision++};view()
    }
    "/api/v1/checkins"->JSONObject().put("date",date).put("serverTime",date+"T10:00:00Z").put("deadline",date+"T14:00:00Z").put("items",JSONArray(Rules.scheduled(LocalDate.parse(date)).map{JSONObject().put("type",it).put("status","missing").put("submissionId",JSONObject.NULL)}))
    else->error("Unexpected synthetic route $path")
   }
   Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(data.toString().toResponseBody("application/json".toMediaType())).build()
  }.build())
  runBlocking{api.me()}
  HomeworkUploads.syntheticRunner={_,row,_->
   check(row.getString("owner")==owner&&row.getString("type")=="work_plan")
   val draft=DraftStore(c).forTask(owner,date,"work_plan")!!;check(draft.files.isNotEmpty());check(draft.title=="日日新 · 工作计划")
   val folder=File(c.getExternalFilesDir(null),"ririxin-evidence").apply{mkdirs()};draft.files.forEachIndexed{i,f->File(f.path).copyTo(File(folder,"submitted-page-${i+1}.jpg"),overwrite=true)};queued=true
  }
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{CheckinHome(api,member,Catalog(emptyList(),Rules.types,LocalDate.parse(date)),false,Capabilities(upload=true,tasks=true),{},{})}}}
  val top=Rect();val bottom=Rect();await("日日新").getBoundsInScreen(top);await("上传").getBoundsInScreen(bottom);assertTrue(top.bottom<=bottom.top);shot("home.png")
  assertTrue("其他未交作业保留提交入口",nodes().any{it.text?.toString()=="提交"})
  tap("日日新");await("核对库存");shot("editor.png")
  val field=await("核对库存");assertTrue(field.isEditable);assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"核对三份库存")}))
  repeat(100){if(cloud.priorities[0].what!="核对三份库存")SystemClock.sleep(100)};assertEquals("核对三份库存",cloud.priorities[0].what)
  assertEquals("今天核对了两份记录",cloud.result);assertEquals("先核对再承诺",cloud.learning);assertEquals("联系仓库",cloud.nextStep);assertEquals("PRIVATE_ONLY_DO_NOT_PUBLISH",cloud.notes)
  tap("返回打卡");await("今日作业");tap("日日新");await("核对三份库存")
  tap("预览并提交");await("提交预览");assertFalse(nodes().any{it.text?.toString()?.contains("PRIVATE_ONLY_DO_NOT_PUBLISH")==true});shot("preview.png")
  tap("确认提交");await("日日新")
  repeat(150){if(!queued)SystemClock.sleep(100)};assertTrue("Generated pages reached existing background work_plan upload",queued)
  val snapshot=DraftStore(c).forTask(owner,date,"work_plan")!!;assertEquals("work_plan",snapshot.type);assertEquals(owner,snapshot.memberId)
 }
 fun testCloudConflictKeepsLocalEditsAndNeverSubmits(){
  val c=instrumentation.targetContext;val owner="synthetic-conflict-"+UUID.randomUUID();val date="2026-11-20"
  var otherDevice=false;val original=DailyNote(priorities=listOf(DailyPriority("原始重点","安排工作",false)))
  val cloud=original.copy(result="另一台设备写的结果")
  val api=ArchiveApi(c)
  ArchiveApi::class.java.getDeclaredField("client").apply{isAccessible=true}.set(api,OkHttpClient.Builder().addInterceptor{chain->
   val req=chain.request();var status=200
   val data=when(req.url.encodedPath){
    "/api/v1/auth/me"->JSONObject().put("memberId",owner).put("studentNo","99").put("name","合成队员").put("isTest",true).put("csrfToken","synthetic-csrf").put("sessionPolicy","until_logout")
    "/api/v1/daily-notes"->if(req.method=="PUT"){otherDevice=true;status=409;JSONObject().put("code","DAILY_NOTE_CONFLICT").put("message","另一台设备已更新")}else JSONObject().put("date",date).put("revision",if(otherDevice)2 else 1).put("content",(if(otherDevice)cloud else original).json()).put("clock",JSONObject().put("localDate",date))
    else->error("A private conflict must not trigger submission or group messages")
   }
   Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(status).message("synthetic").body(data.toString().toResponseBody("application/json".toMediaType())).build()
  }.build())
  val member=runBlocking{api.me()}
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{DailyNotesScreen(api,member,date,false,Capabilities(upload=true),{},{})}}}
  val field=await("原始重点");assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"本机编辑保留")}))
  await("云端有另一份更新");assertEquals("本机编辑保留",DailyNoteStore(c,owner,date).load()!!.note.priorities[0].what)
  assertEquals("另一台设备写的结果",cloud.result);assertNull(DraftStore(c).forTask(owner,date,"work_plan"))
 }
 fun testSubmittedWorkPlanHasViewInsteadOfRedundantUploadAndRetainsWithdrawal(){
  val c=instrumentation.targetContext;val date="2026-11-21";val sid="11111111-1111-4111-8111-111111111111"
  val api=ArchiveApi(c)
  ArchiveApi::class.java.getDeclaredField("client").apply{isAccessible=true}.set(api,OkHttpClient.Builder().addInterceptor{chain->
   val req=chain.request();val value=when(req.url.encodedPath){
    "/api/v1/checkins"->JSONObject().put("date",date).put("serverTime",date+"T10:00:00Z").put("deadline",date+"T14:00:00Z").put("items",JSONArray(Rules.scheduled(LocalDate.parse(date)).map{type->JSONObject().put("type",type).put("status",if(type=="work_plan")"on_time"else "missing").apply{if(type=="work_plan")put("submissionId",sid).put("canWithdraw",true).put("withdrawRevision","a".repeat(64)).put("verification",JSONObject().put("status","passed").put("reason","当日日期核验通过"))}}))
    "/api/v1/assignments/$sid"->JSONObject().put("assignmentId",sid).put("memberId","synthetic-layout").put("studentNo","99").put("name","合成队员").put("assignmentDate",date).put("assignmentType","work_plan").put("title","合成原作业").put("submittedAt",date+"T10:00:00Z").put("timeliness","on_time").put("isTest",true).put("attachmentCount",1).put("attachments",JSONArray().put(JSONObject().put("attachmentId","22222222-2222-4222-8222-222222222222").put("originalName","合成工作计划原件.docx").put("contentType","application/msword").put("byteSize",100).put("sha256","a".repeat(64)).put("assetKind","original").put("status","archived")))
    else->error("Unexpected layout request ${req.url.encodedPath}")
   }
   Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(value.toString().toResponseBody("application/json".toMediaType())).build()
  }.build())
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{CheckinHome(api,Member("synthetic-layout","99","合成队员",true),Catalog(emptyList(),Rules.types,LocalDate.parse(date)),false,Capabilities(upload=true,tasks=true),{},{})}}}
  await("日日新");await("查看");await("撤回")
  assertFalse("已交后不应保留冗余上传按钮",nodes().any{it.text?.toString()=="上传"})
  shot("home-submitted.png")
  tap("撤回");await("撤回今天的工作计划？");tap("取消");await("今日作业")
  tap("查看");tap("原作业");await("合成工作计划原件.docx")
 }
 override fun tearDown(){HomeworkUploads.syntheticRunner=null;activity?.let{instrumentation.runOnMainSync{it.finish()}};super.tearDown()}
}
