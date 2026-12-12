package cn.goodsilk.zzdoa

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

@Composable internal fun QuickHomeworkSubmit(api:ArchiveApi,me:Member,date:String,type:String,demo:Boolean,caps:Capabilities,onCaptureActive:(Boolean)->Unit,onClose:()->Unit,onSubmitted:(String)->Unit={onClose()}){
 val store=remember{DraftStore(api.context)};val scope=rememberCoroutineScope()
 var draft by remember{mutableStateOf<UploadDraft?>(null)};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf("")};var transfer by remember{mutableStateOf<MediaTransfer?>(null)}
 var submissionJob by remember{mutableStateOf<Job?>(null)}
 var elapsed by remember{mutableIntStateOf(0)}
 LaunchedEffect(busy,transfer?.stage){elapsed=0;while(busy){delay(1000);elapsed++}}
 var failedCapture by remember{mutableStateOf<File?>(null)}
 var gallery by remember{mutableStateOf(false)};var capture by remember{mutableStateOf<File?>(null)}
 LaunchedEffect(Unit){try{draft=recallAwareDraft(api,store,me.id,date,type);if(draft?.let{HomeworkUploads.active(api.context,it.id)}==true){android.widget.Toast.makeText(api.context,"这项作业正在后台上传，进度见通知栏",android.widget.Toast.LENGTH_LONG).show();onClose()}}catch(e:Exception){if(e is CancellationException)throw e;error=friendly(e)}}
 DisposableEffect(busy){onCaptureActive(busy);onDispose{onCaptureActive(false)}}
 fun stopWaiting(){submissionJob?.cancel();error="已停止等待，素材保留在本机。服务器可能仍在归档，再次提交会先核对状态。"}
 BackHandler {if(busy)stopWaiting()else if(!gallery)onClose()}
 suspend fun submit(){val d=draft?:return;check(!demo){"演示只保存草稿，不提交正式作业"};HomeworkUploads.enqueue(api.context,d);android.widget.Toast.makeText(api.context,"已加入后台上传，可切换页面或锁屏",android.widget.Toast.LENGTH_LONG).show();onClose()}

 fun startSubmission(work:suspend ()->Unit){
  if(busy)return
  busy=true;error="";transfer=null
  submissionJob=scope.launch{try{withTimeout(20*60*1000L){work()}}
   catch(e:TimeoutCancellationException){error="提交等待超时，素材仍保留。请再次提交以核对归档状态。"}
   catch(e:CancellationException){throw e}
   catch(e:Exception){error=friendly(e);draft=withContext(Dispatchers.IO){store.forTask(me.id,date,type)}}
   finally{try{draft=withContext(NonCancellable+Dispatchers.IO){store.forTask(me.id,date,type)}}finally{busy=false;transfer=null}}
  }
 }
 fun send(uris:List<Uri>,owned:File?=null){if(uris.isEmpty()||busy)return;startSubmission{try{for(uri in uris)draft=withContext(Dispatchers.IO){store.attach(me.id,date,type,uri)};owned?.delete();failedCapture=null;submit()}finally{failedCapture=owned?.takeIf{it.exists()}}}}
 val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){ok->val f=capture;capture=null;if(ok&&f!=null)send(listOf(FileProvider.getUriForFile(api.context,api.context.packageName+".files",f)),f)else f?.delete()}
 val documents=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){send(it)}
 if(gallery)MediaGallery(initialMime=if(type=="video_diary")"video/*"else "image/*",photosOnly=type!="video_diary",maxSelection=(20-(draft?.files?.size?:0)).coerceIn(1,20),confirmLabel="提交",onDismiss={gallery=false},onChosen={gallery=false;send(it)})
 if(!gallery)AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text(Rules.types[type].orEmpty())},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
  Text("${me.name} · $date")
  if(!busy)homeworkUploadOptions(type).forEach{label->OutlinedButton({try{when(label){
   "拍照"->{val f=File(api.context.filesDir,"captures/${UUID.randomUUID()}.jpg").apply{parentFile?.mkdirs()};capture=f;camera.launch(FileProvider.getUriForFile(api.context,api.context.packageName+".files",f))}
   "照片上传","视频上传"->gallery=true
   "音频上传"->documents.launch(arrayOf("audio/*"))
   "文档上传"->documents.launch(arrayOf("application/msword","application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
  }}catch(e:Exception){error="无法打开上传入口：${friendly(e)}"}},Modifier.fillMaxWidth()){Text(label)}}
  if(busy){Text(when(transfer?.stage){TransferStage.Archiving->"正在确认服务器归档";null->"正在准备提交";else->transfer!!.stage.label});if(elapsed>=15)Text("此步骤已等待${elapsed}秒，素材已保留在本机。",style=MaterialTheme.typography.bodySmall);transfer?.let{t->draft?.files?.find{it.id==t.fileId}?.let{PendingMediaCard(it,t)}}?:CircularProgressIndicator(Modifier.size(28.dp))}
  if(!busy&&draft?.files?.isNotEmpty()==true){Text("本机有${draft!!.files.size}份素材，尚未确认全部提交。");Button({startSubmission{submit()}},Modifier.fillMaxWidth()){Text("提交")}}
  failedCapture?.let{f->Text("照片仍保存在本机，请重试保存。");OutlinedButton({send(listOf(FileProvider.getUriForFile(api.context,api.context.packageName+".files",f)),f)},enabled=!busy){Text("重试保存照片")}}
  ErrorLine(error)
 }},confirmButton={},dismissButton={TextButton({if(busy)stopWaiting()else onClose()}){Text(if(busy)"停止等待"else "取消")}})
}
