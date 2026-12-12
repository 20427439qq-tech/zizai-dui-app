package cn.goodsilk.zzdoa

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

private val sundayLeaveReasons = linkedMapOf(
 "other" to "其他事由",
 "family_wedding" to "直系亲属婚嫁（红事）",
 "family_funeral" to "直系亲属丧事（白事）",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SundayShareSection(api: ArchiveApi, group: String) {
 val path = "/social/conversations/$group/sunday-share"
 val scope = rememberCoroutineScope()
 var state by remember(path) { mutableStateOf<JSONObject?>(null) }
 var busy by remember(path) { mutableStateOf(false) }
 var uploadStage by remember(path) { mutableStateOf<TransferStage?>(null) }
 var error by remember(path) { mutableStateOf("") }
 var leaveOpen by remember(path) { mutableStateOf(false) }
 var attendanceOpen by remember(path) { mutableStateOf(false) }
 var remarks by remember(path) { mutableStateOf("") }
 var reasonCategory by remember(path) { mutableStateOf("other") }
 var reasonMenu by remember(path) { mutableStateOf(false) }
 var leaveKey by remember(path) { mutableStateOf(UUID.randomUUID().toString()) }
 var confirmingLeaveCharge by remember(path) { mutableStateOf(false) }
 var pickerKind by rememberSaveable(path) { mutableStateOf("video") }
 var pickerDate by rememberSaveable(path) { mutableStateOf("") }

 suspend fun load() { state = api.call(path) }
 fun perform(action: suspend () -> Unit) {
  if (busy) return
  busy = true
  error = ""
  scope.launch {
   try { action() }
   catch (e: CancellationException) { throw e }
   catch (e: Exception) { error = friendly(e) }
   finally { busy = false }
  }
 }
 fun upload(uri: Uri, kind: String, date: String) = perform {
  check(date.isNotBlank() && (state == null || state?.optString("date") == date)) {
   "周日分享日期已变化，请重新选择文件"
  }
  uploadStage = TransferStage.Preparing
  var file: DraftFile? = null
  try {
   val selected = prepareChatFile(api.context,uri)
   file = selected
   val attachment = api.uploadChatAttachment(group, selected) { uploadStage = it.stage }
   uploadStage = TransferStage.Archiving
   val result = api.call("$path/files", "POST", JSONObject().put("date", date)
    .put("kind", kind).put("attachmentId", attachment).put("clientRequestId", selected.id))
   val current = state
   if (current?.optString("date") == date) {
    state = JSONObject(current.toString()).apply {
     getJSONObject("files").put(kind, result.getJSONObject("attachment"))
    }
   } else if (current == null) {
    load()
   }
  } catch (e: CancellationException) {
   throw e
  } catch (e: Exception) {
   val stage = uploadStage?.label?.removePrefix("正在") ?: "上传"
   throw IllegalStateException("${stage}未完成：${friendly(e)}",e)
  } finally {
   uploadStage = null
   file?.let {
    File(it.path).delete()
    removePreparedMedia(api.context,it)
   }
  }
 }
 val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  if (uri != null) upload(uri, pickerKind, pickerDate)
 }
 val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
  if (uri != null) upload(uri, "photo", pickerDate)
 }

 LaunchedEffect(path) {
  while (true) {
   if (!busy && !attendanceOpen && !leaveOpen) {
    try { load() }
    catch (e: CancellationException) { throw e }
    catch (e: Exception) {
     val day = Rules.today().dayOfWeek.value
     if (day == 6 || day == 7) error = friendly(e)
    }
   }
   delay(30_000)
  }
 }
 val data = state
 val mode = data?.optString("mode").orEmpty()
 if (mode == "hidden" || (mode.isEmpty() && error.isBlank())) return

 HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = CheckinPalette.Line)
 Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
  Text("周日分享", fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = CheckinPalette.Ink)
  if (mode == "leave") {
   Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text("明日线上分享", Modifier.weight(1f), color = CheckinPalette.Muted)
    OutlinedButton({
     confirmingLeaveCharge = false
     leaveKey = UUID.randomUUID().toString()
     leaveOpen = true
    }, enabled = !data!!.optBoolean("hasLeave")) {
     Text(if (data!!.optBoolean("hasLeave")) "已请假" else "明日请假")
    }
   }
   data?.optString("leaveChargeNotice")?.takeIf(String::isNotBlank)?.let {
    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
   }
   if (data?.optBoolean("leaveChargeExempt") == true) Text("本次免乐捐", color = CheckinPalette.Muted, fontSize = 14.sp)
  }
  if (mode == "sharing") {
   val canManage = data!!.optBoolean("canManage")
   Text("线上分享资料", color = CheckinPalette.Muted)
   for ((kind, label) in listOf("video" to "视频", "document" to "文档", "photo" to "合照")) {
    if (kind != "video") HorizontalDivider(color = CheckinPalette.Line)
    val asset = data.optJSONObject("files")?.optJSONObject(kind)
    Row(
     Modifier.fillMaxWidth().heightIn(min = 56.dp),
     horizontalArrangement = Arrangement.spacedBy(8.dp),
     verticalAlignment = Alignment.CenterVertically
    ) {
     Column(Modifier.weight(1f)) {
      Text(if (kind == "photo") label else "分享$label", color = CheckinPalette.Ink)
      Text(asset?.optString("originalName")?.takeIf(String::isNotBlank) ?: "待上传",
       fontSize = 13.sp, color = CheckinPalette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
     }
     if (canManage) OutlinedButton(onClick = {
      pickerKind = kind
      pickerDate = data.optString("date")
      if (kind == "photo") {
       photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
      } else {
       picker.launch(if (kind == "video") arrayOf("video/*") else arrayOf(
        "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-powerpoint", "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/pdf", "text/plain", "text/csv"))
      }
     }, enabled = !busy, modifier = Modifier.widthIn(min = 96.dp)) {
      Text(if (asset == null) "上传$label" else "更换")
     }
    }
    if (asset != null) key(asset.getString("attachmentId")) {
     ChatAttachmentCard(chatAsset(asset), api, mine = false, compact = true)
    }
   }
   if (canManage) {
    HorizontalDivider(color = CheckinPalette.Line)
    OutlinedButton({ attendanceOpen = true }, Modifier.fillMaxWidth(), enabled = !busy) {
     Text(if (data.optJSONObject("attendance") != null) "查看出勤及推送" else "登记出勤")
    }
   }
  }
  if (busy && !leaveOpen) {
   uploadStage?.let { Text(it.label, fontSize = 14.sp, color = CheckinPalette.Muted) }
   LinearProgressIndicator(Modifier.fillMaxWidth())
  }
  if (!leaveOpen) ErrorLine(error)
  if (mode.isEmpty() && error.isNotEmpty()) TextButton({ perform { load() } }) { Text("重新读取") }
 }
 if (leaveOpen && data != null) {
  val chargeNotice = data.optString("leaveChargeNotice")
  val chargeExempt = reasonCategory != "other"
  val chargeCents = if (chargeExempt) 0L else data.optLong("leaveChargeCents")
  val chargeApplies = chargeCents > 0
  fun submitLeave() = perform {
   val input = JSONObject().put("date", data.optString("date")).put("remarks", remarks.trim())
    .put("reasonCategory", reasonCategory).put("clientRequestId", leaveKey)
   if (confirmingLeaveCharge) input.put("confirmedChargeCents", chargeCents)
   val result = try { api.call("$path/leave", "POST", input) }
   catch (e: ApiFailure) {
    if (e.code == "LEAVE_CHARGE_ACK_REQUIRED" || e.code == "LEAVE_CHARGE_CHANGED") {
     load()
     confirmingLeaveCharge = false
     leaveKey = UUID.randomUUID().toString()
    }
    throw e
   }
   state = result.put("mode", "leave")
   leaveOpen = false
   remarks = ""
  }
  ModalBottomSheet(onDismissRequest = { if (!busy) leaveOpen = false }) {
   Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
    .padding(horizontal = 20.dp).padding(bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(if (confirmingLeaveCharge) "确认请假及乐捐" else "周日分享请假",
     fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
    Text("请假日期  ${data.optString("date")}（周日）")
    if (!confirmingLeaveCharge) {
     Text("请假原因类别", fontWeight = FontWeight.SemiBold)
     Box {
      OutlinedButton({ reasonMenu = true }, enabled = !busy) {
       Text(sundayLeaveReasons.getValue(reasonCategory) + " ▾")
      }
      DropdownMenu(expanded = reasonMenu, onDismissRequest = { reasonMenu = false }) {
       sundayLeaveReasons.forEach { (key, label) ->
        DropdownMenuItem(text = { Text(label) }, onClick = {
         reasonCategory = key
         leaveKey = UUID.randomUUID().toString()
         reasonMenu = false
        })
       }
      }
     }
    }
    if (chargeExempt) Text("本次免乐捐", fontWeight = FontWeight.SemiBold, color = CheckinPalette.Ink)
    if (chargeApplies) Surface(color = MaterialTheme.colorScheme.errorContainer) {
     Text(chargeNotice, Modifier.fillMaxWidth().padding(12.dp),
      fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
    }
    if (!confirmingLeaveCharge) OutlinedTextField(remarks, { value ->
      remarks = value.take(500)
      leaveKey = UUID.randomUUID().toString()
     }, Modifier.fillMaxWidth(), label = { Text("备注（必填）") },
      placeholder = { Text("请补充请假说明") }, minLines = 3, enabled = !busy)
    ErrorLine(error)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
     OutlinedButton({ leaveOpen = false }, Modifier.weight(1f), enabled = !busy) { Text("取消") }
     Button({
      if (chargeApplies && !confirmingLeaveCharge) confirmingLeaveCharge = true
      else submitLeave()
     }, Modifier.weight(1f), enabled = remarks.isNotBlank() && !busy) {
      Text(when {
       confirmingLeaveCharge -> "确认请假并记乐捐"
       chargeApplies -> "继续"
       else -> "提交"
      })
     }
    }
   }
  }
 }
 if (attendanceOpen && data != null) {
  SundayAttendanceDialog(api, path, data, onClose = { attendanceOpen = false }) { confirmed ->
   state = JSONObject(data.toString()).put("attendance", confirmed)
  }
 }
}

