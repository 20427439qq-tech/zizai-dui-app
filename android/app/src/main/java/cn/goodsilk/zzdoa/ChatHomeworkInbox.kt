package cn.goodsilk.zzdoa

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.UUID

@Composable internal fun ChatHomeworkInbox(api:ArchiveApi,me:Member,groupId:String,compact:Boolean=false,alwaysVisible:Boolean=false,label:String?=null){
 if(groupId.isBlank())return
 var items by remember(groupId,me.id){mutableStateOf<List<JSONObject>>(emptyList())};var pending by remember(groupId,me.id){mutableIntStateOf(0)};var error by remember(groupId,me.id){mutableStateOf("")};var open by remember(groupId,me.id){mutableStateOf(false)};var revision by remember(groupId,me.id){mutableIntStateOf(0)};var selected by remember(groupId,me.id){mutableStateOf<String?>(null)};var assignment by remember(groupId,me.id){mutableStateOf<Assignment?>(null)}
 val active=foreground();val scope=rememberCoroutineScope()
 LaunchedEffect(active,revision,me.id){if(active)while(true){try{val r=api.call("/chat-homework");items=jsonRows(r.optJSONArray("items"));pending=r.optInt("pendingCount");error=""}catch(e:CancellationException){throw e}catch(e:ApiFailure){if(e.status==503)return@LaunchedEffect;error=friendly(e)}catch(e:Exception){error=friendly(e)};delay(if(error.isNotBlank())30000 else if(pending>0||open)4000 else 15000)}}
 if(alwaysVisible||pending>0||items.isNotEmpty()||error.isNotBlank())TextButton({open=true},modifier=if(compact)Modifier else Modifier.fillMaxWidth(),contentPadding=if(compact)PaddingValues(horizontal=10.dp)else ButtonDefaults.TextButtonContentPadding){Text(label?:if(compact){if(error.isNotBlank())"作业状态"else if(pending>0)"待核${pending}"else "作业记录"}else{if(error.isNotBlank())"群聊作业状态读取失败 · 重试"else if(pending>0)"${pending}份群聊作业待核 · 本人确认"else "群聊作业归档记录"},fontSize=14.sp,maxLines=1,softWrap=false)}
 assignment?.let{AssignmentDialog(it,api,false){assignment=null}}
 selected?.let{id->ChatHomeworkReview(api,me,id,onClose={selected=null;revision++},onView={sid->scope.launch{try{assignment=api.detail(sid)}catch(e:Exception){if(e is CancellationException)throw e;error=friendly(e)}}})}
 if(open)FullPage("我的群聊作业",{open=false}){
  LazyColumn(Modifier.fillMaxSize().background(CheckinPalette.Cream),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
   item{Text("仅处理本人在自在队全员群发送的作业文件。待核确认后，按群消息原始接收时间计算打卡。",fontSize=14.sp);ErrorLine(error);if(error.isNotBlank())TextButton({revision++}){Text("重新读取")}}
   if(items.isEmpty()&&error.isBlank())item{Text("暂无作业识别记录")}
   items(items,key={it.getString("attachmentId")}){j->Card(onClick={selected=j.getString("attachmentId")},colors=CardDefaults.cardColors(containerColor=CheckinPalette.Paper)){
    Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
     Text(when(j.optString("status")){"queued","running"->"正在识别…";"needs_confirmation"->"待本人确认";"archived"->"已归档 · "+Rules.types[j.optString("assignmentType")].orEmpty();else->"非作业文件"},fontSize=18.sp,color=CheckinPalette.Ink)
     Text("接收时间 "+Rules.displayTime(j.optString("receivedAt")),fontSize=13.sp)
     Text(j.optString("assignmentDate").takeUnless{it=="null"||it.isBlank()}?:"日期待确认",fontSize=14.sp)
     if(j.optString("status")=="needs_confirmation")Text(j.optString("reason"),fontSize=14.sp)
    }
   }}
  }
 }
}
@Composable private fun ChatHomeworkReview(api:ArchiveApi,me:Member,id:String,onClose:()->Unit,onView:(String)->Unit){
 var data by remember(id){mutableStateOf<JSONObject?>(null)};var error by remember(id){mutableStateOf("")};var type by remember(id){mutableStateOf("")};var date by remember(id){mutableStateOf("")};var busy by remember{mutableStateOf(false)};var revision by remember{mutableIntStateOf(0)};val scope=rememberCoroutineScope()
 LaunchedEffect(id,revision){try{val r=api.call("/chat-homework/$id");data=r;type=r.optString("assignmentType").takeUnless{it=="null"}.orEmpty();date=r.optString("assignmentDate").takeUnless{it=="null"||it.isBlank()}?:r.optString("receivedAt").let{runCatching{java.time.Instant.parse(it).atZone(Rules.zone).toLocalDate().toString()}.getOrDefault(Rules.today().toString())};error=""}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}
 fun send(action:String){if(busy)return;scope.launch{busy=true;error="";try{val j=data?:return@launch;val b=JSONObject().put("clientRequestId",UUID.randomUUID().toString()).put("action",action).put("revision",j.getInt("revision"));if(action=="confirm")b.put("type",type).put("date",date);api.call("/chat-homework/$id","POST",b);onClose()}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}}
 FullPage("作业确认",{if(!busy)onClose()}){
  LazyColumn(Modifier.fillMaxSize().background(CheckinPalette.Cream),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
   item{Text("归属：${me.name}",fontSize=21.sp,color=CheckinPalette.Ink);Text("归属固定为上传账号，图片中的姓名仅供核对。",fontSize=14.sp);ErrorLine(error);if(data==null)TextButton({revision++}){Text("重新读取")}}
   data?.let{j->
    val status=j.optString("status")
    item{Text("群消息接收："+Rules.displayTime(j.getString("receivedAt")),fontSize=14.sp);Text(j.optString("reason").takeUnless{it=="null"}.orEmpty(),fontSize=14.sp)}
    j.optJSONObject("source")?.let{a->item{ChatAttachmentCard(Asset(a.getString("id"),a.getString("name"),a.getString("mime"),a.getLong("bytes"),a.getString("sha256"),"original","archived",null,previewAvailable=true),api,mine=true)}}
    if(status in listOf("needs_confirmation","non_homework")){
     item{FilterMenu("作业类型",type,listOf("" to "请选择")+homeworkFileTypes(j.optJSONObject("source")?.optString("mime").orEmpty()).map{it to Rules.types[it].orEmpty()}){type=it}}
     item{DateButton("作业日期 · 请核对后确认",date){date=it};Text("未完整识别日期时，暂显示接收日供你选择，不会自动计入打卡。",fontSize=13.sp)}
     item{Button({send("confirm")},enabled=!busy&&type in homeworkFileTypes(j.optJSONObject("source")?.optString("mime").orEmpty()),modifier=Modifier.fillMaxWidth()){Text("确认归档")};OutlinedButton({send("ignore")},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("不是作业")};if(j.optInt("attempts")<3)TextButton({send("retry")},enabled=!busy){Text("重新识别")}}
    }else if(status=="archived")item{Text(Rules.types[j.optString("assignmentType")].orEmpty()+" · "+j.optString("assignmentDate"));Button({onView(j.getString("submissionId"))}){Text("查看")}}
    else item{Text("文件正在识别，请稍后重新打开。",fontSize=15.sp);TextButton({revision++}){Text("刷新")}}
    if(busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
    item{Text("识别文字",fontSize=21.sp,color=CheckinPalette.Ink);SelectionContainer{Text(j.optString("text").ifBlank{"文字尚未提取；自动识别失败时仍可本人确认归档。"},fontSize=16.sp)}}
   }
  }
 }
}
private fun homeworkFileTypes(mime:String)=when{
 mime.startsWith("image/")->listOf("work_plan","steps","scripture_copy")
 mime.startsWith("video/")->listOf("video_diary")
 mime.startsWith("audio/")->listOf("chant_audio")
 else->listOf("written_assignment","company_philosophy")
}
