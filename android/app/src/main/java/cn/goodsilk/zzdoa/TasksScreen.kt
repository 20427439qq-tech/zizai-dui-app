package cn.goodsilk.zzdoa

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File
import java.time.LocalDate
import java.util.UUID

@Composable fun TasksScreen(api:ArchiveApi,me:Member,catalog:Catalog,demo:Boolean,caps:Capabilities,onLedger:()->Unit,onCaptureActive:(Boolean)->Unit){
 val store=remember{DraftStore(api.context)}
 var date by rememberSaveable{mutableStateOf(catalog.today.toString())};var task by rememberSaveable{mutableStateOf<String?>(null)};var revision by remember{mutableIntStateOf(0)}
 var drafts by remember{mutableStateOf<List<UploadDraft>>(emptyList())};var error by remember{mutableStateOf("")}
 LaunchedEffect(revision){try{drafts=withContext(Dispatchers.IO){store.list(me.id)};error=""}catch(e:CancellationException){throw e}catch(e:Exception){error="本地草稿读取失败：${friendly(e)}"}}
 var checkins by remember{mutableStateOf<org.json.JSONObject?>(null)};var checkError by remember{mutableStateOf("")}
 var showWeRun by rememberSaveable{mutableStateOf(false)}
 LaunchedEffect(date,revision,caps.tasks){checkins=null;checkError="";if(!demo&&caps.tasks)try{checkins=api.call("/checkins?date=$date")}catch(e:CancellationException){throw e}catch(e:Exception){checkError=friendly(e)}}
 if(showWeRun){WeRunScreen(api,me,demo,onBack={showWeRun=false},onScreenshot={showWeRun=false;task="steps"});return}
 if(task!=null){TaskEditor(api,me,date,task!!,store,demo,caps,onBack={revision++;task=null},onCaptureActive=onCaptureActive);return}
 val day=runCatching{LocalDate.parse(date)}.getOrDefault(catalog.today)
 LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
  item{Notice(if(demo)"合成演示 · 选中的文件仅保存本机，不会登记正式打卡。" else if(caps.upload)"作业以服务器归档时间为准；22点自动查漏，每人每项乐捐1000元。"else "正式任务与上传服务待接入，可先准备本机草稿。",demo)}
  item{PageCard("今日作业安排"){
   DateButton("作业归属日期",date){date=it}
   Text("${Rules.scheduled(day).size} 项安排 · 当日 22:00 截止",fontSize=21.sp,color=OaPalette.Primary)
   Text("北京时间 · 周三、周六各一篇笔头作业，周日迭代企业哲学",fontSize=13.sp,color=OaPalette.TextSub)
   Text(if(demo||!caps.tasks)"下方为规则安排，自动查漏以服务器实际启用状态为准。"else if(checkins==null)"提交状态待读取"else "来源：服务器归档提交时间 · ${if(checkins!!.getJSONObject("automation").optBoolean("enabled"))"该日已启用自动查漏"else "该日未启用自动查漏"}",fontSize=14.sp,color=OaPalette.TextSub)
   TextButton({revision++}){Text("刷新提交状态")}
   if(checkError.isNotBlank())ErrorLine(checkError)
  }}
  if(error.isNotBlank())item{ErrorLine(error)}
  item{OutlinedButton({showWeRun=true},Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("微信运动验证 · 截图打卡保留")}}
  items(Rules.scheduled(day),key={it}){type->
   Card(onClick={task=type},shape=RoundedCornerShape(14.dp),colors=CardDefaults.cardColors(containerColor=Color.White),modifier=Modifier.fillMaxWidth()){
    Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){Text(catalog.types[type]?:Rules.types[type].orEmpty(),fontSize=18.sp,color=OaPalette.Primary);Text(Rules.hint(type),fontSize=14.sp);val server=jsonRows(checkins?.optJSONArray("items")).find{it.optString("type")==type};server?.let{Text(when(it.optString("status")){"on_time"->"已按时提交";"late"->"已逾期补交 · 乐捐仍保留";"pending"->"微信作业已归档 · 等待考核核对";else->"尚未提交"},fontSize=16.sp,color=OaPalette.Primary)};val local=drafts.find{it.date==date&&it.type==type};Text(if(local?.archivedSubmissionId!=null)"${local.files.size} 份附件已确认归档"else if(local!=null)"${local.files.size} 份本地草稿 · 尚未正式提交"else if(caps.upload)"已交记录请在档案中查询"else "提交状态待接入",color=OaPalette.TextSub,fontSize=13.sp);Text("准备作业 →",color=OaPalette.Primary)}
   }
  }
  item{OutlinedButton(onLedger,Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("我的乐捐与规则")}}
 }
}

