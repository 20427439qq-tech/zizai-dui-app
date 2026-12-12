package cn.goodsilk.zzdoa

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.*
import java.io.File

class CheckinReviewAcceptanceTest: InstrumentationTestCase() {
 private var activity: MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun await(label:String):AccessibilityNodeInfo{repeat(100){nodes().firstOrNull{it.text?.toString()==label||it.contentDescription?.toString()==label}?.let{return it};SystemClock.sleep(100)};throw AssertionError("Missing $label")}
 private fun tap(label:String){var n:AccessibilityNodeInfo?=await(label);while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();return};n=n.parent};error("Not clickable $label")}
 fun testQuestionOpensExactOriginalAndManualPassRefreshesTable(){
  val c=instrumentation.targetContext;val sid="11111111-1111-4111-8111-111111111111";val aid="22222222-2222-4222-8222-222222222222";val sha="a".repeat(64)
  var passed=false;var reviews=0;var originalLoads=0
  val api=ArchiveApi(c)
  ArchiveApi::class.java.getDeclaredField("client").apply{isAccessible=true}.set(api,OkHttpClient.Builder().addInterceptor{chain->
   val req=chain.request();val path=req.url.encodedPath
   val body=when(path){
    "/api/v1/checkins/team"->JSONObject().put("date","2026-11-19").put("checkedAt","2026-11-19T10:00:00Z").put("canReview",true).put("reviewers",JSONArray().put(JSONObject().put("name","合成纪委"))).put("chargeCents",0).put("assessmentPending",true)
      .put("totals",JSONObject().put("expected",3).put("passed",if(passed)2 else 1).put("pending",if(passed)0 else 1).put("failed",1).put("leave",0))
      .put("columns",JSONArray(listOf("work_plan","video_diary","chant_audio").map{JSONObject().put("type",it).put("title",Rules.types[it])}))
      .put("rows",JSONArray().put(JSONObject().put("id","synthetic-owner").put("studentNo","09").put("name","合成队员").put("statuses",JSONObject().put("work_plan",if(passed)"passed" else "pending").put("video_diary","failed").put("chant_audio","passed")).put("evidence",JSONObject().put("work_plan",JSONObject().put("submissionId",sid).put("displayStatus",if(passed)"passed" else "pending")))))
    "/api/v1/checkins/team/item"->JSONObject().put("submissionId",sid).put("name","合成队员").put("date","2026-11-19").put("type","work_plan").put("canReview",true).put("sources",JSONArray().put(JSONObject().put("attachmentId",aid).put("sourceSha",sha).put("status","pending").put("reason","图片日期待确认").put("expectedUpdatedAt","2026-11-19T10:00:00Z").put("canReview",true)))
    "/api/v1/assignments/$sid"->{originalLoads++;JSONObject().put("assignmentId",sid).put("memberId","synthetic-owner").put("studentNo","09").put("name","合成队员").put("assignmentDate","2026-11-19").put("assignmentType","work_plan").put("title","合成计划").put("submittedAt","2026-11-19T10:00:00Z").put("timeliness","on_time").put("isTest",true).put("attachmentCount",1).put("attachments",JSONArray().put(JSONObject().put("attachmentId",aid).put("originalName","合成原作业.docx").put("contentType","application/msword").put("byteSize",100).put("sha256",sha).put("assetKind","original").put("status","archived")))}
    "/api/v1/checkins/review"->{check(req.method=="POST");val out=okio.Buffer();req.body!!.writeTo(out);val input=JSONObject(out.readUtf8());check(input.getString("attachmentId")==aid);check(input.getString("sourceSha")==sha);check(input.getString("expectedUpdatedAt")=="2026-11-19T10:00:00Z");check(input.getString("decision")=="passed");check(input.getString("clientRequestId").isNotBlank());passed=true;reviews++;JSONObject().put("ok",true).put("verification",JSONObject().put("status","passed"))}
    else->error("Unexpected request $path")
   }
   Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toString().toResponseBody("application/json".toMediaType())).build()
  }.build())
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{TeamCheckinDialog(api,false,{})}}}
  await("合成队员 工作计划 待确认，查看原作业");await("✕");await("✓")
  tap("合成队员 工作计划 待确认，查看原作业");await("合成原作业.docx");await("确认合格");assertTrue(originalLoads>0)
  tap("确认合格");await("确认这份作业合格？");tap("确认通过")
  await("合成队员 工作计划 合格，查看原作业");assertEquals(1,reviews)
  val dir=File(c.getExternalFilesDir(null),"checkin-review-evidence").apply{mkdirs()};File(dir,"table-after-review.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}
 }
 override fun tearDown(){activity?.let{instrumentation.runOnMainSync{it.finish()}};super.tearDown()}
}
