package cn.goodsilk.zzdoa

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

@Composable internal fun DailyNotesScreen(api:ArchiveApi,me:Member,date:String,demo:Boolean,caps:Capabilities,onCaptureActive:(Boolean)->Unit,onClose:()->Unit) {
 val scope=rememberCoroutineScope();val local=remember(me.id,date){DailyNoteStore(api.context,me.id,date)}
 var note by remember(me.id,date){mutableStateOf(DailyNote())}
 var revision by remember{mutableIntStateOf(0)};var sequence by remember{mutableLongStateOf(System.currentTimeMillis())}
 var dirty by remember{mutableStateOf(false)};var loaded by remember{mutableStateOf(false)}
 var busy by remember{mutableStateOf(false)};var saving by remember{mutableStateOf(false)}
 var autoFailed by remember{mutableStateOf(false)};var editable by remember{mutableStateOf(true)}
 var status by remember{mutableStateOf("正在读取记录…")};var error by remember{mutableStateOf("")}
 var conflict by remember{mutableStateOf<JSONObject?>(null)};var overrideCloud by remember{mutableStateOf(false)}
 var preview by remember{mutableStateOf(false)};var privateNotes by remember{mutableStateOf(false)}
 var yesterdayStep by remember{mutableStateOf("")}
 fun envelope()=DailyNoteDraft(note,revision,dirty,++sequence)
 suspend fun persist(){val value=envelope();withContext(Dispatchers.IO){local.save(value)}}
 fun change(value:DailyNote) {
  if(value.validationError()!=null){error=value.validationError().orEmpty();return}
  note=value;dirty=true;autoFailed=false;error="";status="已保留本机草稿，等待云端保存"
  val valueToSave=envelope()
  scope.launch{try{withContext(Dispatchers.IO){local.save(valueToSave)}}catch(e:Exception){if(e is CancellationException)throw e;error="本机保存失败，请保留当前页面：${friendly(e)}"}}
 }
 suspend fun saveCloud():Boolean {
  if(saving||conflict!=null)return false
  saving=true
  try{persist()}catch(e:Exception){saving=false;throw e}
  if(demo){status="演示记录仅保存在本机";autoFailed=true;saving=false;return false}
  if(!dirty){saving=false;return true}
  val snapshot=note;val expected=revision;saving=true
  return try {
   check(api.member?.id==me.id){"登录账号已变化，请返回重新登录"}
   val r=api.call("/daily-notes?date=$date","PUT",JSONObject().put("revision",expected).put("content",snapshot.json()))
   revision=r.getInt("revision");editable=r.getJSONObject("clock").getString("localDate")==date
   dirty=note!=snapshot;persist();status=if(dirty)"本机有新编辑，等待继续保存"else "已保存私人草稿 · 尚未提交打卡";error="";autoFailed=false;true
  }catch(e:CancellationException){throw e}catch(e:Exception){
   autoFailed=true
   if(e is ApiFailure&&e.code=="DAILY_NOTE_CONFLICT"){
    conflict=try{api.call("/daily-notes?date=$date")}catch(_:Exception){null}
    error="云端已有更新，本机内容保留。请对照后选择保存版本。"
   }else error="本机内容保留，云端未确认保存：${friendly(e)}"
   status="仅本机草稿 · 未提交打卡";false
  }finally{saving=false}
 }
 fun close(){if(!busy)scope.launch{try{persist();onClose()}catch(e:Exception){error="保存失败：${friendly(e)}"}}}
 BackHandler(enabled=true){close()}
 DisposableEffect(busy){onCaptureActive(busy);onDispose{onCaptureActive(false)}}
 LaunchedEffect(me.id,date){
  try{withContext(Dispatchers.IO){local.load()}?.let{note=it.note;revision=it.revision;dirty=it.dirty;sequence=maxOf(sequence,it.sequence)}}catch(e:Exception){error="本机记录读取失败：${friendly(e)}";autoFailed=true;loaded=true;return@LaunchedEffect}
  try {
   if(!demo){
    val r=api.call("/daily-notes?date=$date");val cloud=r.optJSONObject("content")?.let(DailyNote::parse)
    editable=r.getJSONObject("clock").getString("localDate")==date
    when{
     dirty&&cloud==note->{revision=r.getInt("revision");dirty=false}
     dirty&&revision!=r.getInt("revision")->conflict=r
     !dirty->{note=cloud?:DailyNote();revision=r.getInt("revision")}
    }
    if(conflict==null)persist()
    status=if(dirty)"本机有草稿，等待保存"else "私人草稿 · 正式提交后才计入打卡"
    try{val previous=api.call("/daily-notes?date=${LocalDate.parse(date).minusDays(1)}");yesterdayStep=previous.optJSONObject("content")?.optString("nextStep").orEmpty()}catch(_:Exception){}
   }else status="演示记录仅保存在本机"
  }catch(e:CancellationException){throw e}catch(e:Exception){autoFailed=true;status="仅本机草稿 · 云端读取失败";error=friendly(e)}
  loaded=true
 }
 LaunchedEffect(note,loaded,dirty,saving,autoFailed,conflict,busy){
  if(loaded&&dirty&&!saving&&!busy&&!autoFailed&&conflict==null&&!demo&&editable){delay(1500);scope.launch{saveCloud()}}
 }
 suspend fun queueSnapshot() {
  if(busy||saving)return
  busy=true;error=""
  try {
   check(!demo&&caps.upload){"请登录并接通正式上传后提交"}
   check(note.validationError()==null&&note.hasSubmissionContent()){note.validationError()?:"请先填写今天的重点或总结"}
   check(saveCloud()){error.ifBlank{"请先保存草稿并处理云端冲突"}}
   val current=api.me();check(current.id==me.id){"登录账号已变化，请返回重新登录"}
   val checkins=api.call("/checkins?steps=screenshot");check(checkins.getString("date")==date){"作业日期已变化，请返回打卡刷新后再提交"}
   val row=jsonRows(checkins.optJSONArray("items")).firstOrNull{it.optString("type")=="work_plan"}
   val submittedId=row?.optString("submissionId")?.takeUnless{it.isBlank()||it=="null"}
   check(submittedId==null||row?.optJSONObject("verification")?.optString("status")=="failed"){"工作计划已提交，请先返回打卡查看；需要更换时先撤回原作业"}
   val store=DraftStore(api.context);val existing=recallAwareDraft(api,store,me.id,date,"work_plan")
   val id=UUID.nameUUIDFromBytes((me.id+"|"+date+"|"+note.snapshotText(date,current.name,current.studentNo)).toByteArray(Charsets.UTF_8)).toString()
   check(existing==null||existing.id==id){"「上传」中已有另一份工作计划素材，请先处理该素材，再提交日日新"}
   check(existing==null||!HomeworkUploads.active(api.context,existing.id)){"这份记录正在后台上传，请返回打卡查看进度"}
   val saved=if(existing!=null)existing else withContext(Dispatchers.IO){
    val pages=dailyNoteImages(api.context,note,date,current)
    try{store.noteSnapshot(me.id,date,id,pages)}finally{pages.firstOrNull()?.parentFile?.deleteRecursively()}
   }
   HomeworkUploads.enqueue(api.context,saved)
   Toast.makeText(api.context,"已加入后台上传，归档并核验后更新打卡状态",Toast.LENGTH_LONG).show()
   onClose()
  }catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e);preview=false}finally{busy=false}
 }
 if(overrideCloud)AlertDialog(onDismissRequest={overrideCloud=false},title={Text("按本机内容保存到云端？")},text={Text("将以当前本机内容更新云端记录。原作业和打卡提交不变。请先对照并完成合并。")},confirmButton={TextButton({
  val remote=conflict?:return@TextButton;revision=remote.getInt("revision");conflict=null;overrideCloud=false;dirty=true;autoFailed=true
  scope.launch{saveCloud()}
 }){Text("确认保存本机版本")}},dismissButton={TextButton({overrideCloud=false}){Text("返回对照")}})
 SafeDialog(onClose={close()}){
  Surface(Modifier.fillMaxSize(),color=CheckinPalette.Cream){Column(Modifier.fillMaxSize()){
   Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
    TextButton({close()},enabled=!busy){Text("返回打卡")};Text("日日新",Modifier.weight(1f),fontSize=23.sp,color=CheckinPalette.Ink)
    TextButton({scope.launch{try{saveCloud()}catch(e:Exception){error=friendly(e)}}},enabled=loaded&&!busy&&!saving&&editable&&conflict==null){Text(if(saving)"保存中…"else "保存草稿")}
   }
   Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
    Text("记今日所得，迈明日一步。",fontSize=15.sp,color=CheckinPalette.Muted)
    Text("${me.name} · $date",fontSize=15.sp,color=CheckinPalette.Ink)
    Text(status,fontSize=14.sp,color=CheckinPalette.Muted)
    if(!editable)Text("当前已不是这份记录的作业日期，仅供查看。请返回打卡进入今天。",fontSize=14.sp,color=MaterialTheme.colorScheme.error)
    if(!loaded)LinearProgressIndicator(Modifier.fillMaxWidth())
    conflict?.let{remote->
     PageCard("云端有另一份更新"){
      Text("本机稿已保留。请对照下方云端内容，返回本机字段合并，再选择保存。",fontSize=14.sp)
      SelectionContainer{Text(remote.optJSONObject("content")?.let(DailyNote::parse)?.let{it.snapshotText(date,me.name,me.studentNo)+"\n私人随手记：\n"+it.notes}.orEmpty(),fontSize=14.sp)}
      OutlinedButton({overrideCloud=true},enabled=!busy&&!saving){Text("合并完成，保存本机版本")}
      TextButton({remote.optJSONObject("content")?.let{note=DailyNote.parse(it)};revision=remote.getInt("revision");dirty=false;conflict=null;autoFailed=false;scope.launch{persist()};status="已采用云端草稿"}){Text("放弃本机编辑，采用云端内容")}
     }
    }
    if(yesterdayStep.isNotBlank())PageCard("昨天留下的第一步"){
     Text(yesterdayStep,fontSize=15.sp)
     TextButton({val p=note.priorities.toMutableList();while(p.size<3)p.add(DailyPriority());val index=p.indexOfFirst{it.what.isBlank()};if(index>=0){p[index]=p[index].copy(what=yesterdayStep);change(note.copy(priorities=p))}else error="今天的三件重点已填满，请自行调整后再带入"},enabled=loaded&&editable&&!busy){Text("带入今日重点")}
    }
    PageCard("今日重点"){
     Text("选1—3件重要的事，不必凑满。",fontSize=14.sp,color=CheckinPalette.Muted)
     val priorities=note.priorities+List((3-note.priorities.size).coerceAtLeast(0)){DailyPriority()}
     priorities.forEachIndexed{i,p->
      OutlinedTextField(p.what,{v->change(note.copy(priorities=priorities.mapIndexed{j,x->if(i==j)x.copy(what=v)else x}))},label={Text("重点 ${i+1}")},modifier=Modifier.fillMaxWidth(),enabled=loaded&&editable&&!busy,supportingText={Text("${p.what.length}/300")})
      OutlinedTextField(p.why,{v->change(note.copy(priorities=priorities.mapIndexed{j,x->if(i==j)x.copy(why=v)else x}))},label={Text("为什么做这件事 ${i+1}")},modifier=Modifier.fillMaxWidth(),enabled=loaded&&editable&&!busy)
      Row(verticalAlignment=Alignment.CenterVertically){Checkbox(p.done,{v->change(note.copy(priorities=priorities.mapIndexed{j,x->if(i==j)x.copy(done=v)else x}))},enabled=loaded&&editable&&!busy);Text("本人记录：已完成",fontSize=14.sp)}
     }
    }
    PageCard("今日总结"){
     OutlinedTextField(note.result,{change(note.copy(result=it))},label={Text("做成了什么、哪些没完成")},minLines=3,modifier=Modifier.fillMaxWidth(),enabled=loaded&&editable&&!busy,supportingText={Text("${note.result.length}/2000")})
     OutlinedTextField(note.learning,{change(note.copy(learning=it))},label={Text("新发现、卡点或不再尝试的办法")},minLines=2,modifier=Modifier.fillMaxWidth(),enabled=loaded&&editable&&!busy,supportingText={Text("${note.learning.length}/2000")})
    }
    PageCard("明天第一步"){
     OutlinedTextField(note.nextStep,{change(note.copy(nextStep=it))},label={Text("一件能直接开始的小事")},minLines=2,modifier=Modifier.fillMaxWidth(),enabled=loaded&&editable&&!busy,supportingText={Text("${note.nextStep.length}/500")})
    }
    TextButton({privateNotes=!privateNotes}){Text(if(privateNotes)"收起私人随手记"else "展开私人随手记")}
    if(privateNotes)OutlinedTextField(note.notes,{change(note.copy(notes=it))},label={Text("仅本人可见，不进入打卡图片和群聊")},minLines=3,modifier=Modifier.fillMaxWidth(),enabled=loaded&&editable&&!busy,supportingText={Text("${note.notes.length}/2000")})
    ErrorLine(error)
    Text("保存草稿不算打卡。正式提交后按工作计划归档、核验日期并同步全员群，沿用原截止时间。",fontSize=14.sp,color=CheckinPalette.Muted)
    Spacer(Modifier.height(12.dp))
   }
   Button({preview=true},enabled=loaded&&editable&&!busy&&!saving&&conflict==null&&note.hasSubmissionContent()&&!demo,modifier=Modifier.fillMaxWidth().padding(16.dp).heightIn(min=48.dp)){Text("预览并提交")}
  }}
 }
 if(preview)SafeDialog(onClose={if(!busy)preview=false}){
  Surface(Modifier.fillMaxSize(),color=CheckinPalette.Paper){Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
   Text("提交预览",fontSize=23.sp,color=CheckinPalette.Ink)
   Text("以下内容生成记录页，归入今天的工作计划并同步全员群。私人随手记不包含在内。",fontSize=14.sp)
   Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())){SelectionContainer{Text(note.snapshotText(date,me.name,me.studentNo),fontSize=16.sp,lineHeight=26.sp)}}
   if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
   Button({scope.launch{queueSnapshot()}},enabled=!busy&&!saving,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(busy)"正在准备提交…"else "确认提交")}
   TextButton({preview=false},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("返回修改")}
  }}
 }
}
