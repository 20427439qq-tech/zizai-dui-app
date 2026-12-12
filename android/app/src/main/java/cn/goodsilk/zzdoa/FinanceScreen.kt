package cn.goodsilk.zzdoa

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import org.json.*
import java.io.File
import java.math.BigDecimal
import java.util.UUID

internal fun financeMoney(n:Long)="¥%,.2f".format(n/100.0)
internal fun financeCents(s:String):Long?=runCatching{require(Regex("^[0-9]+(?:\\.[0-9]{1,2})?$").matches(s.trim()));BigDecimal(s.trim()).movePointRight(2).longValueExact().takeIf{it in 1..100000000}}.getOrNull()
internal fun financeStatus(s:String)=mapOf("unpaid" to "待收","pending" to "待确认","confirmed" to "已收款","approved" to "确认支出","rejected" to "已退回")[s]?:s
@Composable internal fun FinanceScreen(api:ArchiveApi,me:Member,demo:Boolean,gid:String){
 var startDate by rememberSaveable { mutableStateOf("2026-11-26") }
 var endDate by rememberSaveable { mutableStateOf(maxOf(startDate, Rules.today().toString())) }
 var data by remember{mutableStateOf<JSONObject?>(null)};var error by remember{mutableStateOf("")};var refresh by remember{mutableIntStateOf(0)};var form by rememberSaveable{mutableStateOf("")};var receipt by remember{mutableStateOf<JSONObject?>(null)};var expense by remember{mutableStateOf<JSONObject?>(null)}
 val active=foreground()
 LaunchedEffect(gid,refresh,startDate,endDate,active){if(active&&!demo&&gid.isNotBlank())while(true){try{data=api.call("/social/conversations/$gid/finance?startDate=$startDate&endDate=$endDate");error=""}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)};delay(10000)}}
 LaunchedEffect(data){expense?.let{old->jsonRows(data?.optJSONArray("expenses")).find{it.optString("id")==old.optString("id") }?.let{expense=it}}}
 if(form.isNotEmpty()){FinanceForm(api,me,gid,form,data,onClose={form="";refresh++});return}
 if(receipt!=null){FinanceReceiptDetail(api,gid,receipt!!){receipt=null;refresh++};return}
 if(expense!=null){FullPage("支出详情",{expense=null;refresh++}){Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())){FinanceExpenseCard(api,gid,expense!!){expense=it;refresh++}}};return}
 Column(Modifier.fillMaxSize()){
  Row(Modifier.fillMaxWidth().background(Color(0xFFEDEDED)).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){TextButton({form="sponsorship"},enabled=!demo){Text("赞助")};Text("财务",Modifier.weight(1f),textAlign=androidx.compose.ui.text.style.TextAlign.Center,fontSize=22.sp,fontWeight=FontWeight.SemiBold);if(data?.optBoolean("canExpense")==true)TextButton({form="expense"}){Text("支出")}else Spacer(Modifier.width(64.dp))}
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
   if(demo)Notice("演示不读取正式财务账本。")
   ErrorLine(error);if(error.isNotEmpty())TextButton({refresh++}){Text("重试")}
   val d=data
   if(d==null&&!demo&&error.isEmpty())CircularProgressIndicator()
   if(d!=null){PageCard(""){Text("账面结余",fontSize=17.sp);Text(financeMoney(d.getLong("balanceCents")),fontSize=32.sp,color=OaPalette.Primary,fontWeight=FontWeight.Bold);Row(Modifier.fillMaxWidth()){Text("待收\n"+financeMoney(d.getLong("outstandingCents")),Modifier.weight(1f));Text("待确认\n"+financeMoney(d.getLong("pendingCents")),Modifier.weight(1f))}}
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
     Box(Modifier.weight(1f)){DateButton("起始日",startDate){startDate=it;if(endDate<it)endDate=it}}
     Box(Modifier.weight(1f)){DateButton("截止日",endDate,startDate){endDate=it}}
    }
    if(d.optString("startDate")==startDate&&d.optString("endDate")==endDate){
    val period=d.getJSONObject("period");Text("期初 ${financeMoney(period.getLong("openingCents"))} · 已收 ${financeMoney(period.getLong("incomeCents"))} · 已支 ${financeMoney(period.getLong("expenseCents"))}",fontSize=13.sp,color=OaPalette.TextSub)
    FinanceColumns(jsonRows(d.optJSONArray("income")),jsonRows(d.optJSONArray("expenses")),{receipt=it},{expense=it})
    PageCard(""){Row(Modifier.fillMaxWidth()){Text("期末结余",Modifier.weight(1f));Text(financeMoney(period.getLong("balanceCents")),fontWeight=FontWeight.Bold,color=OaPalette.Primary)}}
    Text("来源：${d.optString("source")} · ${Rules.displayTime(d.optString("checkedAt"))}",fontSize=13.sp,color=OaPalette.TextSub)
    }else if(error.isBlank()){Text("正在更新所选日期段…",fontSize=14.sp,color=OaPalette.TextSub);LinearProgressIndicator(Modifier.fillMaxWidth())}
   }
  }
 }
}
@Composable internal fun FinanceForm(api:ArchiveApi,me:Member,gid:String,kind:String,data:JSONObject?,openAlbum:Boolean=false,onClose:()->Unit){
 val scope=rememberCoroutineScope();var amount by rememberSaveable{mutableStateOf("")};var content by rememberSaveable{mutableStateOf("")};var remark by rememberSaveable{mutableStateOf("")};var date by rememberSaveable{mutableStateOf(Rules.today().toString())};var file by remember{mutableStateOf<DraftFile?>(null)};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf("")};var attachment by remember{mutableStateOf("")};val key=rememberSaveable(kind,amount,content,date,remark,file?.id){UUID.randomUUID().toString()};var capture by remember{mutableStateOf<File?>(null)}
 fun selected(uri:Uri){scope.launch{try{
  val chosen=prepareChatFile(api.context,uri)
  if(!chosen.mime.startsWith("image/")||chosen.bytes !in 1..20L*1024*1024){
   File(chosen.path).delete();error="付款截图需为图片，且不超过20 MiB";return@launch
  }
  file?.let{File(it.path).delete()};file=chosen;attachment="";error=""
 }catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()){it?.let(::selected)}
 var albumOpened by rememberSaveable{mutableStateOf(false)}
 LaunchedEffect(openAlbum){if(openAlbum&&!albumOpened){
  albumOpened=true
  picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
 }}
 val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){ok->val f=capture;if(ok&&f!=null)selected(FileProvider.getUriForFile(api.context,api.context.packageName+".files",f))}
 val isExpense=kind=="expense";val own=jsonRows(data?.optJSONArray("ownCharges")).filter{it.optString("status")=="unpaid"};val total=if(kind=="contribution")own.sumOf{it.getLong("amountCents")}else financeCents(amount)
 FullPage(if(isExpense)"申请支出"else if(kind=="contribution")"乐捐"else "赞助",{if(!busy)onClose()}){
  Column(Modifier.fillMaxSize().imePadding()){
   Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
    Text("${if(isExpense)"申请人"else "提交人"}：${me.name}",fontSize=18.sp)
    if(isExpense)DateButton("支出日期",date){date=it}
    if(kind=="contribution"){Text("待缴合计 ${financeMoney(total?:0)}",fontSize=22.sp);own.forEach{Text("${it.optString("date")} ${it.optString("typeName")} · ${financeMoney(it.getLong("amountCents"))}",fontSize=14.sp)}}else OutlinedTextField(amount,{amount=it},label={Text("金额（元）")},modifier=Modifier.fillMaxWidth(),singleLine=true,enabled=!busy)
    if(kind!="contribution")OutlinedTextField(content,{content=it.take(300)},label={Text(if(isExpense)"支出内容（必填）"else "赞助说明（选填）")},modifier=Modifier.fillMaxWidth(),enabled=!busy)
    if(isExpense){OutlinedTextField(remark,{remark=it.take(500)},label={Text("备注（选填）")},modifier=Modifier.fillMaxWidth(),enabled=!busy);Text("审批人：${data?.optJSONObject("approver")?.optString("name").orEmpty()}",fontSize=16.sp);Text("提交后将在全员群发送申请，审批通过后计入支出。",fontSize=14.sp)}else{
     Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
      if(kind!="contribution")OutlinedButton({val f=File(api.context.filesDir,"captures/${UUID.randomUUID()}.jpg").apply{parentFile?.mkdirs()};capture=f;camera.launch(FileProvider.getUriForFile(api.context,api.context.packageName+".files",f))},enabled=!busy){Text("拍照")}
      OutlinedButton({picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))},enabled=!busy){Text("从相册选择付款截图")}
     }
     file?.let{FinanceReceiptPreview(it);Text("已选：${it.name}",fontSize=14.sp)};Text("财务核实到账后确认，提交凭证不会直接增加结余。",fontSize=14.sp,color=OaPalette.TextSub)
    };ErrorLine(error);if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
   }
   Button({scope.launch{busy=true;error="";try{val b=JSONObject().put("clientRequestId",key);if(isExpense)b.put("date",date).put("content",content).put("amountCents",total).put("remark",remark)else{if(attachment.isEmpty())attachment=api.uploadChatAttachment(gid,file!!);b.put("kind",kind).put("amountCents",total).put("content",content).put("receiptAttachmentId",attachment);if(kind=="contribution")b.put("chargeIds",JSONArray(own.map{it.getString("id")}))};api.call("/social/conversations/$gid/finance/"+if(isExpense)"expenses"else "receipts","POST",b);onClose()}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}},enabled=!busy&&total!=null&&total>0&&(if(isExpense)content.isNotBlank()else file!=null),modifier=Modifier.fillMaxWidth().padding(16.dp)){Text(if(busy)"正在提交…"else if(isExpense)"提交申请"else "提交凭证")}
  }
 }
}
@Composable internal fun FinanceReceiptDetail(api: ArchiveApi, gid: String, initial: JSONObject, onClose: () -> Unit) {
 val incomeId = initial.getString("id")
 val base = "/social/conversations/$gid/finance"
 val scope = rememberCoroutineScope()
 val action = remember(incomeId) { FinanceActionState() }
 val busy = action.submitting
 var row by remember(incomeId) { mutableStateOf(initial) }
 var draft by remember(incomeId) { mutableStateOf<DraftFile?>(null) }
 var uploadedId by remember(incomeId) { mutableStateOf<String?>(null) }
 var error by remember(incomeId) { mutableStateOf("") }
 var decision by remember(incomeId) { mutableStateOf("") }
 var progress by remember(incomeId) { mutableStateOf("") }
 var refresh by remember(incomeId) { mutableIntStateOf(0) }
 val confirmKey = rememberSaveable(row.optString("id")) { UUID.randomUUID().toString() }
 val rejectKey = rememberSaveable(row.optString("id")) { UUID.randomUUID().toString() }
 val asset = row.optJSONObject("receiptAsset")
 val canUpload = row.optBoolean("canUploadReceipt") && row.optString("status") == "unpaid"
 val canDecide = row.optBoolean("canDecide") && row.optString("status") == "pending"
 val canBook = canDecide && asset?.optString("status") == "archived"

 LaunchedEffect(gid, incomeId, refresh) {
  if (api.member == null) return@LaunchedEffect
  val before = row
  try {
   val fresh = api.call("$base/income/$incomeId")
   if (!action.submitting && row === before) { row = fresh; error = "" }
  } catch (e: CancellationException) { throw e }
  catch (e: Exception) { if (!action.submitting && row === before) error = friendly(e) }
 }
 DisposableEffect(draft) { val staged = draft; onDispose { staged?.let { File(it.path).delete() } } }

 fun upload(uri: Uri? = null) {
  if (!canUpload || !action.begin()) return
  progress = "正在上传凭证…"
  error = ""
  scope.launch {
   try {
    val owner = api.member?.id ?: throw ApiFailure(401, "LOGIN_REQUIRED", "请重新登录")
    if (uri != null) {
     val chosen = prepareChatFile(api.context, uri)
     if (!chosen.mime.startsWith("image/") || chosen.bytes > 20 * 1024 * 1024) {
      File(chosen.path).delete()
      throw IllegalArgumentException("付款凭证须为20 MiB以内的图片")
     }
     draft = chosen
     uploadedId = null
    }
    val staged = requireNotNull(draft)
    val attachment = uploadedId ?: api.uploadChatAttachment(gid, staged).also { uploadedId = it }
    if (api.member?.id != owner) throw CancellationException("登录身份已变化")
    row = api.call("$base/charges/$incomeId/receipt", "POST", JSONObject()
     .put("clientRequestId", staged.id).put("receiptAttachmentId", attachment))
    draft = null
    uploadedId = null
   } catch (e: CancellationException) { throw e }
   catch (e: Exception) { error = friendly(e) }
   finally { progress = ""; action.finish() }
  }
 }
 val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { upload(it) } }

 if (decision.isNotEmpty()) AlertDialog(
  onDismissRequest = { decision = "" },
  title = { Text(if (decision == "confirmed") "确认实际到账？" else "退回凭证？") },
  text = { Text(if (decision == "confirmed") "请核对收款账户，确认收到 ${financeMoney(row.getLong("amountCents"))}。" else "退回后可重新上传凭证。") },
  confirmButton = { TextButton({
   val selected = decision
   if (canDecide && (selected == "rejected" || canBook) && action.begin()) {
    val key = if (selected == "confirmed") confirmKey else rejectKey
    decision = ""
    progress = "正在提交…"
    error = ""
    scope.launch {
     try {
      row = api.call("$base/receipts/${row.getString("id")}/decision", "POST", JSONObject()
       .put("clientRequestId", key).put("decision", selected))
     } catch (e: CancellationException) { throw e }
     catch (e: Exception) { error = friendly(e) }
     finally { progress = ""; action.finish() }
    }
   }
  }, enabled = !busy && canDecide && (decision == "rejected" || canBook)) { Text("确认") } },
  dismissButton = { TextButton({ decision = "" }) { Text("取消") } }
 )

 FullPage("收入详情", { if (!busy) onClose() }) {
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
   Text(row.optString("name"), fontSize = 22.sp)
   Text(financeMoney(row.getLong("amountCents")), fontSize = 32.sp, fontWeight = FontWeight.Bold)
   Text(financeStatus(row.optString("status")))
   Text(financeIncomeDescription(row))
   Text(row.optString("content"))
   if (asset != null || canUpload || canDecide) PageCard("付款凭证") {
    if (asset != null) key(api.member?.id) {
     val receipt = chatAsset(asset)
     FinanceReceiptImage(receipt) { preview -> api.download(receipt, { _, _ -> }, chat = true, preview = preview) }
    }
    else Text("请先上传付款截图", fontSize = 14.sp, color = OaPalette.TextSub)
    if (canUpload) {
     OutlinedButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !busy) { Text("从相册选择付款截图") }
     if (draft != null && error.isNotEmpty()) TextButton({ upload() }, enabled = !busy) { Text("重试上传") }
    }
   }
   if (row.optBoolean("legacy")) Notice("历史截图尚未经财务确认，请核对实际到账。", true)
   if (canUpload || canDecide) {
    Button({ decision = "confirmed" }, enabled = canBook && !busy, modifier = Modifier.fillMaxWidth(),
     colors = ButtonDefaults.buttonColors(disabledContainerColor = Color(0xFFD8DCE3), disabledContentColor = Color(0xFF535B67))) {
     Text("确认入账")
    }
    if (canDecide) TextButton({ decision = "rejected" }, enabled = !busy) { Text("退回凭证") }
   }
   if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(progress) }
   ErrorLine(error)
   if (error.isNotEmpty()) TextButton({ refresh++ }, enabled = !busy) { Text("刷新详情") }
  }
 }
}
@Composable internal fun FinanceExpenseCard(api:ArchiveApi,gid:String,r:JSONObject,onChanged:(JSONObject)->Unit){
 val scope=rememberCoroutineScope();val action=remember(r.optString("id")){FinanceActionState()};val busy=action.submitting;var error by remember{mutableStateOf("")};var decision by remember{mutableStateOf("")};val approveKey=rememberSaveable(r.optString("id")){UUID.randomUUID().toString()};val rejectKey=rememberSaveable(r.optString("id")){UUID.randomUUID().toString()}
 Column(verticalArrangement=Arrangement.spacedBy(8.dp)){Text("${r.optString("content")} · ${financeMoney(r.getLong("amountCents"))}",fontSize=17.sp,fontWeight=FontWeight.SemiBold);Text("${r.optString("date")} · 申请人 ${r.optString("name")}",fontSize=14.sp);Text(if(r.optString("status")=="pending")"申请中 · 待${r.optString("approverName")}审批"else financeStatus(r.optString("status")),fontSize=14.sp);if(busy||r.optBoolean("canDecide"))FinanceDecisionControls(busy,onApprove={decision="approved"},onReject={decision="rejected"});ErrorLine(error)}
 if(decision.isNotEmpty())AlertDialog(onDismissRequest={decision=""},title={Text(if(decision=="approved")"批准支出？"else "驳回支出？")},text={Text("${r.optString("content")} ${financeMoney(r.getLong("amountCents"))}")},confirmButton={TextButton({
  if(action.begin()){val selected=decision;val key=if(selected=="approved")approveKey else rejectKey;decision="";error="";scope.launch{try{val fresh=api.call("/social/conversations/$gid/finance/expenses/${r.getString("id")}/decision","POST",JSONObject().put("clientRequestId",key).put("decision",selected));onChanged(fresh)}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{action.finish()}}}
 },enabled=!busy){Text("确认")}},dismissButton={TextButton({decision=""}){Text("取消")}})
}
