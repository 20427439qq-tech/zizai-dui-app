package cn.goodsilk.zzdoa
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import java.io.File
@Composable internal fun HomeworkOriginal(asset:Asset,api:ArchiveApi,demo:Boolean,seekMillis:Long?=null){
 val scope=rememberCoroutineScope();var file by remember(asset.id){mutableStateOf<File?>(null)};var busy by remember(asset.id){mutableStateOf(false)};var error by remember(asset.id){mutableStateOf("")};var full by remember(asset.id){mutableStateOf(false)};var info by remember(asset.id){mutableStateOf(false)}
 var video by remember(asset.id){mutableStateOf<VideoView?>(null)};var audio by remember(asset.id){mutableStateOf<MediaPlayer?>(null)};var autoPlay by remember(asset.id){mutableStateOf(false)};var playing by remember(asset.id){mutableStateOf(false)};var position by remember(asset.id){mutableLongStateOf(0)};var duration by remember(asset.id){mutableLongStateOf(0)}
 suspend fun load(){if(file!=null||busy||demo)return;busy=true;error="";try{file=api.download(asset){_,_->}}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}
 val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->if(uri!=null)scope.launch{load();file?.let{f->try{withContext(Dispatchers.IO){api.context.contentResolver.openOutputStream(uri,"w")?.use{out->f.inputStream().use{it.copyTo(out)}}?:error("无法保存文件")}}catch(e:Exception){error=friendly(e)}}}}
 LaunchedEffect(asset.id){if(asset.mime.startsWith("image/")||asset.mime=="application/pdf")load()}
 LaunchedEffect(seekMillis){seekMillis?.let{load();video?.seekTo(it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt());video?.start();audio?.seekTo(it.toInt());audio?.start();playing=true}}
 val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
 DisposableEffect(asset.id,lifecycle){val observer=androidx.lifecycle.LifecycleEventObserver{_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP){video?.pause();audio?.pause();playing=false}};lifecycle.addObserver(observer);onDispose{lifecycle.removeObserver(observer);video?.stopPlayback();audio?.release();file?.delete()}}
 if(full)file?.let{MediaPreview(it,asset,{full=false},onSave={save.launch(asset.name)})}
 Surface(color=androidx.compose.ui.graphics.Color.White,shape=RoundedCornerShape(18.dp)){
 Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("原作业",fontSize=17.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold,color=CheckinPalette.Ink);TextButton({save.launch(asset.name)},enabled=!demo&&!busy){Text("保存",fontSize=14.sp)}}
  val local=file
  when{
   busy->Column(Modifier.fillMaxWidth().height(140.dp)){CircularProgressIndicator();Text("正在读取原作业…",fontSize=14.sp)}
   local!=null&&asset.mime.startsWith("image/")-> {val bitmap by produceState<android.graphics.Bitmap?>(null,local){value=withContext(Dispatchers.IO){val o=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeFile(local.path,o);var sample=1;while(o.outWidth/sample>1800||o.outHeight/sample>1800)sample*=2;BitmapFactory.decodeFile(local.path,BitmapFactory.Options().apply{inSampleSize=sample})}};bitmap?.let{Image(it.asImageBitmap(),"放大原作业",Modifier.fillMaxWidth().heightIn(max=180.dp).clickable{full=true})}?:Text("图片暂不能预览，请保存原件查看。",fontSize=14.sp)}
   local!=null&&asset.mime.startsWith("video/")-> {AndroidView(factory={c->VideoView(c).also{v->video=v;v.setVideoPath(local.path);v.setMediaController(android.widget.MediaController(c).apply{setAnchorView(v)});v.setOnPreparedListener{v.seekTo((seekMillis?:1).toInt());if(seekMillis!=null||autoPlay)v.start()};v.setOnErrorListener{_,_,_->error="设备暂不能播放此格式，可保存原件查看。";true}}},modifier=Modifier.fillMaxWidth().height(180.dp));TextButton({video?.pause();full=true}){Text("全屏查看")}}
   local!=null&&asset.mime.startsWith("audio/")-> {LaunchedEffect(local){try{audio=MediaPlayer().apply{setDataSource(local.path);prepare();duration=this.duration.toLong();if(seekMillis!=null){seekTo(seekMillis.toInt());start();playing=true};setOnCompletionListener{playing=false}}}catch(e:Exception){error="录音暂不能播放，可保存原件查看。"}};LaunchedEffect(playing){while(playing){position=audio?.currentPosition?.toLong()?:0;delay(500)}};Button({audio?.let{if(playing)it.pause()else it.start();playing=!playing}}){Text(if(playing)"暂停录音"else"播放录音")};if(duration>0)Slider(position.toFloat(),{position=it.toLong();audio?.seekTo(it.toInt())},valueRange=0f..duration.toFloat());Text("${position/1000} / ${duration/1000} 秒",fontSize=13.sp)}
   local!=null&&asset.mime=="application/pdf"->{val bitmap by produceState<android.graphics.Bitmap?>(null,local){value=withContext(Dispatchers.IO){runCatching{android.os.ParcelFileDescriptor.open(local,android.os.ParcelFileDescriptor.MODE_READ_ONLY).use{fd->android.graphics.pdf.PdfRenderer(fd).use{pdf->pdf.openPage(0).use{page->val scale=minOf(900f/page.width,1800f/page.height);android.graphics.Bitmap.createBitmap((page.width*scale).toInt().coerceAtLeast(1),(page.height*scale).toInt().coerceAtLeast(1),android.graphics.Bitmap.Config.ARGB_8888).also{it.eraseColor(android.graphics.Color.WHITE);page.render(it,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)}}}}}.getOrNull()}};bitmap?.let{Image(it.asImageBitmap(),"PDF 首页",Modifier.fillMaxWidth().heightIn(max=180.dp))};Text("保存文件可查看完整文档",fontSize=14.sp)}
   asset.mime.startsWith("video/")||asset.mime.startsWith("audio/")->TextButton({autoPlay=true;scope.launch{load()}},Modifier.fillMaxWidth().heightIn(min=140.dp),shape=RoundedCornerShape(12.dp),colors=ButtonDefaults.textButtonColors(contentColor=CheckinPalette.Ink,containerColor=CheckinPalette.Ink.copy(alpha=0.07f))){Text(if(asset.mime.startsWith("video/"))"▶ 播放视频"else"▶ 播放录音",fontSize=18.sp)}
   !asset.mime.startsWith("image/")->Text("文档原件 · 保存后使用文档应用打开",fontSize=15.sp)
  }
  if(error.isNotBlank()){ErrorLine(error);TextButton({scope.launch{load()}}){Text("重新读取原件")}}
  TextButton({info=!info}){Text(if(info)"收起文件信息"else"文件信息",fontSize=14.sp)}
  if(info){Text(asset.name,fontSize=14.sp);Text("${asset.bytes/1024} KB",fontSize=13.sp)}
 }
 }
}
