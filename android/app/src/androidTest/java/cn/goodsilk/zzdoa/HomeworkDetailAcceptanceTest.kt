package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.SystemClock
import android.graphics.Rect
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import org.json.JSONObject
class HomeworkDetailAcceptanceTest:InstrumentationTestCase(){
 private var activity:BridgePresentationFixtureActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes()=instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty()
 private fun await(label:String):AccessibilityNodeInfo{repeat(100){instrumentation.uiAutomation.clearCache();nodes().firstOrNull{it.isVisibleToUser&&(it.text?.toString()==label||it.contentDescription?.toString()==label)}?.let{return it};SystemClock.sleep(100)};error("Missing $label")}
 private fun touch(label:String){var n:AccessibilityNodeInfo?=await(label);while(n!=null&&!n.isClickable)n=n.parent;assertTrue(n?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true);instrumentation.waitForIdleSync()}
 private fun reveal(label:String,direction:Int){
  repeat(4){
   instrumentation.uiAutomation.clearCache()
   val visible=nodes().filter{it.isVisibleToUser}
   if(visible.any{it.text?.toString()==label})return
   val list=visible.firstOrNull{node->node.isScrollable&&Rect().also{node.getBoundsInScreen(it)}.height()>200}
   list?.performAction(direction)
   SystemClock.sleep(450)
  }
  await(label)
 }
 private fun start(canReview:Boolean,status:String="pending"){val c=instrumentation.targetContext;val api=ArchiveApi(c)
  val assets=listOf("a1","a2").map{Asset(it,"same.mp4","video/mp4",1,"a".repeat(64),"source_video","archived",null)}
  val items=assets.mapIndexed{i,a->ProcessingItem(a.name,"转写","done",null,if(i==0)"第一份解析文字"else"第二份解析文字",null,null,null,null,sourceAttachmentId=a.id)}
  val d=Assignment("synthetic-detail","synthetic-member","合成队员","01","2026-11-25","video_diary","合成测试","2026-11-25T14:01:00Z","late",true,2,assets,items)
  activity=instrumentation.startActivitySync(Intent(c,BridgePresentationFixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as BridgePresentationFixtureActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{AssignmentDialog(d,api,true,reviewFooter={id->CheckinReviewPanel(api,JSONObject().put("attachmentId",id).put("status",status).put("reason","当前附件日期待核").put("canReview",canReview)){}}){}}}}
 }
 fun testSamePageSourceSwitchAndRequiredRejectionReason(){start(true);await("原作业");assertFalse(nodes().any{it.text?.toString()=="识别文字"});reveal("第一份解析文字",AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);await("无效");await("确认通过");reveal("第2份",AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);touch("第2份");reveal("第二份解析文字",AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);await("确认通过");touch("退回更正");val next=await("下一步");assertFalse(next.parent?.isEnabled==true);touch("取消");SystemClock.sleep(350);await("确认通过");val c=instrumentation.targetContext;val f=java.io.File(c.getExternalFilesDir(null),"detail-evidence/same-page.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 fun testOrdinaryMemberHasNoDecisionButtons(){start(false);await("原作业");await("待纪委核验；普通队员可查看原作业");assertFalse(nodes().any{it.text?.toString()=="确认通过"||it.text?.toString()=="退回更正"||it.text?.toString()=="无效"})}
 fun testFailedSourceKeepsAllPinnedReviewActions(){start(true,"failed");await("✕ 核验未通过");await("无效");await("确认通过");await("退回更正");touch("确认通过");await("确认这份作业合格？");touch("取消");touch("退回更正");await("更正原因（必填）");touch("取消");SystemClock.sleep(350);await("确认通过");val c=instrumentation.targetContext;val f=java.io.File(c.getExternalFilesDir(null),"detail-evidence/failed-review-actions.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 override fun tearDown(){activity?.let{instrumentation.runOnMainSync{it.finish()}};super.tearDown()}
}
