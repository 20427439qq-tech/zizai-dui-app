package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.*
import java.util.concurrent.atomic.AtomicInteger
class CheckinAutoRefreshAcceptanceTest:InstrumentationTestCase(){
 private var activity:BridgePresentationFixtureActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun await(label:String){repeat(130){instrumentation.uiAutomation.clearCache();val list=instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty();if(list.any{it.isVisibleToUser&&(it.text?.toString()==label||it.contentDescription?.toString()==label)})return;SystemClock.sleep(100)};error("Missing $label")}
 fun testOpenTableAutomaticallyConfirmsFinishedStepScreenshot(){
  val c=instrumentation.targetContext;val api=ArchiveApi(c);val reads=AtomicInteger()
  val client=OkHttpClient.Builder().addInterceptor{chain->val req=chain.request();check(req.url.encodedPath=="/api/v1/checkins/team");val passed=reads.incrementAndGet()>1;val state=if(passed)"passed"else"pending"
   val report=JSONObject().put("date",req.url.queryParameter("date")).put("checkedAt","2026-11-23T13:50:12Z").put("canReview",true).put("reviewers",JSONArray()).put("chargeCents",0).put("assessmentPending",false)
    .put("totals",JSONObject().put("expected",1).put("passed",if(passed)1 else 0).put("pending",if(passed)0 else 1).put("failed",0).put("leave",0))
    .put("columns",JSONArray().put(JSONObject().put("type","steps").put("title","万步")))
    .put("rows",JSONArray().put(JSONObject().put("id","synthetic-owner").put("studentNo","09").put("name","合成队员").put("statuses",JSONObject().put("steps",state)).put("evidence",JSONObject().put("steps",JSONObject().put("submissionId","synthetic-submission").put("displayStatus",state)))))
   Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("fixture").body(report.toString().toResponseBody("application/json".toMediaType())).build()
  }.build();ArchiveApi::class.java.getDeclaredField("client").apply{isAccessible=true}.set(api,client)
  activity=instrumentation.startActivitySync(Intent(c,BridgePresentationFixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as BridgePresentationFixtureActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{TeamCheckinDialog(api,false,{})}}}
  await("合成队员 一万步 待确认，查看原作业")
  await("合成队员 一万步 合格，查看原作业")
  assertTrue(reads.get()>1)
  val dir=java.io.File(c.getExternalFilesDir(null),"checkin-refresh-evidence").apply{mkdirs()}
  java.io.File(dir,"team-auto-pass.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
 }
 override fun tearDown(){activity?.let{instrumentation.runOnMainSync{it.finish()}};super.tearDown()}
}
