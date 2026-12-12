package cn.goodsilk.zzdoa

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File
import java.util.Locale

data class PreparedChatPreview(val width:Int,val height:Int,val durationMillis:Long,val thumbnail:DraftFile?)
/** A small derivative is uploaded separately; the original file is never rewritten. */
suspend fun prepareChatPreview(file:DraftFile):PreparedChatPreview?=withContext(Dispatchers.IO){
 val ext=file.name.substringAfterLast('.').lowercase(java.util.Locale.ROOT)
 val image=file.mime.startsWith("image/")||ext in setOf("jpg","jpeg","png","webp","heic","gif")
 val video=file.mime.startsWith("video/")||ext in setOf("mp4","mov","m4v","webm")
 if(!image&&!video)return@withContext null
 var width=0;var height=0;var duration=0L;var bitmap:Bitmap?=null
 try{
  if(image){val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeFile(file.path,bounds);width=bounds.outWidth.coerceAtLeast(0);height=bounds.outHeight.coerceAtLeast(0);var sample=1;while(width/sample>600||height/sample>600)sample*=2;bitmap=BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply{inSampleSize=sample})}
  else{val reader=MediaMetadataRetriever();try{reader.setDataSource(file.path);width=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?:0;height=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?:0;duration=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0;if(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() in listOf(90,270)){val swap=width;width=height;height=swap};val ratio=(600f/maxOf(width,height,1)).coerceAtMost(1f);bitmap=reader.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,(width*ratio).toInt().coerceAtLeast(1),(height*ratio).toInt().coerceAtLeast(1))}finally{reader.release()}}
 }catch(e:CancellationException){throw e}catch(_:Exception){/* Unsupported codec: retain a clickable placeholder. */}
 if(image&&bitmap!=null)runCatching{
  val orientation=android.media.ExifInterface(file.path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,1)
  val matrix=android.graphics.Matrix().apply{when(orientation){2->setScale(-1f,1f);3->setRotate(180f);4->setScale(1f,-1f);5->{setRotate(90f);postScale(-1f,1f)};6->setRotate(90f);7->{setRotate(90f);postScale(1f,-1f)};8->setRotate(270f)}}
  val source=bitmap!!;val rotated=Bitmap.createBitmap(source,0,0,source.width,source.height,matrix,true);if(rotated!==source)source.recycle();bitmap=rotated
  if(orientation in 5..8){val swap=width;width=height;height=swap}
 }
 val thumbnail=bitmap?.let{b->val target=File(File(file.path).parentFile,file.id+"-preview.jpg");try{target.outputStream().use{check(b.compress(Bitmap.CompressFormat.JPEG,75,it))};if(target.length() !in 1..524288){target.delete();null}else DraftFile(file.id+"-preview","preview.jpg","image/jpeg",target.length(),digest(target.readBytes()),target.path)}catch(e:CancellationException){target.delete();throw e}catch(_:Exception){target.delete();null}finally{b.recycle()}}
 PreparedChatPreview(width.coerceIn(0,32768),height.coerceIn(0,32768),duration.coerceIn(0,86400000),thumbnail)
}

@Composable fun chatWindowFocused():Boolean{
 val view=LocalView.current
 var focused by remember(view){mutableStateOf(view.hasWindowFocus())}
 DisposableEffect(view){val listener=android.view.ViewTreeObserver.OnWindowFocusChangeListener{focused=it};view.viewTreeObserver.addOnWindowFocusChangeListener(listener);onDispose{if(view.viewTreeObserver.isAlive)view.viewTreeObserver.removeOnWindowFocusChangeListener(listener)}}
 return focused
}

private fun chatDocumentMime(asset: Asset): String {
 val declared = asset.mime.substringBefore(';').trim().lowercase(Locale.ROOT)
 if (declared.isNotEmpty() && declared != "application/octet-stream") return declared
 val extension = asset.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
 return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
}