@Composable fun TaskEditor(api:ArchiveApi,me:Member,date:String,type:String,store:DraftStore,demo:Boolean,caps:Capabilities,onBack:()->Unit,onCaptureActive:(Boolean)->Unit){
 val context=LocalContext.current;val scope=rememberCoroutineScope()
 var failedCapture by remember{mutableStateOf<File?>(null)}
 var gallery by remember{mutableStateOf(false)};var transfer by remember{mutableStateOf<MediaTransfer?>(null)}
 var draft by remember{mutableStateOf<UploadDraft?>(null)};var busy by remember{mutableStateOf(false)};var message by remember{mutableStateOf("")};var error by remember{mutableStateOf("")};var confirmDiscard by remember{mutableStateOf(false)}
 var backgroundActive by remember{mutableStateOf(false)}
 LaunchedEffect(me.id,date,type){while(true){val current=withContext(Dispatchers.IO){store.forTask(me.id,date,type)};val row=current?.let{HomeworkUploads.state(context,it.id)};backgroundActive=current?.let{HomeworkUploads.active(context,it.id)}==true;if(current!=null)draft=current;if(row!=null)message=row.optString("stage");delay(1000)}}
 var capture by remember{mutableStateOf<File?>(null)};var recorder by remember{mutableStateOf<MediaRecorder?>(null)};var recording by remember{mutableStateOf(false)};var seconds by remember{mutableIntStateOf(0)}
 fun attach(uri:Uri,owned:File?=null){scope.launch{var saved=false;busy=true;error="";message="正在保存本地草稿…";try{draft=withContext(Dispatchers.IO){store.attach(me.id,date,type,uri)};saved=true;failedCapture=null;message="本地草稿已保存，尚未正式提交。"}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e);failedCapture=owned;message=if(owned!=null)"拍摄或录音原件仍保存在本机，可重试保存素材。"else ""}finally{busy=false;if(saved)owned?.delete()}}}
 fun finishRecording(){val r=recorder?:return;recorder=null;recording=false;val file=capture;capture=null;try{r.stop();r.release();if(file!=null)attach(FileProvider.getUriForFile(context,context.packageName+".files",file),file)}catch(e:Exception){r.release();file?.delete();error="录音未完整保存，请重新录制。"}}
 fun beginRecording(){try{val file=File(context.filesDir,"captures/"+UUID.randomUUID()+".m4a").apply{parentFile?.mkdirs()};capture=file;val r=if(Build.VERSION.SDK_INT>=31)MediaRecorder(context)else @Suppress("DEPRECATION") MediaRecorder();recorder=r;r.setAudioSource(MediaRecorder.AudioSource.MIC);r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);r.setAudioEncodingBitRate(96000);r.setAudioSamplingRate(44100);r.setOutputFile(file.path);r.prepare();r.start();recorder=r;recording=true;seconds=0;error=""}catch(e:Exception){recorder?.release();recorder=null;capture?.delete();capture=null;error="无法开始录音，请检查麦克风权限。"}}
 val mic=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){if(it)beginRecording()else error="未授予麦克风权限，可改为选择已有录音文件。"}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris->if(uris.isNotEmpty())scope.launch{busy=true;error="";try{withContext(Dispatchers.IO){uris.forEach{draft=store.attach(me.id,date,type,it)}};message="已保存 ${uris.size} 份本地草稿，尚未正式提交。"}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e);draft=recallAwareDraft(api,store,me.id,date,type)}finally{busy=false}}}
 if(gallery)MediaGallery(initialMime=if(type=="video_diary")"video/*"else "image/*",photosOnly=type!="video_diary",maxSelection=(20-(draft?.files?.size?:0)).coerceAtLeast(1),confirmLabel="添加",onDismiss={gallery=false},onChosen={uris->gallery=false;scope.launch{busy=true;error="";try{withContext(Dispatchers.IO){uris.forEach{draft=store.attach(me.id,date,type,it)}};message="已保存 ${uris.size} 份本地草稿，尚未正式提交。"}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e);draft=withContext(Dispatchers.IO){store.forTask(me.id,date,type)}}finally{busy=false}}})
 val photo=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){ok->val file=capture;capture=null;if(ok&&file!=null)attach(FileProvider.getUriForFile(context,context.packageName+".files",file),file)else file?.delete()}
 val video=rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()){ok->val file=capture;capture=null;if(ok&&file!=null)attach(FileProvider.getUriForFile(context,context.packageName+".files",file),file)else file?.delete()}
 fun launchCamera(isVideo:Boolean){try{val file=File(context.filesDir,"captures/"+UUID.randomUUID()+if(isVideo)".mp4"else ".jpg").apply{parentFile?.mkdirs()};capture=file;val uri=FileProvider.getUriForFile(context,context.packageName+".files",file);if(isVideo)video.launch(uri)else photo.launch(uri)}catch(e:Exception){capture?.delete();capture=null;error="此设备没有可用拍摄应用，可选择已有文件。"}}
 LaunchedEffect(Unit){try{draft=withContext(Dispatchers.IO){store.forTask(me.id,date,type)}}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}
 DisposableEffect(recording,busy){onCaptureActive(recording||busy);onDispose{onCaptureActive(false)}}
 LaunchedEffect(recording){while(recording){delay(1000);seconds++}}
 BackHandler { if(recording)finishRecording()else if(!busy)onBack() }
 val owner=androidx.lifecycle.compose.LocalLifecycleOwner.current
 DisposableEffect(owner){val observer=androidx.lifecycle.LifecycleEventObserver{_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP&&recording)finishRecording()};owner.lifecycle.addObserver(observer);onDispose{owner.lifecycle.removeObserver(observer);recorder?.run{runCatching{stop()};release()};if(recording)capture?.delete()}}
 if(confirmDiscard)AlertDialog(onDismissRequest={confirmDiscard=false},title={Text("清除本地草稿？")},text={Text("仅清除本机这项作业的附件，不影响网站已归档资料。")},confirmButton={TextButton({confirmDiscard=false;scope.launch{try{withContext(Dispatchers.IO){draft?.let(store::discard)};draft=null;message="本地草稿已清除"}catch(e:Exception){error=friendly(e)}}}){Text("清除")}},dismissButton={TextButton({confirmDiscard=false}){Text("取消")}})
 LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
  item{TextButton(onBack,enabled=!recording&&!busy){Text("返回打卡")}}
  item{PageCard(Rules.types[type].orEmpty()){Text("作业日期 $date · 当日 22:00 截止");Text(Rules.hint(type),color=OaPalette.TextSub);Text("成员 ${me.name} · ${me.studentNo}",fontSize=13.sp)}}
  item{Notice(if(demo)"演示模式：材料只保存在本机，不上传服务器。"else if(caps.upload)"提交后由服务器保存至私有 OSS，全部附件校验通过才显示已归档。"else "当前上传待接通。选文件、拍照或录音可保存草稿，不能提前标为已交。",true)}
  item{PageCard("准备附件"){
   homeworkUploadOptions(type).forEach{label->OutlinedButton({when(label){
    "拍照"->launchCamera(false)
    "照片上传","视频上传"->gallery=true
    "音频上传"->picker.launch(arrayOf("audio/*"))
    "文档上传"->picker.launch(arrayOf("application/msword","application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
   }},Modifier.fillMaxWidth(),enabled=!busy&&!recording&&!backgroundActive&&(draft?.files?.size?:0)<20){Text(label)}}
   failedCapture?.let{file->OutlinedButton({attach(FileProvider.getUriForFile(context,context.packageName+".files",file),file)},Modifier.fillMaxWidth(),enabled=!busy&&!recording&&!backgroundActive){Text("重试保存素材")}}
   Text("单份最多512 MiB，每项最多20份。原始文件名保留，不从文件名推断身份。",fontSize=13.sp,color=OaPalette.TextSub)
  }}
  items(draft?.files.orEmpty(),key={it.id}){f->PageCard(f.name){Text("${Rules.bytes(f.bytes)} · ${if(draft?.archivedSubmissionId!=null)"已归档的本机副本"else "本地草稿"}");Text(if(draft?.archivedSubmissionId!=null)"服务端已确认归档，可在网站与档案中查询下载。"else "图片、视频在手机压缩后上传，压缩版归档到 OSS 并直接同步全员群。",fontSize=13.sp,color=OaPalette.TextSub)}}
  transfer?.let{t->draft?.files?.find{it.id==t.fileId}?.let{source->item{PendingMediaCard(source,t)}}}
  item{ErrorLine(error);if(message.isNotBlank())Text(message,color=OaPalette.Primary);if(busy&&transfer==null)CircularProgressIndicator(Modifier.size(28.dp))}
  item{Button(onClick={scope.launch{busy=true;error="";try{val d=draft?:return@launch;if(demo)throw ApiFailure(501,"DEMO_DRAFT_ONLY","演示草稿只在本机保存，不生成正式打卡。");HomeworkUploads.enqueue(context,d);message="已加入后台上传，可切换页面或锁屏。上传进度见通知栏。"}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false;transfer=null}}},enabled=draft?.files?.isNotEmpty()==true&&!busy&&!recording&&!backgroundActive,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("检查并提交作业")}}
  if(draft!=null)item{TextButton({confirmDiscard=true},enabled=!busy&&!recording&&!backgroundActive){Text("清除这项本地草稿")}}
 }
}
