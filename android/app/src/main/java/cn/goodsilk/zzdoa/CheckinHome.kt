package cn.goodsilk.zzdoa

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class CheckinRecallTarget(val id:String,val revision:String,val label:String)

internal object CheckinPalette {val Ink=Color(0xFF173D32);val Muted=Color(0xFF55645B);val Cream=Color(0xFFF5F3EB);val Paper=Color(0xFFFFFEF9);val Line=Color(0xFFDCDED2);val Amber=Color(0xFF8A5A2B)}
internal fun checkinAction(status:String,id:String?)=if(status!="missing"&&!id.isNullOrBlank())"查看"else "提交"
internal fun checkinStatus(server:JSONObject?,draft:Boolean,upload:HomeworkUploadPhase?=null):String =
 checkinStatusLabel(server?.optString("status"),draft,upload)
internal fun checkinStatusLabel(status:String?,draft:Boolean,upload:HomeworkUploadPhase?):String=when(status){
 "on_time"->if(draft)"已提交 · 另有草稿"else "已提交"
 "late"->"迟交 · 乐捐保留"
 "pending"->"微信作业已归档 · 等待考核核对"
 "missing"->upload?.label ?: if(draft)"草稿·未提交"else "待提交"
 else->upload?.label ?: "状态待读取"
}
@Composable internal fun CheckinHome(api:ArchiveApi,me:Member,catalog:Catalog,demo:Boolean,caps:Capabilities,onLedger:()->Unit,onCaptureActive:(Boolean)->Unit,externalRevision:Int=0){
 var dailyNoteOpen by rememberSaveable{mutableStateOf(false)}
 var travelOpen by rememberSaveable{mutableStateOf(false)}
 if(travelOpen)TravelPage(api,me,caps.assignmentGroupId,demo,onClose={travelOpen=false})
 var leaveOpen by rememberSaveable{mutableStateOf(false)}
 if(leaveOpen)HomeworkLeavePage(api,me,caps.assignmentGroupId,demo,onChanged={},onClose={leaveOpen=false})
 val store=remember{DraftStore(api.context)};val scope=rememberCoroutineScope();val active=foreground()
 var date by rememberSaveable{mutableStateOf(catalog.today.toString())};var task by rememberSaveable{mutableStateOf<String?>(null)};var revision by remember{mutableIntStateOf(0)}
 var drafts by remember{mutableStateOf<List<UploadDraft>>(emptyList())};var checkins by remember{mutableStateOf<JSONObject?>(null)};var error by remember{mutableStateOf("")};var selected by remember{mutableStateOf<Assignment?>(null)};var opening by remember{mutableStateOf(false)}
 var uploadRevision by remember(me.id){mutableIntStateOf(0)}
 DisposableEffect(api.context,me.id){
  val stop=HomeworkUploads.observe(api.context){uploadRevision++}
  onDispose { stop() }
 }
 val uploadPhases=remember(drafts,uploadRevision,me.id){
  drafts.filter{it.memberId==me.id}.mapNotNull{d->HomeworkUploads.checkinPhase(api.context,d)?.let{d.id to it}}.toMap()
 }
 var recallTarget by remember(me.id){mutableStateOf<CheckinRecallTarget?>(null)}
 var withdrawing by remember(me.id){mutableStateOf(false)}
 var withdrawError by remember(me.id){mutableStateOf("")}
 LaunchedEffect(revision,active,task,withdrawing,externalRevision,dailyNoteOpen){if(active&&task==null&&!withdrawing&&!dailyNoteOpen)while(true){try{
  drafts=withContext(Dispatchers.IO){store.list(me.id)}
  if(!demo){val data=api.call("/checkins?steps=screenshot");date=data.getString("date");checkins=data}else{date=catalog.today.toString();checkins=JSONObject().put("items",org.json.JSONArray(Rules.scheduled(catalog.today).map{JSONObject().put("type",it).put("status","missing")}))};error=""
 }catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)};delay(if(jsonRows(checkins?.optJSONArray("items")).any{it.optJSONObject("verification")?.optString("status")=="processing"})3000 else 15000)}}
 if(task=="steps")StepsPhotoPage(api,me,date,demo,onClose={revision++;task=null})
 else if(task!=null)QuickHomeworkSubmit(api,me,date,task!!,demo,caps,onCaptureActive,onClose={revision++;task=null})
 if(dailyNoteOpen)DailyNotesScreen(api,me,date,demo,caps,onCaptureActive,onClose={dailyNoteOpen=false;revision++})
 selected?.let{AssignmentDialog(it,api,demo){selected=null}}
 val day=runCatching{LocalDate.parse(date)}.getOrDefault(catalog.today);val types=Rules.scheduled(day);val rows=jsonRows(checkins?.optJSONArray("items"));val known=checkins!=null&&error.isBlank()
 val serverTime=checkins?.optString("serverTime").orEmpty()
 val deadline=checkins?.optString("deadline").orEmpty()
 val beforeCutoff=serverTime.isNotEmpty()&&serverTime<deadline
 fun submitted(row:JSONObject)=checkinAction(row.optString("status"),row.optString("submissionId").takeUnless{row.isNull("submissionId")})=="查看"
 val count=rows.count(::submitted)
 val qualified=rows.count{it.optJSONObject("verification")?.optString("status")=="passed"}
 val failed=rows.count{it.optJSONObject("verification")?.optString("status")=="failed"}
 val excused=rows.count{!it.isNull("homeworkLeave")&&!submitted(it)}
 recallTarget?.let{target->
  AlertDialog(
   onDismissRequest={if(!withdrawing)recallTarget=null},
   title={Text("撤回今天的${target.label}？")},
   text={Column{Text("撤回后，本次提交将失效。请在截止前重新提交。");ErrorLine(withdrawError)}},
   dismissButton={TextButton({recallTarget=null},enabled=!withdrawing){Text("取消")}},
   confirmButton={TextButton({
    if(withdrawing)return@TextButton
    withdrawing=true;withdrawError=""
    scope.launch{
     try{
      val result=api.call("/checkins/withdraw","POST",JSONObject().put("submissionId",target.id).put("revision",target.revision))
      val current=checkins
      if(current!=null&&current.optString("date")==result.optString("date")){
       val updated=jsonRows(current.optJSONArray("items")).map{r->
        if(r.optString("type")!=result.optString("type"))r else JSONObject(r.toString())
         .put("status","missing").put("submissionId",JSONObject.NULL).put("submittedAt",JSONObject.NULL).put("canWithdraw",false)
       }
       checkins=JSONObject(current.toString()).put("items",org.json.JSONArray(updated))
      }
      val retired=result.optJSONArray("withdrawnDraftIds")?.let{ids->(0 until ids.length()).map(ids::optString)}.orEmpty()
      val oldDraft=drafts.firstOrNull{it.date==result.optString("date")&&it.type==result.optString("type")&&it.id in retired}
      if(oldDraft!=null){
       drafts=drafts.filterNot{it.id==oldDraft.id}
       withContext(Dispatchers.IO){
        runCatching{store.forTask(me.id,oldDraft.date,oldDraft.type)?.takeIf{it==oldDraft}?.let(store::discard)}
       }
      }
      recallTarget=null
      revision++
     }catch(e:CancellationException){throw e}catch(e:Exception){
      withdrawError=friendly(e)
     }finally{withdrawing=false}
    }
   },enabled=!withdrawing){Text(if(withdrawing)"撤回中…"else "确认撤回",color=if(withdrawing)CheckinPalette.Muted else MaterialTheme.colorScheme.error)}}
  )
 }
 MaterialTheme(colorScheme=MaterialTheme.colorScheme.copy(primary=CheckinPalette.Ink,onPrimary=CheckinPalette.Paper,surface=CheckinPalette.Paper,onSurface=CheckinPalette.Ink)){
 LazyColumn(Modifier.fillMaxSize().background(CheckinPalette.Cream),contentPadding=PaddingValues(14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  item{Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),color=CheckinPalette.Paper,border=BorderStroke(1.dp,CheckinPalette.Line)){
   Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Text(day.format(DateTimeFormatter.ofPattern("M月d日 EEEE",Locale.CHINESE)),fontSize=15.sp,color=CheckinPalette.Ink);Text(if(checkins?.optJSONObject("assignmentClock")?.optString("zoneId")?.let{it.isNotBlank()&&it!="Asia/Shanghai"}==true)"当地22:00截止"else "今日22:00截止",fontSize=13.sp,color=CheckinPalette.Muted)}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){Text(if(known)"已交 $count / ${types.size}"else "已交 — / ${types.size}",fontSize=28.sp,fontFamily=FontFamily.Serif,color=CheckinPalette.Ink);Row(verticalAlignment=Alignment.CenterVertically){TextButton({leaveOpen=true},enabled=demo||caps.assignmentGroupId.isNotBlank()){Text("请假",fontSize=16.sp)};TextButton({travelOpen=true},enabled=demo||caps.assignmentGroupId.isNotBlank()){Text("出国",fontSize=16.sp)}}}
    checkins?.optJSONObject("assignmentClock")?.takeIf{it.optString("zoneId")!="Asia/Shanghai"}?.let{clock->Text("${clock.optString("countryName")} · ${clock.optString("zoneName")} · 按当地日期打卡",fontSize=14.sp,color=CheckinPalette.Muted)}
    Text(if(!known)if(error.isBlank())"正在读取提交状态…"else "状态读取失败"else "合格 $qualified / ${types.size} · 待更正 $failed 项"+(if(excused>0)" · 请假${excused}项"else ""),fontSize=14.sp,color=CheckinPalette.Muted)
    if(known)LinearProgressIndicator(progress={(qualified+excused).toFloat()/types.size.coerceAtLeast(1)},modifier=Modifier.fillMaxWidth().height(6.dp),color=CheckinPalette.Ink,trackColor=CheckinPalette.Line)
    if(error.isNotBlank()){ErrorLine(error);TextButton({revision++}){Text("重新读取")}}
    if(demo)Text("合成演示 · 不计正式打卡",fontSize=13.sp,color=CheckinPalette.Amber)
   }
  }}
  item{Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),color=CheckinPalette.Paper,border=BorderStroke(1.dp,CheckinPalette.Line)){
   Column{
    Text("今日作业",Modifier.padding(start=16.dp,top=14.dp,bottom=10.dp),fontSize=21.sp,fontFamily=FontFamily.Serif,color=CheckinPalette.Ink)
    types.forEach{type->
     HorizontalDivider(Modifier.padding(horizontal=12.dp),color=CheckinPalette.Line)
     val server=rows.find{it.optString("type")==type}
     val local=drafts.firstOrNull{it.date==date&&it.type==type&&it.archivedSubmissionId==null&&it.files.isNotEmpty()}
     val upload=local?.let{uploadPhases[it.id]}
     val id=server?.optString("submissionId")?.takeUnless{it.isBlank()||it=="null"};val action=checkinAction(server?.optString("status").orEmpty(),id)
     val onLeave=server!=null&&!server.isNull("homeworkLeave")
     val verification=server?.optJSONObject("verification")
     val verdict=verification?.let{checkinVerdict(it.optString("status"),it.optString("reason"))}
     val token=server?.optString("withdrawRevision").orEmpty()
     val canWithdraw=!demo&&known&&beforeCutoff&&!onLeave&&id!=null&&server?.optBoolean("canWithdraw")==true&&token.isNotBlank()
     val openAssignment:()->Unit={scope.launch{opening=true;try{selected=api.detail(requireNotNull(id));error=""}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{opening=false}}}
     val requestWithdrawal:()->Unit={if(id!=null){withdrawError="";recallTarget=CheckinRecallTarget(id,token,catalog.types[type]?:Rules.types[type].orEmpty())}}
     Row(Modifier.semantics{contentDescription="作业项目："+type}.fillMaxWidth().heightIn(min=70.dp).padding(horizontal=16.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
      val icon=when(type){"work_plan"->Icons.Default.DateRange;"steps"->Icons.Default.Favorite;"scripture_copy"->Icons.Default.Edit;"video_diary"->Icons.Default.PlayArrow;"chant_audio"->Icons.Default.Call;else->Icons.Default.List}
      Icon(icon,null,Modifier.size(27.dp),tint=CheckinPalette.Ink)
      Column(Modifier.weight(1f)){
       Text(if(type=="steps")"万步及锻炼" else catalog.types[type]?:Rules.types[type].orEmpty(),fontSize=17.sp,color=CheckinPalette.Ink)
       val status=when{
        error.isNotBlank()->upload?.label ?: "状态待确认"
        onLeave->"已请假 · 免打卡"
        verdict!=null->verdict.label
        type=="steps"&&action=="查看"->if(server?.optString("status")=="late")"截图迟交" else "已提交步数截图"
        else->checkinStatus(server,local!=null,upload)
       }
       Text(status,fontSize=13.sp,color=when{
        verdict?.failed==true||status==HomeworkUploadPhase.Failed.label->MaterialTheme.colorScheme.error
        local!=null||server?.optString("status")=="late"->CheckinPalette.Amber
        else->CheckinPalette.Muted
       })
       if(type=="work_plan"&&action=="查看")Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        if(canWithdraw)TextButton(requestWithdrawal,enabled=!withdrawing,contentPadding=PaddingValues(horizontal=0.dp,vertical=4.dp)){Text("撤回",fontSize=14.sp,color=MaterialTheme.colorScheme.error)}
        if(verdict?.failed==true)TextButton({task=type},enabled=!withdrawing,contentPadding=PaddingValues(horizontal=0.dp,vertical=4.dp)){Text("重交",fontSize=14.sp)}
       }
      }
      if(known&&verdict!=null&&verdict.symbol.isNotEmpty())Text(verdict.symbol,fontSize=24.sp,fontWeight=FontWeight.Bold,color=if(verdict.qualified)Color(0xFF14843B)else MaterialTheme.colorScheme.error,modifier=Modifier.semantics{contentDescription=if(verdict.qualified)"核验通过"else "核验未通过"})
      if(type=="work_plan"){
       Column(horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(6.dp)){
        Button({dailyNoteOpen=true},enabled=!withdrawing,shape=RoundedCornerShape(7.dp),contentPadding=PaddingValues(horizontal=8.dp),modifier=Modifier.width(72.dp).heightIn(min=44.dp)){Text("日日新",fontSize=14.sp)}
        OutlinedButton({if(action=="查看")openAssignment()else task=type},enabled=!withdrawing&&!opening,shape=RoundedCornerShape(7.dp),border=BorderStroke(1.dp,CheckinPalette.Ink),contentPadding=PaddingValues(horizontal=8.dp),modifier=Modifier.width(72.dp).heightIn(min=44.dp)){Text(if(action=="查看")"查看"else "上传",fontSize=14.sp)}
       }
      }
      else if(type=="steps")Column(horizontalAlignment=Alignment.End){
       Button({task=type},enabled=!withdrawing,contentPadding=PaddingValues(horizontal=10.dp),modifier=Modifier.heightIn(min=44.dp)){Text("照片",fontSize=14.sp)}
       if(canWithdraw)TextButton(requestWithdrawal,enabled=!withdrawing){Text("撤回",fontSize=14.sp)}
      }
      else if(action=="查看")Row(verticalAlignment=Alignment.CenterVertically){
       TextButton(openAssignment,enabled=!opening&&!withdrawing,modifier=Modifier.width(48.dp),contentPadding=PaddingValues(horizontal=4.dp)){Text("查看",fontSize=14.sp)}
       if(canWithdraw)TextButton(requestWithdrawal,enabled=!withdrawing,modifier=Modifier.width(48.dp),contentPadding=PaddingValues(horizontal=4.dp)){Text("撤回",fontSize=14.sp,color=MaterialTheme.colorScheme.error)}
       if(verdict?.failed==true)TextButton({task=type},enabled=!withdrawing){Text("重交",fontSize=14.sp)}
      }
      else if(type!="work_plan")Button({task=type},shape=RoundedCornerShape(7.dp),contentPadding=PaddingValues(horizontal=14.dp),modifier=Modifier.width(if(type=="steps")96.dp else 72.dp).heightIn(min=44.dp)){Text(if(type=="steps")"截图打卡" else "提交",fontSize=14.sp)}
     }
    }
    if (!demo && caps.assignmentGroupId.isNotBlank()) {
     SundayShareSection(api, caps.assignmentGroupId)
    }
   }
  }}
 }
 }
}
@Composable fun CheckinRulesDialog(onClose:()->Unit,onLedger:()->Unit){
 AlertDialog(onDismissRequest=onClose,title={Text("打卡规则")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
  Text("每日22:00截止，以服务器归档提交时间为准。草稿、上传中和归档中均不算已提交。")
  Text("每日：工作计划、一万步、练字、视频日记、诵读录音。周三、周六各交一篇笔头作业，周日提交企业哲学。")
  Text("每人每项逾期或漏交乐捐1000元，多项累加；补交不取消已发生的乐捐。次日12:00前上传付款截图。请假经指定审批人通过后，所选日期和项目免算乐捐；待审批、驳回不免算。")
  Text("各项格式与命名要求在提交页面查看。")
 }},confirmButton={TextButton(onClose){Text("知道了")}},dismissButton={TextButton(onLedger){Text("我的乐捐")}})
}