internal fun openChatDocument(context: Context, asset: Asset, file: File, chooseApp: Boolean = false): Boolean {
 val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file, asset.name)
 val request = Intent(Intent.ACTION_VIEW).apply {
  setDataAndType(uri, chatDocumentMime(asset))
  clipData = ClipData.newRawUri(asset.name, uri)
  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
 }
 return try {
  context.startActivity(if (chooseApp) Intent.createChooser(request, "选择打开应用") else request)
  true
 } catch (_: ActivityNotFoundException) {
  false
 }
}

@Composable fun ChatAttachmentCard(asset:Asset,api:ArchiveApi,mine:Boolean,onLongPress:(()->Unit)?=null,onSelect:(()->Unit)?=null,compact:Boolean=false,openDocumentsInApp:Boolean=false){
 val context=LocalContext.current;val scope=rememberCoroutineScope()
 var original by remember(asset.id){mutableStateOf<File?>(null)};var busy by remember(asset.id){mutableStateOf(false)};var failure by remember(asset.id){mutableStateOf("")};var thumbError by remember(asset.id){mutableStateOf("")}
 var exportFile by remember(asset.id) { mutableStateOf<File?>(null) }
 var exportOwner by remember(asset.id) { mutableStateOf<String?>(null) }
 var retryExport by remember(asset.id) { mutableStateOf(false) }
 val visual=asset.mime.startsWith("image/")||asset.mime.startsWith("video/")
 val document = !visual && !asset.mime.startsWith("audio/")
 val openDirectly = openDocumentsInApp && document
 var originalOwner by remember(asset.id) { mutableStateOf<String?>(null) }
 var documentStatus by remember(asset.id) { mutableStateOf("") }
 val bitmap by rememberChatPreview<Bitmap>(asset.id,asset.sha256,api.member?.id,!compact&&visual&&asset.previewAvailable,asset.previewSha256){thumbError="";try{val preview=api.download(asset,{_,_->},true,true);withContext(Dispatchers.IO){BitmapFactory.decodeFile(preview.path)}}catch(e:CancellationException){throw e}catch(e:Exception){thumbError="预览读取失败，点击重试归档文件";null}}
 val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(if (document) chatDocumentMime(asset) else asset.mime.substringBefore(';'))) { uri ->
  val pending = exportFile
  val owner = if (pending != null) exportOwner else originalOwner
  val source = pending ?: original
  exportFile = null
  exportOwner = null
  if (uri == null || source == null) {
   pending?.delete()
  } else {
   scope.launch {
    try {
     withContext(Dispatchers.IO) {
      check(api.member?.id == owner) { "登录身份已变化，请重新下载" }
      context.contentResolver.openOutputStream(uri, "w")?.use { output ->
       source.inputStream().use { it.copyTo(output) }
      } ?: error("无法写入所选位置")
     }
    } catch (e: CancellationException) {
     throw e
    } catch (e: Exception) {
     failure = friendly(e)
    } finally {
     pending?.delete()
    }
   }
  }
 }
 fun fetch(forExport: Boolean) {
  if (busy || exportFile != null) return
  busy = true
  retryExport = forExport
  failure = ""
  val owner = api.member?.id
  scope.launch {
   var fetched: File? = null
   try {
    val file = api.download(asset, { _, _ -> }, chat = true, forExternalOpen = openDirectly && !forExport)
    fetched = file
    check(api.member?.id == owner) { "登录身份已变化，请重新打开附件" }
    if (forExport) {
     exportFile = file
     exportOwner = owner
     save.launch(asset.name)
    } else {
     if (openDirectly) {
      // Android confirms the handoff, but cannot confirm that the viewer rendered the file.
      documentStatus = try {
       if (openChatDocument(context, asset, file)) ""
       else "系统没有找到可直接打开此格式的应用。"
      } catch (e: SecurityException) {
       "系统未能把文件交给查看应用，请重选应用或保存原件。"
      }
     }
     original = file
     originalOwner = owner
    }
    fetched = null
   } catch (e: CancellationException) {
    throw e
   } catch (e: Exception) {
    exportFile?.delete()
    exportFile = null
    exportOwner = null
    failure = friendly(e)
   } finally {
    fetched?.delete()
    busy = false
   }
  }
 }
 fun open() = fetch(forExport = false)
 if (compact) DisposableEffect(asset.id) { onDispose { exportFile?.delete() } }
 val receipt=if(mine)LocalAttachmentReceipt.current else null
 if(compact){
  val viewLabel = if (asset.mime.startsWith("video/")) "看回放" else "查看"
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
   val enabled = !busy && exportFile == null
   TextButton(onClick = onSelect ?: ::open, enabled = enabled) {
    Text(if (busy && !retryExport) "读取中…" else viewLabel)
   }
   TextButton(onClick = { fetch(forExport = true) }, enabled = enabled) {
    Text(if (busy && retryExport) "下载中…" else "下载")
   }
  }
 }else BoxWithConstraints(Modifier.fillMaxWidth(),contentAlignment=if(mine)Alignment.BottomEnd else Alignment.BottomStart){
  val available=(maxWidth.value-if(receipt!=null)22f else 0f).coerceAtLeast(1f)
  Row(verticalAlignment=Alignment.Bottom){
   receipt?.let{ChatReadReceipt(it.count,it.group,Modifier.padding(end=8.dp,bottom=6.dp),asset.name)}
   if(visual)ChatMediaPreview(ChatVisualMedia(asset.name,if(asset.mime.startsWith("video/"))"video"else "image",asset.durationMillis,asset.width,asset.height,asset.sourceDurationLabel),bitmap,if(busy)"正在读取归档文件…"else if(!asset.previewAvailable)"点击查看归档文件"else thumbError,available,onLongPress,onSelect?: ::open)
   else ChatFileCard(asset.name,if(busy && openDirectly)"正在打开…"else if(busy)"正在读取归档文件…"else chatFileSize(asset.bytes),onSelect?: ::open,modifier=Modifier.widthIn(max=available.dp).semantics{contentDescription="查看附件：${asset.name}"},mine=mine,onLongPress=onLongPress)
  }
 }
 if(failure.isNotBlank())AlertDialog(onDismissRequest={failure=""},title={Text(if(retryExport)"下载失败" else "附件读取失败")},text={Text(failure)},confirmButton={TextButton({fetch(retryExport)}){Text("重试")}},dismissButton={TextButton({failure=""}){Text("关闭")}})
 original?.let{file->
  fun close() {
   original = null
   originalOwner = null
   if (!openDirectly) file.delete()
  }
  fun chooseDocumentApp() {
   try {
    check(api.member?.id == originalOwner && file.isFile) { "附件已失效，请关闭后重新点开" }
    if (!openChatDocument(context, asset, file, chooseApp = true)) {
     documentStatus = "系统无法打开应用选择器，可保存原件后查看。"
    }
   } catch (e: Exception) {
    documentStatus = friendly(e)
   }
  }
  if(visual||asset.mime.startsWith("audio/"))MediaPreview(file,asset,::close,onSave={save.launch(asset.name)})
  else AlertDialog(
   onDismissRequest = ::close,
   title = { Text(asset.name) },
   text = {
    if (openDirectly) Column {
     Text(documentStatus.ifBlank { "如果文档没有显示，可重新选择 WPS 等应用。" })
     TextButton(::chooseDocumentApp, modifier = Modifier.padding(top = 6.dp)) {
      Text("选择打开应用")
     }
    }
    else Column {
     ChatFileCard(asset.name, chatFileSize(asset.bytes), {
      try {
       if (!openChatDocument(context, asset, file)) failure = "设备上没有可打开此格式的 App。"
      } catch (e: Exception) { failure = friendly(e) }
     })
     Text("点击卡片打开文件，或保存到设备。", Modifier.padding(top = 12.dp))
    }
   },
   confirmButton = { TextButton({ save.launch(asset.name) }) { Text("保存文件") } },
   dismissButton = { TextButton(::close) { Text("关闭") } }
  )
 }
}
