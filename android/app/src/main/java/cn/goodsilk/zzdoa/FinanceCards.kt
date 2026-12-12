package cn.goodsilk.zzdoa

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.*
import java.io.File
import java.io.IOException
import kotlinx.coroutines.*
import org.json.JSONObject

internal class FinanceActionState {
 var submitting by mutableStateOf(false)
  private set
 fun begin():Boolean { if(submitting)return false;submitting=true;return true }
 fun finish(){submitting=false}
}
internal fun financeIncomeDescription(r:JSONObject):String {
 if(r.optString("kind")=="sponsorship")return r.optString("content").takeIf{it.isNotBlank()}?.let{"赞助 · $it"}?:"赞助"
 val names=jsonRows(r.optJSONArray("chargeItems")).map{it.optString("typeName")}.filter{it.isNotBlank()&&it!="待核"}.distinct()
 val items=jsonRows(r.optJSONArray("chargeItems"));val overdue=items.isNotEmpty()&&items.all{it.optString("reason").let{reason->reason.contains("未按时")||reason.contains("逾期")}}
 return if(names.isEmpty())"乐捐项目待核"else names.joinToString("、")+(if(overdue)"逾期乐捐"else "乐捐")
}
@Composable internal fun FinanceDecisionControls(submitting:Boolean,approveLabel:String="批准",rejectLabel:String="驳回",onApprove:()->Unit,onReject:()->Unit){
 if(submitting)Text("提交中…",Modifier.heightIn(min=44.dp).wrapContentHeight().semantics{liveRegion=LiveRegionMode.Polite;disabled()},color=Color.Gray,fontSize=16.sp)
 else Row {TextButton(onApprove){Text(approveLabel)};TextButton(onReject){Text(rejectLabel)}}
}
@Composable internal fun FinanceReceiptPreview(file:DraftFile){
 Box(Modifier.fillMaxWidth().semantics{contentDescription="凭证照片预览"},contentAlignment=Alignment.Center){PendingMediaCard(file,null)}
}

