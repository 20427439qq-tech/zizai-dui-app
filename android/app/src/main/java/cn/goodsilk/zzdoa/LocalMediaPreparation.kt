package cn.goodsilk.zzdoa

import android.content.Context
import android.graphics.*
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaCodecInfo
import android.net.Uri
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.GlEffect
import androidx.media3.effect.PassthroughShaderProgram
import androidx.media3.transformer.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Fraction is measured work, never a timer. null means the encoder cannot yet report progress. */
enum class TransferStage(val label:String) { Preparing("正在准备"), Compressing("正在压缩"), Uploading("正在上传"), Archiving("正在归档"), Sending("正在发送"), Failed("发送失败") }
data class MediaTransfer(val fileId:String,val stage:TransferStage,val fraction:Float?=null)
internal const val HOMEWORK_MAX_BYTES=512L*1024*1024
private const val HOMEWORK_RECIPE="homework-480p-preserve-aac-v2"
private const val MEDIA_RECIPE="mobile-avc-jpeg-v1"
private val mediaPreparationMutex=Mutex()
fun localMediaKind(file:DraftFile):String=localMediaKind(file.name,file.mime)
internal fun localMediaKind(name:String,mime:String):String=when {
 mime.startsWith("image/")||name.substringAfterLast('.').lowercase() in setOf("jpg","jpeg","png","webp","heic","gif")->"image"
 mime.startsWith("video/")||name.substringAfterLast('.').lowercase() in setOf("mp4","mov","m4v","webm")->"video"
 else->"file"
}
fun mediaOutputSize(width:Int,height:Int,maxEdge:Int=1280,maxShortEdge:Int=720):Pair<Int,Int> {
 require(width>0&&height>0)
 val scale=minOf(1.0,maxEdge.toDouble()/maxOf(width,height),maxShortEdge.toDouble()/minOf(width,height))
 return maxOf(2,(width*scale).toInt()/2*2) to maxOf(2,(height*scale).toInt()/2*2)
}
suspend fun fileSha256(file:File):String=withContext(Dispatchers.IO){val hash=MessageDigest.getInstance("SHA-256");file.inputStream().use{input->val buf=ByteArray(65536);while(true){currentCoroutineContext().ensureActive();val n=input.read(buf);if(n<0)break;hash.update(buf,0,n)}};hash.digest().hex()}

/** Only this validated derivative is handed to the upload API. The local source remains retryable. */
suspend fun prepareLocalMedia(context:Context,source:DraftFile,progress:(MediaTransfer)->Unit={}):DraftFile =
 prepareMedia(context,source,null,progress)

internal suspend fun prepareHomeworkMedia(context:Context,source:DraftFile,type:String,progress:(MediaTransfer)->Unit={}):DraftFile =
 prepareMedia(context,source,type,progress)

