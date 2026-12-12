package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import android.graphics.Bitmap
class FinanceAcceptanceTest:InstrumentationTestCase(){
 private var activity:MainActivity?=null
 private val c get()=instrumentation.targetContext
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> =listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun await(s:String){repeat(100){if(nodes().any{it.text?.toString()==s})return;SystemClock.sleep(100)};throw AssertionError("Missing $s")}
 private fun screen(kind:String){ArchiveApi(c).clearSession();activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;val data=JSONObject().put("approver",JSONObject().put("name","合成审批人")).put("ownCharges",JSONArray().put(JSONObject().put("id","test-charge").put("date","2026-10-19").put("typeName","一万步").put("amountCents",100000).put("status","unpaid")))
 instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{FinanceForm(ArchiveApi(c),Demo.member,"synthetic-no-network",kind,data){}}}};instrumentation.waitForIdleSync()}
 private fun proof(name:String){val f=File(c.getExternalFilesDir(null),"finance-evidence/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}}
 fun testExpenseFormHasDateContentAmountAndVisibleSubmission(){screen("expense");await("申请支出");await("支出日期");await("支出内容（必填）");await("金额（元）");await("提交申请");proof("expense-form")}
 fun testContributionUsesAlbumForPaymentImage(){screen("contribution");await("乐捐");await("从相册选择付款截图");assertFalse(nodes().any{it.text?.toString()=="拍照"});await("提交凭证");proof("contribution-form")}
 fun testContributionOpensTheSystemPhotoPicker(){
  if(Build.VERSION.SDK_INT<33)return
  screen("contribution")
  await("从相册选择付款截图")
  val label=nodes().first{it.text?.toString()=="从相册选择付款截图"}
  val button=if(label.isClickable)label else label.parent
  assertTrue(button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
  repeat(30){
   val activities=instrumentation.uiAutomation.executeShellCommand("dumpsys activity activities").use{
    android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().use{input->input.readText()}
   }
   if(activities.lineSequence().any{it.contains("ResumedActivity",ignoreCase=true)&&it.contains("photopicker",ignoreCase=true)})return
   SystemClock.sleep(200)
  }
  error("System photo picker did not become active")
 }
 fun testSponsorshipUsesSameReceiptWorkflow(){screen("sponsorship");await("赞助");await("赞助说明（选填）");await("拍照");await("从相册选择付款截图");await("提交凭证");proof("sponsorship-form")}
 fun testIncomeBookingIsDisabledUntilAnArchivedReceiptIsPresent(){
  blank()
  val api=ArchiveApi(c)
  var entry by mutableStateOf(JSONObject().put("id","synthetic-unpaid").put("name","合成队友").put("amountCents",100000).put("status","unpaid").put("canUploadReceipt",true))
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{FinanceReceiptDetail(api,"synthetic-no-network",entry){}}}}
  fun buttonEnabled():Boolean {
   val label=nodes().first{it.text?.toString()=="确认入账"}
   return if(label.isClickable)label.isEnabled else label.isEnabled && label.parent?.isEnabled==true
  }
  await("从相册选择付款截图");await("确认入账");assertFalse(buttonEnabled());proof("income-before-receipt")
  instrumentation.runOnMainSync{
   entry=JSONObject(entry.toString()).put("id","synthetic-pending").put("status","pending").put("canUploadReceipt",false)
    .put("canDecide",true).put("receiptAsset",JSONObject().put("attachmentId","synthetic-receipt").put("originalName","合成凭证.png")
     .put("contentType","image/png").put("byteSize",128).put("sha256","0".repeat(64)).put("status","archived").put("assetKind","chat_attachment"))
  }
  await("退回凭证");assertTrue(buttonEnabled());proof("income-after-receipt")
 }
 fun testReceiptImageCentersAndOriginalOpensEvenWhenThumbnailFails(){
  blank()
  val file=File(c.cacheDir,"synthetic-archived-receipt.png")
  val image=Bitmap.createBitmap(360,720,Bitmap.Config.ARGB_8888)
  image.eraseColor(android.graphics.Color.rgb(35,98,160));file.outputStream().use{image.compress(Bitmap.CompressFormat.PNG,100,it)};image.recycle()
  val original=Asset("synthetic-preview","合成凭证原件.png","image/png",file.length(),"0".repeat(64),"chat_attachment","archived",null,previewAvailable=true)
  var originalReads=0
  var broken by mutableStateOf(false)
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{
   val asset=original.copy(id=if(broken)"synthetic-broken" else original.id)
   Column(Modifier.fillMaxWidth()) { FinanceReceiptImage(asset) { preview ->
    if (broken && preview) throw java.io.IOException("合成缩略图失败")
    if (!preview) originalReads++
    File.createTempFile("receipt-test-", ".png", c.cacheDir).apply { file.copyTo(this, overwrite=true) }
   } }
  }}}
  fun click(label:String){val node=nodes().first{it.text?.toString()==label||it.contentDescription?.toString()==label};(if(node.isClickable)node else node.parent).performAction(AccessibilityNodeInfo.ACTION_CLICK)}
  repeat(50){if(nodes().none{it.contentDescription?.toString()=="放大付款凭证"})SystemClock.sleep(70)}
  val bounds=android.graphics.Rect();nodes().first{it.contentDescription?.toString()=="放大付款凭证"}.getBoundsInScreen(bounds)
  assertTrue(kotlin.math.abs(bounds.centerX()-c.resources.displayMetrics.widthPixels/2)<=3)
  proof("receipt-inline-centered");click("放大付款凭证");await("关闭预览");assertEquals(1,originalReads)
  click("关闭预览");instrumentation.runOnMainSync{broken=true};await("预览加载失败，可查看原图")
  proof("receipt-thumbnail-error");click("查看原图");await("合成凭证原件.png");await("关闭预览");assertEquals(2,originalReads)
  proof("receipt-original-after-thumbnail-error");file.delete()
 }
 private fun blank(){ArchiveApi(c).clearSession();activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity}
 fun testIncomeColumnsFillAvailableWidthAndNameOverdueWork(){
  blank();val income=JSONObject().put("id","synthetic-income").put("name","合成队友").put("amountCents",100000).put("kind","contribution").put("status","unpaid").put("createdAt","2026-10-19").put("chargeItems",JSONArray().put(JSONObject().put("typeName","一万步").put("reason","当地22:00未按时提交")))
  val expense=JSONObject().put("id","synthetic-expense").put("content","合成资料支出").put("amountCents",20000).put("status","pending").put("date","2026-10-20")
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.fillMaxWidth().padding(12.dp)){FinanceColumns(listOf(income),listOf(expense),{},{})}}}};await("一万步逾期乐捐")
  val left=android.graphics.Rect();val right=android.graphics.Rect();nodes().first{it.contentDescription?.toString()=="收入账目：synthetic-income"}.getBoundsInScreen(left);nodes().first{it.contentDescription?.toString()=="支出账目：synthetic-expense"}.getBoundsInScreen(right)
  val scale=c.resources.displayMetrics.density;assertTrue("Cards must fill half screen",left.width()>c.resources.displayMetrics.widthPixels*.4);assertTrue(kotlin.math.abs(left.width()-right.width())<=2);assertTrue("Gutter must be compact",right.left-left.right<=8*scale);proof("income-expense-columns")
 }
 fun testApprovalShowsSubmittingAndLocksBothChoices(){
  blank();val state=FinanceActionState();var decisions=0
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column{FinanceDecisionControls(state.submitting,onApprove={if(state.begin())decisions++},onReject={if(state.begin())decisions++});Text("合成审批状态")}}}};await("批准")
  val button=nodes().first{it.text?.toString()=="批准"};(if(button.isClickable)button else button.parent).performAction(AccessibilityNodeInfo.ACTION_CLICK);await("提交中…")
  assertFalse(nodes().any{it.text?.toString() in listOf("批准","驳回")});instrumentation.runOnMainSync{assertFalse(state.begin())};assertEquals(1,decisions);proof("approval-submitting")
  instrumentation.runOnMainSync{state.finish()};await("批准");assertFalse(state.submitting)
 }
 fun testPortraitAndLandscapeReceiptPreviewsAreCentered(){
  blank()
  for((w,h) in listOf(240 to 480,480 to 240)){
   val file=File(c.cacheDir,"synthetic-receipt-$w.jpg");val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);bitmap.eraseColor(android.graphics.Color.rgb(35,98,160));file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.JPEG,95,it)};bitmap.recycle()
   val draft=DraftFile("preview-$w",file.name,"image/jpeg",file.length(),"0".repeat(64),file.path)
   instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.fillMaxWidth().padding(16.dp)){Text("合成凭证预览");FinanceReceiptPreview(draft)}}}};await("合成凭证预览");SystemClock.sleep(900)
   val outer=android.graphics.Rect();val image=android.graphics.Rect();nodes().first{it.contentDescription?.toString()=="凭证照片预览"}.getBoundsInScreen(outer);nodes().first{it.contentDescription?.toString()=="待发送附件：${file.name}"}.getBoundsInScreen(image)
   assertTrue("Photo must be horizontally centered",kotlin.math.abs(outer.centerX()-image.centerX())<=2);assertTrue("Photo aspect ratio must be preserved",kotlin.math.abs(image.width().toDouble()/image.height()-w.toDouble()/h)<.03);proof("receipt-preview-$w");file.delete()
  }
 }
 fun testDateAndStatusReachCardTrailingEdge(){
  blank();val income=JSONObject().put("id","range-income").put("name","合成队友").put("amountCents",100000).put("kind","sponsorship").put("status","confirmed").put("ledgerDate","2026-10-20").put("content","合成赞助")
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{Column(Modifier.fillMaxWidth().padding(12.dp)){FinanceColumns(listOf(income),emptyList(),{},{})}}}};await("2026-10-20");await("已收款")
  val card=android.graphics.Rect();nodes().first{it.contentDescription?.toString()=="收入账目：range-income"}.getBoundsInScreen(card)
  for(label in listOf("2026-10-20","已收款")){val box=android.graphics.Rect();nodes().first{it.text?.toString()==label}.getBoundsInScreen(box);assertTrue("Trailing field inside card",box.right<=card.right);assertTrue("Trailing field uses full card width",kotlin.math.abs(card.right-box.right-10*c.resources.displayMetrics.density)<3)}
  proof("finance-trailing-fields")
 }
 fun testPasswordGateAndOrdinaryDirectoryHaveNoManagementControls(){
  blank();val api=ArchiveApi(c)
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{FullPage("私聊",{},actions={PasswordPolicyControl(api,Demo.member)}){DirectoryScreen(api,Demo.member,true){_,_->}}}}};await("搜索姓名、学号");SystemClock.sleep(300);assertEquals(1,nodes().count{it.text?.toString()=="私聊"});assertFalse(nodes().any{it.text?.toString() in setOf("二次改密","重置","本人资料")});proof("ordinary-no-password-controls")
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{RequiredPasswordChangeScreen(Demo.member,false,"",onSubmit={_,_->},onRefresh={},onLogout={})}}};await("请修改初始密码");assertFalse(nodes().any{it.text?.toString() in setOf("群聊","财务","学习","我的")});proof("forced-password-only")
 }
 fun testConfirmedExpenseStatusStaysOnOneLine(){
  blank()
  for((width,scale) in listOf(360 to 1f,360 to 1.3f,320 to 1f)){
   val density=c.resources.displayMetrics.density
   val expense=JSONObject().put("id","single-line-expense").put("name","合成财务").put("content","服务器费用").put("amountCents",100000).put("status","approved").put("date","2026-10-20")
   instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{CompositionLocalProvider(LocalDensity provides Density(density,scale)){Column(Modifier.width(width.dp).padding(12.dp)){FinanceColumns(emptyList(),listOf(expense),{},{})}}}}};await("确认支出");await("¥1,000.00");instrumentation.waitForIdleSync()
   val status=android.graphics.Rect();val money=android.graphics.Rect();val card=android.graphics.Rect();nodes().first{it.text?.toString()=="确认支出"}.getBoundsInScreen(status);nodes().first{it.text?.toString()=="¥1,000.00"}.getBoundsInScreen(money);nodes().first{it.contentDescription?.toString()=="支出账目：single-line-expense"}.getBoundsInScreen(card)
   proof("expense-status-before-$width-$scale");assertTrue("Status must stay one line: width=$width scale=$scale density=$density status=$status money=$money",status.height()<30*density*scale)
   assertTrue("Status must stay inside card",status.right<=card.right&&status.left>money.right-2)
   assertTrue("Status remains trailing aligned",kotlin.math.abs(card.right-status.right-10*density)<3)
   proof("expense-status-$width-$scale")
  }
 }
 override fun tearDown(){activity?.let{a->instrumentation.runOnMainSync{a.finish()}};super.tearDown()}
}