@Composable internal fun FinanceReceiptImage(asset: Asset, download: suspend (preview: Boolean) -> File) {
 val context = LocalContext.current
 val scope = rememberCoroutineScope()
 var picture by remember(asset) { mutableStateOf<Bitmap?>(null) }
 var previewFailed by remember(asset) { mutableStateOf(false) }
 var attempt by remember(asset) { mutableIntStateOf(0) }
 var original by remember(asset) { mutableStateOf<File?>(null) }
 var opening by remember(asset) { mutableStateOf(false) }
 var originalError by remember(asset) { mutableStateOf("") }

 LaunchedEffect(asset, attempt) {
  previewFailed = false
  var source: File? = null
  try {
   source = download(asset.previewAvailable)
   picture = decodeArchivedImage(source, maxSide = 1200) ?: throw IOException("无法解码凭证图片")
  } catch (e: CancellationException) { throw e }
  catch (_: Exception) { previewFailed = true }
  finally { if (!asset.previewAvailable) source?.delete() }
 }
 fun openOriginal() {
  if (opening) return
  opening = true
  originalError = ""
  scope.launch {
   try { original = download(false) }
   catch (e: CancellationException) { throw e }
   catch (e: Exception) { originalError = friendly(e) }
   finally { opening = false }
  }
 }
 val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(asset.mime)) { uri ->
  val source = original
  if (uri != null && source != null) scope.launch {
   try {
    withContext(Dispatchers.IO) {
     context.contentResolver.openOutputStream(uri, "w")?.use { output -> source.inputStream().use { it.copyTo(output) } }
      ?: throw IOException("无法保存原图")
    }
   } catch (e: CancellationException) { throw e }
   catch (e: Exception) { originalError = friendly(e) }
  }
 }
 DisposableEffect(original) { val file = original; onDispose { file?.delete() } }

 Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
  val image = picture
  when {
   image != null -> Image(image.asImageBitmap(), "放大付款凭证", Modifier.fillMaxWidth().heightIn(max = 260.dp)
    .clickable(enabled = !opening, onClick = ::openOriginal), contentScale = ContentScale.Fit)
   previewFailed -> {
    Text("预览加载失败，可查看原图", fontSize = 14.sp, color = OaPalette.TextSub)
    TextButton({ attempt++ }, enabled = !opening) { Text("重试预览") }
   }
   else -> Text("正在加载付款凭证…", fontSize = 14.sp, color = OaPalette.TextSub)
  }
  TextButton(::openOriginal, enabled = !opening) { Text(if (opening) "正在读取原图…" else "查看原图") }
  ErrorLine(originalError)
 }
 original?.let { file -> MediaPreview(file, asset, onClose = { original = null }, onSave = { save.launch(asset.name) }) }
}
/** Trailing fields use the card width and wrap rather than truncate. */
@Composable private fun FinanceIdentityLine(name:String,date:String){
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
  Text(name,Modifier.weight(0.44f).alignByBaseline(),fontSize=16.sp,fontWeight=FontWeight.SemiBold)
  Text(date,Modifier.weight(0.56f).alignByBaseline(),fontSize=13.sp,color=OaPalette.TextSub,textAlign=androidx.compose.ui.text.style.TextAlign.End)
 }
}
@Composable private fun FinanceAmountLine(amount:Long,status:String,color:Color){
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
  Text(financeMoney(amount),Modifier.weight(1f).alignByBaseline(),fontSize=16.sp,fontWeight=FontWeight.Bold)
  Text(status,Modifier.alignByBaseline(),fontSize=13.sp,color=color,textAlign=androidx.compose.ui.text.style.TextAlign.End,maxLines=1,softWrap=false)
 }
}
@Composable internal fun FinanceColumns(incomes:List<JSONObject>,expenses:List<JSONObject>,onIncome:(JSONObject)->Unit,onExpense:(JSONObject)->Unit){
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
  Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
   Text("收入",fontSize=20.sp,color=OaPalette.Primary,fontWeight=FontWeight.Bold)
   if(incomes.isEmpty())Text("暂无收入记录",fontSize=14.sp)
   incomes.forEach{r->Card(onClick={onIncome(r)},modifier=Modifier.fillMaxWidth().semantics{contentDescription="收入账目：${r.optString("id")}"},colors=CardDefaults.cardColors(containerColor=Color.White)){
    Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
     FinanceIdentityLine(r.optString("name"),r.optString("ledgerDate").takeIf{it!="null"&&it.isNotBlank()}?:r.optString("bookedDate").takeIf{it!="null"&&it.isNotBlank()}?:r.optString("createdAt").take(10))
     FinanceAmountLine(r.getLong("amountCents"),financeStatus(r.optString("status")),if(r.optString("status")=="unpaid")Color.Red else if(r.optString("status")=="confirmed")Color(0xFF178348)else Color(0xFF9B6619))
     Text(financeIncomeDescription(r),fontSize=14.sp)
     if(!r.isNull("balanceCents"))Text("结余 "+financeMoney(r.getLong("balanceCents")),fontSize=13.sp)
    }
   }}
  }
  Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
   Text("支出",fontSize=20.sp,color=OaPalette.Primary,fontWeight=FontWeight.Bold)
   if(expenses.isEmpty())Text("暂无支出记录",fontSize=14.sp)
   expenses.forEach{r->Card(onClick={onExpense(r)},modifier=Modifier.fillMaxWidth().semantics{contentDescription="支出账目：${r.optString("id")}"},colors=CardDefaults.cardColors(containerColor=Color.White)){
    Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
     FinanceIdentityLine(r.optString("name","支出"),r.optString("date"))
     FinanceAmountLine(r.getLong("amountCents"),if(r.optString("status")=="pending")"申请中"else financeStatus(r.optString("status")),OaPalette.Primary)
     Text(r.optString("content"),fontSize=14.sp)
     if(!r.isNull("balanceCents"))Text("结余 "+financeMoney(r.getLong("balanceCents")),fontSize=13.sp)
    }
   }}
  }
 }
}
