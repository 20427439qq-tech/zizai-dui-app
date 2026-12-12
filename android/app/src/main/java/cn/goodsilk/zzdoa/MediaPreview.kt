package cn.goodsilk.zzdoa
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.media.MediaPlayer
import android.widget.VideoView
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import java.io.File

internal suspend fun decodeArchivedImage(file: File, maxSide: Int = 2048): Bitmap? = withContext(Dispatchers.IO) {
 if (Build.VERSION.SDK_INT >= 28) {
  ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
   val side = maxOf(info.size.width, info.size.height)
   if (side > maxSide) decoder.setTargetSampleSize((side + maxSide - 1) / maxSide)
  }
 } else {
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeFile(file.path, bounds)
  var sample = 1
  while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
  BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
 }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable fun MediaPreview(file:File,asset:Asset,onClose:()->Unit,onSave:(()->Unit)?=null){
 var video by remember{mutableStateOf<VideoView?>(null)};var player by remember{mutableStateOf<MediaPlayer?>(null)};var error by remember{mutableStateOf("")};var playing by remember{mutableStateOf(false)}
 val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
 DisposableEffect(file,lifecycle){
  val observer=androidx.lifecycle.LifecycleEventObserver{_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP){video?.pause();player?.pause();playing=false}}
  lifecycle.addObserver(observer)
  onDispose{lifecycle.removeObserver(observer);video?.stopPlayback();player?.release()}
 }
 SafeDialog(onClose=onClose){
  Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(16.dp)){
   Column(Modifier.fillMaxWidth().padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
    Text(asset.name,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
    Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState())){
    when {
     asset.mime.startsWith("image/")-> {
      var failed by remember(file) { mutableStateOf(false) }
      val bitmap by produceState<Bitmap?>(null, file) {
       try { value = decodeArchivedImage(file); failed = value == null }
       catch (e: CancellationException) { throw e }
       catch (_: Exception) { failed = true }
      }
      val picture = bitmap
      when {
       picture != null -> BoxWithConstraints(Modifier.fillMaxWidth().height(400.dp).clipToBounds()) {
        var scale by remember(file) { mutableFloatStateOf(1f) }
        var pan by remember(file) { mutableStateOf(Offset.Zero) }
        val density = LocalDensity.current
        val width = with(density) { maxWidth.toPx() }
        val height = with(density) { maxHeight.toPx() }
        val zoom = rememberTransformableState { change, delta, _ ->
         scale = (scale * change).coerceIn(1f, 5f)
         val maxX = width * (scale - 1) / 2
         val maxY = height * (scale - 1) / 2
         pan = Offset((pan.x + delta.x).coerceIn(-maxX, maxX), (pan.y + delta.y).coerceIn(-maxY, maxY))
        }
        Box(Modifier.fillMaxSize().pointerInput(file) {
         detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f; pan = Offset.Zero })
        }.transformable(zoom, canPan = { scale > 1f })) {
         Image(picture.asImageBitmap(), asset.name, Modifier.fillMaxSize().graphicsLayer {
          scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y
         })
        }
       }
       failed -> Text("图片暂不可预览，可保存归档文件查看。")
       else -> CircularProgressIndicator()
      }
     }
     asset.mime.startsWith("video/")->AndroidView(factory={context->VideoView(context).also{view->video=view;view.setVideoPath(file.path);view.setMediaController(android.widget.MediaController(context).apply{setAnchorView(view)});view.setOnErrorListener{_,_,_->error="设备暂不能播放此格式，请下载归档文件查看。";true};view.setOnPreparedListener{view.start()}}},modifier=Modifier.fillMaxWidth().height(280.dp))
     asset.mime.startsWith("audio/")-> {
      LaunchedEffect(file){try{val audio=MediaPlayer();player=audio;audio.setDataSource(file.path);audio.setOnCompletionListener{playing=false};audio.prepare();audio.start();playing=true}catch(e:Exception){player?.release();player=null;error="此音频暂不可播放，可下载归档文件查看。"}}
      Button({player?.let{if(playing)it.pause()else it.start();playing=!playing}}){Text(if(playing)"暂停录音"else "播放录音")}
     }
    }
    ErrorLine(error)
    }
    onSave?.let{TextButton(it,Modifier.fillMaxWidth()){Text("保存归档文件")}};TextButton(onClose,Modifier.fillMaxWidth()){Text("关闭预览")}
   }
  }
 }
}