@Composable
private fun SundayAttendanceDialog(
 api: ArchiveApi, path: String, data: JSONObject, onClose: () -> Unit,
 onConfirmed: (JSONObject) -> Unit,
) {
 val scope = rememberCoroutineScope()
 val late = remember { mutableStateMapOf<String, String>() }
 val absent = remember { mutableStateListOf<String>() }
 var picker by remember { mutableStateOf("") }
 var preview by remember { mutableStateOf(data.optJSONObject("attendance")) }
 var recorded by remember { mutableStateOf(preview?.has("confirmedAt") == true) }
 var requestId by remember { mutableStateOf(UUID.randomUUID().toString()) }
 var busy by remember { mutableStateOf(false) }
 var error by remember { mutableStateOf("") }
 val date = data.getString("date")
 val members = jsonRows(data.optJSONArray("members"))
 fun submit(confirm: Boolean) {
  if (busy) return
  val input = JSONObject().put("date", date)
   .put("late", JSONArray(members.mapNotNull { row ->
    val id = row.getString("id")
    late[id]?.toIntOrNull()?.let { JSONObject().put("memberId", id).put("minutes", it) }
   })).put("absent", JSONArray(members.map { it.getString("id") }.filter(absent::contains)))
  val op = if (confirm) "confirm" else "preview"
  if (confirm) input.put("revision", preview?.getString("revision")).put("clientRequestId", requestId)
  error = ""
  busy = true
  scope.launch {
   try {
    val result = api.call("$path/$op", "POST", input)
    preview = result
    if (confirm) { recorded = true; onConfirmed(result) }
   } catch (e: CancellationException) { throw e }
   catch (e: Exception) { error = friendly(e) }
   finally { busy = false }
  }
 }

 Dialog(onDismissRequest = { if (!busy) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
  Surface(Modifier.fillMaxSize(), color = CheckinPalette.Cream) {
   Column(Modifier.fillMaxSize().imePadding().padding(16.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
     Text(if (preview == null) "周日分享出勤" else "乐捐推送确认",
      Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 21.sp)
     TextButton(onClose, enabled = !busy) { Text("关闭") }
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
     Text("周日分享 · $date")
     val leaveNames = jsonRows(data.optJSONArray("leaveMembers")).map { it.getString("name") }
     Text("已请假：" + leaveNames.joinToString("、").ifEmpty { "暂无" },
      fontSize = 14.sp, color = CheckinPalette.Muted)
     val result = preview
     if (result == null) {
      PageCard("迟到") {
       OutlinedButton({ picker = "late" }) { Text("选择迟到人") }
       members.forEach { row ->
        val id = row.getString("id")
        late[id]?.let { minutes ->
         Row(verticalAlignment = Alignment.CenterVertically) {
          Text(row.getString("name"), Modifier.weight(1f))
          OutlinedTextField(minutes, { late[id] = it.filter(Char::isDigit).take(4) }, Modifier.width(100.dp),
           suffix = { Text("分钟") }, singleLine = true,
           keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
           label = { Text("分钟数") })
         }
        }
       }
       Text("每分钟 ¥100，最高 ¥1,000", color = CheckinPalette.Muted)
      }
      PageCard("缺席") {
       OutlinedButton({ picker = "absent" }) { Text("选择缺席人") }
       members.filter { it.getString("id") in absent }.forEach { Text(it.getString("name")) }
       Text("未请假缺席 ¥1,000", color = CheckinPalette.Muted)
      }
     } else {
      PageCard("") {
       jsonRows(result.optJSONArray("rows")).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
         Text("${row.getString("name")} · ${row.getString("reason")}", Modifier.weight(1f))
         Text(financeMoney(row.getLong("amountCents")), fontWeight = FontWeight.SemiBold)
        }
       }
       HorizontalDivider()
       Text("合计 ${financeMoney(result.getLong("totalCents"))}", fontWeight = FontWeight.Bold)
       if (recorded) Text(if (result.optJSONArray("messageIds")?.length() == 0)
        "出勤已确认，无需推送" else "乐捐通知已推送")
      }
     }
     ErrorLine(error)
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (!recorded) {
     if (preview != null) OutlinedButton({
      preview = null
      requestId = UUID.randomUUID().toString()
     }, Modifier.fillMaxWidth(), enabled = !busy) { Text("返回修改") }
     Button({ submit(preview != null) }, Modifier.fillMaxWidth(),
      enabled = !busy && (preview != null || late.values.all { (it.toIntOrNull() ?: 0) in 1..1440 })) {
      Text(if (preview == null) "预览乐捐" else if (preview?.optLong("totalCents") == 0L) "确认出勤" else "确认并推送")
     }
    }
   }
  }
 }
 if (picker.isNotEmpty()) {
  AlertDialog(onDismissRequest = { picker = "" },
   title = { Text(if (picker == "late") "选择迟到人" else "选择缺席人") },
   text = {
    Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
     members.forEach { row ->
      val id = row.getString("id")
      val isLate = picker == "late"
      Row(verticalAlignment = Alignment.CenterVertically) {
       Checkbox(if (isLate) id in late else id in absent, { selected ->
        if (isLate) { if (selected) late[id] = "" else late.remove(id) }
        else { if (selected) absent.add(id) else absent.remove(id) }
       }, enabled = if (isLate) id !in absent else id !in late)
       Text(row.getString("studentNo") + "  " + row.getString("name"))
      }
     }
    }
   }, confirmButton = { TextButton({ picker = "" }) { Text("完成") } })
 }
}