@Composable
internal fun TeamCheckinDialog(api: ArchiveApi, demo: Boolean, onClose: () -> Unit) {
    val zone = remember { ZoneId.of("Asia/Shanghai") }
    val today = LocalDate.now(zone)
    var date by rememberSaveable { mutableStateOf(today.toString()) }
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val active = foreground()
    var selectedReview by remember { mutableStateOf<JSONObject?>(null) }
    var leaderboardDate by rememberSaveable { mutableStateOf<String?>(null) }
    selectedReview?.let { target ->
        TeamCheckinReviewDialog(api, target, queue = data?.let { report -> jsonRows(report.optJSONArray("rows")).flatMap { row -> jsonRows(report.optJSONArray("columns")).mapNotNull { col -> val type=col.optString("type");if(row.optJSONObject("evidence")?.optJSONObject(type)?.optString("submissionId").isNullOrBlank())null else JSONObject().put("memberId",row.getString("id")).put("date",date).put("type",type) } } }.orEmpty(), onClose = { selectedReview = null; retry++ })
    }
    LaunchedEffect(date, retry, active, selectedReview != null) {
        if (demo || !active || selectedReview != null) return@LaunchedEffect
        data = null
        error = ""
        while (true) {
            try {
                val fresh = api.call("/checkins/team?date=$date")
                currentCoroutineContext().ensureActive()
                check(fresh.optString("date") == date)
                data = fresh
                error = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = friendly(e)
            }
            delay(5000)
        }
    }
    SafeDialog(onClose = onClose) {
        Surface(Modifier.fillMaxSize(), color = CheckinPalette.Cream) {
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("作业核对", Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onClose) { Text("关闭") }
                }
                val dateControls: @Composable () -> Unit = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = {
                            val chosen = LocalDate.parse(date)
                            android.app.DatePickerDialog(context, { _, y, m, d ->
                                date = LocalDate.of(y, m + 1, d).toString()
                            }, chosen.year, chosen.monthValue - 1, chosen.dayOfMonth).apply {
                                datePicker.maxDate = today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                            }.show()
                        }) { Text(date, maxLines = 1) }
                        TextButton(onClick = { date = today.minusDays(1).toString() }) { Text("昨天") }
                        TextButton(onClick = { date = today.minusDays(2).toString() }) { Text("前天") }
                    }
                }
                val leaderboardButton: @Composable () -> Unit = {
                    TextButton(onClick = { leaderboardDate = date }, enabled = !demo) { Text("每日步数", maxLines = 1) }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                    if (maxWidth < (296 * fontScale.coerceAtLeast(1f)).dp) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                            dateControls()
                            leaderboardButton()
                        }
                    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        dateControls()
                        Spacer(Modifier.weight(1f))
                        leaderboardButton()
                    }
                }
                val report = data
                when {
                    demo -> Text("登录后查看全员作业核对", Modifier.padding(top = 16.dp))
                    error.isNotEmpty() -> Column { ErrorLine(error); TextButton({ retry++ }) { Text("重试") } }
                    report == null -> Text("正在读取…", Modifier.padding(top = 16.dp))
                    else -> {
                        val rows = jsonRows(report.optJSONArray("rows"))
                        val columns = jsonRows(report.optJSONArray("columns"))
                        val totals = report.getJSONObject("totals")
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            Text("${rows.size} 人 · 应交 ${totals.optInt("expected")} 项", Modifier.padding(top = 8.dp), fontSize = 16.sp)
                            Text("合格 ${totals.optInt("passed")} · 待核 ${totals.optInt("pending")} · 不符合 ${totals.optInt("failed")} · 请假 ${totals.optInt("leave")}", Modifier.padding(vertical = 6.dp), fontSize = 14.sp)
                            Text("✓ 合格　✕ 错误　? 待确认 · 点击符号查看原作业", fontSize = 14.sp, color = CheckinPalette.Muted)
                            val reviewers = jsonRows(report.optJSONArray("reviewers")).joinToString("、") { it.getString("name") }
                            Text(if(reviewers.isNotBlank()) "人工确认：$reviewers" else "人工确认人员尚未设置", fontSize = 13.sp, color = CheckinPalette.Ink)
                            val checked = runCatching { Instant.parse(report.getString("checkedAt")).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm:ss")) }.getOrDefault("")
                            if (checked.isNotEmpty()) Text("截至 $checked（北京时间）", fontSize = 13.sp, color = CheckinPalette.Muted)
                            Spacer(Modifier.height(10.dp))
                            if (rows.isEmpty()) Text("该日暂无应交成员", fontSize = 14.sp)
                            else Column(Modifier.horizontalScroll(rememberScrollState()).background(CheckinPalette.Paper)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TeamCheckinCell("姓名", 92, bold = true)
                                    for (column in columns) TeamCheckinCell(column.getString("title"), 61, bold = true)
                                }
                                for (row in rows) {
                                    HorizontalDivider(color = CheckinPalette.Line)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TeamCheckinCell("${row.getString("studentNo")} ${row.getString("name")}", 92)
                                        val statuses = row.getJSONObject("statuses")
                                        for (column in columns) {
                                            val type = column.getString("type")
                                            val link = row.optJSONObject("evidence")?.optJSONObject(type)
                                            val status = link?.optString("displayStatus")?.takeIf { it.isNotBlank() } ?: statuses.optString(type)
                                            val (label, color) = when (status) {
                                                "passed" -> "✓" to Color(0xFF08762B)
                                                "failed" -> "✕" to Color(0xFFA12C2C)
                                                "leave" -> "请假" to OaPalette.Primary
                                                "not_due" -> "—" to CheckinPalette.Muted
                                                "missing" -> "未交" to CheckinPalette.Muted
                                                else -> "?" to Color(0xFFB27A00)
                                            }
                                            val stateLabel = if (status == "passed") "合格" else if(status == "failed") "错误" else if(label == "?") "待确认" else label
                                            val canOpen = link?.optString("submissionId")?.let { it.isNotBlank() && it != "null" } == true
                                            val spoken = "${row.getString("name")} ${Rules.types[type] ?: column.getString("title")} $stateLabel" + if(canOpen) "，查看原作业" else ""
                                            TeamCheckinCell(label, 61, color = color, bold = label.length == 1, spoken = spoken, size = if(label.length == 1)22 else 13,
                                                onClick = if(canOpen)({ selectedReview = JSONObject().put("memberId",row.getString("id")).put("date",date).put("type",type) })else null)

                                        }
                                    }
                                }
                            }
                            val amount = java.text.NumberFormat.getNumberInstance(Locale.CHINA).format(report.getLong("chargeCents") / 100.0)
                            Text("账本已记录应乐捐 ${amount} 元" + if (report.optBoolean("assessmentPending")) " · 最终金额待核" else "",
                                Modifier.padding(top = 12.dp), fontSize = 13.sp)
                            Text("来源：作业归档、请假与乐捐账本", Modifier.padding(top = 4.dp), fontSize = 13.sp, color = CheckinPalette.Muted)
                        }
                    }
                }
            }
        }
    }
    leaderboardDate?.let { DailyStepsLeaderboardDialog(api, it) { leaderboardDate = null } }
}