private suspend fun prepareMedia(context:Context,source:DraftFile,homeworkType:String?,progress:(MediaTransfer)->Unit):DraftFile {
 val kind=if(homeworkType!=null&&source.mime.startsWith("audio/"))"audio" else localMediaKind(source)
 if(kind=="file")return source
 return mediaPreparationMutex.withLock {
  progress(MediaTransfer(source.id,TransferStage.Compressing))
  val input=File(source.path)
  require(input.isFile&&input.length()==source.bytes&&fileSha256(input)==source.sha256){"本地素材已变化，请重新选择"}
  val root=File(context.filesDir,"prepared-media").apply{mkdirs()}
  val homework=homeworkType!=null
  if(homework&&kind=="video"&&withContext(Dispatchers.IO){audioTrackMime(input)==null})
   throw IllegalArgumentException("无法读取声轨，请选择带声音的兼容视频")
  if(kind=="audio"&&source.bytes<=HOMEWORK_MAX_BYTES&&source.name.endsWith(".m4a",true)&&withContext(Dispatchers.IO){isCompatibleAac(input)})return@withLock source
  val recipe=if(homework)HOMEWORK_RECIPE else MEDIA_RECIPE
  val key=digest((source.id+source.sha256+recipe).toByteArray())
  val ext=when(kind){"image"->"jpg";"audio"->"m4a";else->"mp4"}
  val mime=when(kind){"image"->"image/jpeg";"audio"->"audio/mp4";else->"video/mp4"}
  val target=File(root,"$key.$ext");val manifest=File(root,"$key.json")
  val cached=withContext(Dispatchers.IO){runCatching{JSONObject(manifest.readText())}.getOrNull()}
  if(cached!=null&&target.isFile&&target.length()==cached.optLong("bytes")&&target.length()<=HOMEWORK_MAX_BYTES&&fileSha256(target)==cached.optString("sha256")) {
   progress(MediaTransfer(source.id,TransferStage.Compressing,1f))
   return@withLock DraftFile(cached.getString("id"),source.name.substringBeforeLast('.',source.name)+".$ext",mime,target.length(),cached.getString("sha256"),target.path)
  }
  // A new compression attempt gets a new stable attachment ID only after a complete, verified export.
  val temporary=File(root,"$key-${UUID.randomUUID()}.$ext")
  try {
   if(ext=="jpg")withContext(Dispatchers.IO){compressPhoto(input,temporary,if(!homework)2048 else if(homeworkType in setOf("scripture_copy","work_plan","steps"))1920 else 1280,if(homework)76 else 82);progress(MediaTransfer(source.id,TransferStage.Compressing,1f))}
   else encodeMedia(context,input,temporary,homework,kind=="audio"){progress(MediaTransfer(source.id,TransferStage.Compressing,it))}
   require(temporary.length()>0){"压缩结果为空，请重试"}
   if(homework&&kind!="image")require(withContext(Dispatchers.IO){audioTrackMime(temporary)==MimeTypes.AUDIO_AAC}){"压缩结果缺少声轨"}
   if(temporary.length()>HOMEWORK_MAX_BYTES)throw HomeworkMediaTooLarge()
   val hash=fileSha256(temporary);val id=UUID.randomUUID().toString()
   withContext(Dispatchers.IO){
    check(temporary.renameTo(target)){"无法保存压缩文件"}
    val atomic=android.util.AtomicFile(manifest);val out=atomic.startWrite()
    try{out.write(JSONObject().put("id",id).put("bytes",target.length()).put("sha256",hash).toString().toByteArray());atomic.finishWrite(out)}catch(e:Exception){atomic.failWrite(out);throw e}
   }
   DraftFile(id,source.name.substringBeforeLast('.',source.name)+".$ext",mime,target.length(),hash,target.path)
  }catch(e:CancellationException){throw e}catch(e:HomeworkMediaTooLarge){throw e}catch(e:Exception){throw IllegalStateException("${when(kind){"image"->"图片";"audio"->"音频";else->"视频"}}压缩未完成，素材仍保留，可重试。",e)}finally{temporary.delete()}
 }
}
fun removePreparedMedia(context:Context,source:DraftFile){
 val root=File(context.filesDir,"prepared-media")
 for(recipe in listOf(MEDIA_RECIPE,HOMEWORK_RECIPE)){
  val key=digest((source.id+source.sha256+recipe).toByteArray())
  listOf("jpg","mp4","m4a","json").forEach{File(root,"$key.$it").delete()}
 }
}
private class HomeworkMediaTooLarge:IllegalArgumentException("压缩后的附件超过512 MiB，请缩短素材后重试")
private fun compressPhoto(source:File,target:File,edge:Int,quality:Int){
 val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeFile(source.path,bounds)
 require(bounds.outWidth>0&&bounds.outHeight>0){"无法解码图片"}
 var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>4096)sample*=2
 val decoded=BitmapFactory.decodeFile(source.path,BitmapFactory.Options().apply{inSampleSize=sample})?:error("无法读取图片")
 var oriented:Bitmap?=null;var scaled:Bitmap?=null;var flattened:Bitmap?=null
 try {
  val orientation=runCatching{ExifInterface(source.path).getAttributeInt(ExifInterface.TAG_ORIENTATION,1)}.getOrDefault(1)
  val matrix=Matrix().apply{when(orientation){2->setScale(-1f,1f);3->setRotate(180f);4->setScale(1f,-1f);5->{setRotate(90f);postScale(-1f,1f)};6->setRotate(90f);7->{setRotate(90f);postScale(1f,-1f)};8->setRotate(270f)}}
  oriented=Bitmap.createBitmap(decoded,0,0,decoded.width,decoded.height,matrix,true)
  val ratio=(edge.toFloat()/maxOf(oriented.width,oriented.height)).coerceAtMost(1f)
  scaled=Bitmap.createScaledBitmap(oriented,maxOf(1,(oriented.width*ratio).toInt()),maxOf(1,(oriented.height*ratio).toInt()),true)
  flattened=Bitmap.createBitmap(scaled.width,scaled.height,Bitmap.Config.ARGB_8888)
  Canvas(flattened).apply{drawColor(Color.WHITE);drawBitmap(scaled,0f,0f,null)}
  target.outputStream().use{check(flattened.compress(Bitmap.CompressFormat.JPEG,quality,it))}
 }finally{listOfNotNull(decoded,oriented,scaled,flattened).distinct().forEach{it.recycle()}}
}
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun homeworkFrameRate(): GlEffect = GlEffect { _, _ ->
 object : PassthroughShaderProgram() {
  private var firstTimeUs: Long? = null
  private var recentSlot = -1L
  override fun queueInputFrame(provider: GlObjectsProvider, texture: GlTextureInfo, timeUs: Long) {
   val start = firstTimeUs ?: timeUs.also { firstTimeUs = it }
   val slot = ((timeUs - start) * 24 + 500_000) / 1_000_000
   if (slot > recentSlot) {
    recentSlot = slot
    super.queueInputFrame(provider, texture, timeUs)
   } else {
    inputListener.onInputFrameProcessed(texture)
    inputListener.onReadyToAcceptInputFrame()
   }
  }
  override fun flush() {
   firstTimeUs = null
   recentSlot = -1
   super.flush()
  }
 }
}
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private suspend fun encodeMedia(context:Context,input:File,output:File,homework:Boolean,audioOnly:Boolean,progress:(Float?)->Unit){
 val video = if (audioOnly) null else withContext(Dispatchers.IO) {
  val reader = MediaMetadataRetriever()
  try {
   reader.setDataSource(input.path)
   val width = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
   val height = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
   val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
   require(duration > 0) { "视频时长无效" }
   val rotated = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() in listOf(90,270)
   val size = mediaOutputSize(if (rotated) height else width,if (rotated) width else height,
    if (homework) 854 else 1280,if (homework) 480 else 720)
   size to duration
  } finally {
   reader.release()
  }
 }
 val size = video?.first
 val targetVideoBitrate = when {
  homework -> 650_000
  video == null -> 1_500_000
  // Leave space for the 80 kbps audio stream, container overhead and bitrate variation.
  else -> (HOMEWORK_MAX_BYTES * 7_000 / video.second - 80_000).coerceIn(100_000,1_500_000).toInt()
 }
 withContext(Dispatchers.Main.immediate){
  val done=CompletableDeferred<Unit>()
  val videoSettings = VideoEncoderSettings.Builder().setBitrate(targetVideoBitrate)
  if(homework)videoSettings.setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
  val encoder=DefaultEncoderFactory.Builder(context).setRequestedVideoEncoderSettings(videoSettings.build()).setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(if(audioOnly)96_000 else if(homework)128_000 else 80_000).build()).setEnableFallback(true).build()
  // Force encoding even when the input already uses AVC; merely remuxing would upload the original bitrate.
  val forced=object:Codec.EncoderFactory by encoder{override fun videoNeedsEncoding()=true;override fun audioNeedsEncoding()=!homework||audioOnly}
  val transformer=Transformer.Builder(context).setEncoderFactory(forced).apply{if(!audioOnly)setVideoMimeType(MimeTypes.VIDEO_H264)}.setAudioMimeType(MimeTypes.AUDIO_AAC).addListener(object:Transformer.Listener{
   override fun onCompleted(composition:Composition,result:ExportResult){done.complete(Unit)}
   override fun onError(composition:Composition,result:ExportResult,exception:ExportException){done.completeExceptionally(exception)}
  }).build()
  // Media3 1.5.1 setFrameRate only affects images. Drop actual video frames before encoding.
  val edited=EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(input))).apply {
   if(size==null) setRemoveVideo(true)
   else setEffects(Effects(emptyList(),listOf(if(homework)homeworkFrameRate() else FrameDropEffect.createDefaultFrameDropEffect(30f),Presentation.createForWidthAndHeight(size.first,size.second,Presentation.LAYOUT_SCALE_TO_FIT))))
  }.build()
  try{
   transformer.start(edited,output.path)
   coroutineScope {
    val poll=launch{val holder=ProgressHolder();while(isActive){val state=transformer.getProgress(holder);progress(if(state==Transformer.PROGRESS_STATE_AVAILABLE)holder.progress.coerceIn(0,99)/100f else null);delay(150)}}
    try{withTimeout(15*60*1000L){done.await()};progress(1f)}finally{poll.cancelAndJoin()}
   }
  }finally{transformer.cancel()}
 }
}

private fun isCompatibleAac(file:File):Boolean = runCatching {
 val reader=MediaExtractor()
 try{
  reader.setDataSource(file.path)
  val track=if(reader.trackCount==1)reader.getTrackFormat(0) else return@runCatching false
  track.getString(MediaFormat.KEY_MIME)==MimeTypes.AUDIO_AAC
 }finally{reader.release()}
}.getOrDefault(false)

private fun audioTrackMime(file:File):String? = runCatching {
 val reader=MediaExtractor()
 try{
  reader.setDataSource(file.path)
  (0 until reader.trackCount).firstNotNullOfOrNull { index ->
   reader.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.takeIf{it.startsWith("audio/")}
  }
 }finally{reader.release()}
}.getOrNull()
