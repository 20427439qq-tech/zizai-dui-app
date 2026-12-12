package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.accessibilityservice.AccessibilityService
import kotlinx.coroutines.delay
import java.util.UUID
/** Real OS scheduling and Home transition; synthetic runner never sends network requests. */
class BackgroundUploadAcceptanceTest:InstrumentationTestCase(){
 fun testUploadJobSurvivesLeavingActivity(){
  if(Build.VERSION.SDK_INT<34)return
  val c=instrumentation.targetContext;ArchiveApi(c).clearSession()
  val activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
  val id=UUID.randomUUID().toString();val draft=UploadDraft(id,"synthetic-owner","2026-10-22","video_diary","合成后台验收",listOf(DraftFile("test","synthetic.mp4","video/mp4",64,"a".repeat(64),"/synthetic/no-network")))
  HomeworkUploads.syntheticRunner={_,_,update->update("正在上传40% · 合成无网络");delay(5000);update("后台上传80% · 合成无网络")}
  try{
   instrumentation.waitForIdleSync();instrumentation.runOnMainSync{HomeworkUploads.enqueue(c,draft)}
   for(i in 0 until 200){if(HomeworkUploads.state(c,id)?.optString("stage")?.contains("40%") == true)break;SystemClock.sleep(100)}
   assertTrue("OS job did not start",HomeworkUploads.state(c,id)?.optString("stage")?.contains("40%")==true)
   instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
   for(i in 0 until 200){if(HomeworkUploads.state(c,id)?.optString("status")=="done")break;SystemClock.sleep(100)}
   assertEquals("Leaving the Activity must not cancel the job","done",HomeworkUploads.state(c,id)?.optString("status"))
  }finally{HomeworkUploads.syntheticRunner=null;HomeworkUploads.cancelAll(c);activity.finish()}
 }
}