@Composable
private fun DailyStepsLeaderboardDialog(api: ArchiveApi, date: String, close: () -> Unit) {
    var image by remember(date) { mutableStateOf<ImageBitmap?>(null) }
    var status by remember(date) { mutableStateOf("") }
    var error by remember(date) { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(date, retry) {
        image = null
        status = ""
        error = ""
        try {
            val reply = api.call("/checkins/team/steps-leaderboard?date=$date")
            check(reply.getString("date") == date)
            when (reply.getString("status")) {
                "pending" -> status = "每日北京时间 22:00 生成"
                "missing" -> status = "该日步数榜暂未生成"
                "ready" -> image = withContext(Dispatchers.Default) {
                    val encoded = reply.getString("pngBase64")
                    check(encoded.length <= 2_796_204)
                    val bytes = Base64.decode(encoded, Base64.DEFAULT)
                    checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)).asImageBitmap()
                }
                else -> error("步数榜数据无效")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = friendly(e)
        }
    }
    SafeDialog(onClose = close) {
        Surface(Modifier.fillMaxSize(), color = CheckinPalette.Cream) {
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("每日步数榜", Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = close) { Text("关闭") }
                }
                val png = image
                when {
                    png != null -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        Image(png, "$date 的每日步数榜", Modifier.fillMaxWidth().aspectRatio(png.width.toFloat() / png.height))
                    }
                    error.isNotEmpty() -> { ErrorLine(error); TextButton({ retry++ }) { Text("重试") } }
                    status.isNotEmpty() -> { Text("$date · $status"); TextButton({ retry++ }) { Text("刷新") } }
                    else -> Text("正在读取…")
                }
            }
        }
    }
}

@Composable
private fun TeamCheckinCell(text: String, width: Int, color: Color = CheckinPalette.Ink, bold: Boolean = false, spoken: String = text, size: Int = 13, onClick: (() -> Unit)? = null) {
    Box(Modifier.width(width.dp).heightIn(min = 48.dp).then(if(onClick != null)Modifier.clickable(onClick=onClick)else Modifier).padding(horizontal = 5.dp)
        .semantics { contentDescription = spoken }, contentAlignment = Alignment.CenterStart) {
        Text(text, color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)
    }
}
