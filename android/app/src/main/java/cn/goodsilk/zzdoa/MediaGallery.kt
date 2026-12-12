package cn.goodsilk.zzdoa

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*

internal data class GalleryMedia(val uri:Uri,val name:String,val video:Boolean,val duration:Long)
internal enum class GalleryFilter(val label:String){All("图片和视频"),Images("图片"),Videos("视频")}
internal fun mediaGalleryPermissions():Array<String> = when {
 Build.VERSION.SDK_INT>=34->arrayOf(Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VIDEO,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
 Build.VERSION.SDK_INT>=33->arrayOf(Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VIDEO)
 else->arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}
private fun allowed(context:Context,permission:String)=ContextCompat.checkSelfPermission(context,permission)==PackageManager.PERMISSION_GRANTED
private suspend fun galleryRows(context:Context,filter:GalleryFilter,limit:Int):List<GalleryMedia> = withContext(Dispatchers.IO){
 val collection=MediaStore.Files.getContentUri("external")
 val image=MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE;val video=MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
 val selection=when(filter){GalleryFilter.All->"media_type IN (?,?)";else->"media_type = ?"}
 val args=when(filter){GalleryFilter.All->arrayOf(image.toString(),video.toString());GalleryFilter.Images->arrayOf(image.toString());GalleryFilter.Videos->arrayOf(video.toString())}
 val result=ArrayList<GalleryMedia>()
 context.contentResolver.query(collection,arrayOf("_id","_display_name","media_type","duration"),selection,args,"date_added DESC, _id DESC")?.use{c->
  while(c.moveToNext()&&result.size<limit){currentCoroutineContext().ensureActive();val isVideo=c.getInt(2)==video;val base=if(isVideo)MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
   result.add(GalleryMedia(ContentUris.withAppendedId(base,c.getLong(0)),c.getString(1)?:"素材",isVideo,c.getLong(3).coerceAtLeast(0)))
  }
 };result
}
private suspend fun galleryThumb(context:Context,media:GalleryMedia):Bitmap?=withContext(Dispatchers.IO){
 try{
  if(Build.VERSION.SDK_INT>=29)context.contentResolver.loadThumbnail(media.uri,Size(300,300),null)
  else if(media.video){val r=android.media.MediaMetadataRetriever();try{r.setDataSource(context,media.uri);r.getScaledFrameAtTime(0,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,300,300)}finally{r.release()}}
  else{val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};context.contentResolver.openInputStream(media.uri)?.use{BitmapFactory.decodeStream(it,null,bounds)};var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>600)sample*=2;context.contentResolver.openInputStream(media.uri)?.use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}}
 }catch(e:CancellationException){throw e}catch(_:Exception){null}
}
@Composable private fun GalleryImage(media:GalleryMedia,modifier:Modifier=Modifier){
 val context=LocalContext.current
 val bitmap by produceState<Bitmap?>(null,media.uri){value=galleryThumb(context,media)}
 Box(modifier.background(Color(0xFF333333)),contentAlignment=Alignment.Center){
  bitmap?.let{Image(it.asImageBitmap(),media.name,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}?:Text(if(media.video)"视频"else "图片",fontSize=13.sp,color=Color.White)
 }
}
/** Four-column gallery. Chat/homework compress; activity photos explicitly keep originals. */
@Composable fun MediaGallery(initialMime:String="*/*",maxSelection:Int=9,confirmLabel:String="发送",photosOnly:Boolean=false,originals:Boolean=false,onDismiss:()->Unit,onChosen:(List<Uri>)->Unit){
 val context=LocalContext.current
 val activity=context.hostActivity();val resources=context.resources
 val heightPixels=if(Build.VERSION.SDK_INT>=30&&activity!=null)activity.windowManager.currentWindowMetrics.bounds.height()else resources.displayMetrics.heightPixels
 val bars=activity?.window?.decorView?.let{androidx.core.view.ViewCompat.getRootWindowInsets(it)}?.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.systemBars())
 val galleryHeight=with(androidx.compose.ui.platform.LocalDensity.current){(heightPixels-(bars?.top?:0)-(bars?.bottom?:0)).coerceAtLeast(1).toDp()}
 var filter by remember{mutableStateOf(if(photosOnly)GalleryFilter.Images else when(initialMime){"image/*"->GalleryFilter.Images;"video/*"->GalleryFilter.Videos;else->GalleryFilter.All})}
 var revision by remember{mutableIntStateOf(0)};var limit by remember{mutableIntStateOf(200)}
 var rows by remember{mutableStateOf<List<GalleryMedia>>(emptyList())};var loading by remember{mutableStateOf(true)}
 var failure by remember{mutableStateOf("")};var selected by remember{mutableStateOf<List<GalleryMedia>>(emptyList())};var dropdown by remember{mutableStateOf(false)}
 var preview by remember{mutableStateOf<List<GalleryMedia>?>(null)};var previewIndex by remember{mutableIntStateOf(0)}
 val requestedPermissions=mediaGalleryPermissions().filterNot{photosOnly&&it==Manifest.permission.READ_MEDIA_VIDEO}.toTypedArray()
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){revision++}
 val systemPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris->if(uris.isNotEmpty()){if(uris.size>maxSelection)failure="最多选择 $maxSelection 份素材，请重新选择"else onChosen(uris)}}
 fun openSystemPicker(){systemPicker.launch(when(filter){GalleryFilter.All->arrayOf("image/*","video/*");GalleryFilter.Images->arrayOf("image/*");GalleryFilter.Videos->arrayOf("video/*")})}
 val full=if(Build.VERSION.SDK_INT>=33)allowed(context,Manifest.permission.READ_MEDIA_IMAGES)&&(photosOnly||allowed(context,Manifest.permission.READ_MEDIA_VIDEO))else allowed(context,Manifest.permission.READ_EXTERNAL_STORAGE)
 val partial=Build.VERSION.SDK_INT>=34&&allowed(context,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
 LaunchedEffect(Unit){if(requestedPermissions.none{allowed(context,it)})permission.launch(requestedPermissions)}
 val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
 DisposableEffect(lifecycle){val observer=androidx.lifecycle.LifecycleEventObserver{_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_RESUME)revision++};lifecycle.addObserver(observer);onDispose{lifecycle.removeObserver(observer)}}
 LaunchedEffect(filter,revision,limit){loading=true;failure="";try{rows=galleryRows(context,filter,limit)}catch(e:CancellationException){throw e}catch(_:SecurityException){rows=emptyList();failure="尚未允许访问相册，可使用系统选择器选择素材。"}catch(_:Exception){failure="相册读取失败，请重试或使用系统选择器。"}finally{loading=false}}
 fun toggle(item:GalleryMedia){if(selected.any{it.uri==item.uri})selected=selected.filter{it.uri!=item.uri}else if(selected.size<maxSelection){selected=selected+item;failure=""}else failure="最多选择 $maxSelection 份素材"}
 Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=true)){
  val window=(androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
  SideEffect{window?.let{it.statusBarColor=android.graphics.Color.BLACK;it.navigationBarColor=android.graphics.Color.BLACK;if(Build.VERSION.SDK_INT>=29){it.isNavigationBarContrastEnforced=false;it.isStatusBarContrastEnforced=false};androidx.core.view.WindowCompat.getInsetsController(it,it.decorView).apply{isAppearanceLightStatusBars=false;isAppearanceLightNavigationBars=false}}}
  BackHandler{if(preview!=null)preview=null else onDismiss()}
  Column(Modifier.fillMaxWidth().height(galleryHeight).background(Color(0xFF202020))){
   Row(Modifier.fillMaxWidth().height(62.dp).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
    TextButton(onDismiss){Text("×",fontSize=30.sp,color=Color.White,modifier=Modifier.semantics{contentDescription="关闭图库"})}
    Box(Modifier.weight(1f),contentAlignment=Alignment.Center){
     TextButton({dropdown=true},colors=ButtonDefaults.textButtonColors(contentColor=Color.White)){Text(filter.label+" ⌄",fontSize=19.sp)}
     DropdownMenu(dropdown,{dropdown=false}){GalleryFilter.entries.forEach{f->if(!photosOnly||f==GalleryFilter.Images)DropdownMenuItem(text={Text(f.label)},onClick={filter=f;limit=200;dropdown=false})}}
    };Spacer(Modifier.width(52.dp))
   }
   if(!full)Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
    Text(if(partial)"仅显示获准访问的照片和视频"else "允许相册访问，或用系统选择器",Modifier.weight(1f),fontSize=13.sp,color=Color.LightGray)
    TextButton({permission.launch(requestedPermissions)}){Text(if(partial)"选择更多"else "授权",color=Color.White)}
    TextButton(::openSystemPicker){Text("系统选择",color=Color.White)}
   }
   if(failure.isNotBlank())Text(failure,Modifier.padding(12.dp),fontSize=14.sp,color=Color(0xFFFFC5BC))
   Box(Modifier.weight(1f).fillMaxWidth()){
    LazyVerticalGrid(GridCells.Fixed(4),Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(2.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
     items(rows,key={it.uri.toString()}){item->
      val index=selected.indexOfFirst{it.uri==item.uri}
      Box(Modifier.aspectRatio(1f).clickable{preview=listOf(item);previewIndex=0}.semantics{contentDescription="预览素材：${item.name}"}){
       GalleryImage(item,Modifier.fillMaxSize())
       if(item.video)Text(chatVideoDuration(item.duration),fontSize=13.sp,color=Color.White,modifier=Modifier.align(Alignment.BottomEnd).padding(end=5.dp,bottom=36.dp).background(Color.Black.copy(alpha=.5f),RoundedCornerShape(2.dp)).padding(horizontal=3.dp))
       Box(Modifier.align(Alignment.BottomEnd).size(44.dp).clickable{toggle(item)}.semantics{contentDescription="选择素材：${item.name}";this.selected=index>=0},contentAlignment=Alignment.Center){
        Box(Modifier.size(24.dp).background(if(index>=0)Color(0xFF07C160)else Color.Black.copy(alpha=.2f),CircleShape).border(1.5.dp,Color.White,CircleShape),contentAlignment=Alignment.Center){if(index>=0)Text("${index+1}",color=Color.White,fontSize=14.sp)}
       }
      }
     }
     if(rows.size>=limit)item(span={GridItemSpan(4)}){TextButton({limit+=200},Modifier.fillMaxWidth()){Text("加载更多",color=Color.White)}}
    }
    if(loading)CircularProgressIndicator(Modifier.align(Alignment.Center),color=Color.White)
    else if(rows.isEmpty())Column(Modifier.align(Alignment.Center),horizontalAlignment=Alignment.CenterHorizontally){Text("暂无可访问的${filter.label}",color=Color.LightGray);TextButton(::openSystemPicker){Text("使用系统选择器",color=Color.White)}}
   }
   Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
    TextButton({preview=selected;previewIndex=0},enabled=selected.isNotEmpty()){Text("预览",color=if(selected.isEmpty())Color.Gray else Color.White,fontSize=16.sp)}
    Spacer(Modifier.weight(1f));Text(if(originals)"原文件上传"else "压缩发送",color=Color.LightGray,fontSize=14.sp);Spacer(Modifier.width(16.dp))
    Button({onChosen(selected.map{it.uri})},enabled=selected.isNotEmpty(),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF07C160)),shape=RoundedCornerShape(6.dp)){Text(if(selected.isEmpty())confirmLabel else "$confirmLabel (${selected.size})",fontSize=16.sp)}
   }
  }
  preview?.let{items->if(items.isNotEmpty())GalleryPreview(items[previewIndex],selected.any{it.uri==items[previewIndex].uri},previewIndex,items.size,onClose={preview=null},onPrevious={previewIndex--},onNext={previewIndex++},onSelect={toggle(items[previewIndex])},onConfirm={if(selected.isEmpty())onChosen(listOf(items[previewIndex].uri))else onChosen(selected.map{it.uri})},confirmLabel=confirmLabel)}
 }
}
@Composable private fun GalleryPreview(media:GalleryMedia,selected:Boolean,index:Int,total:Int,onClose:()->Unit,onPrevious:()->Unit,onNext:()->Unit,onSelect:()->Unit,onConfirm:()->Unit,confirmLabel:String){
 val context=LocalContext.current
 var bitmap by remember(media.uri){mutableStateOf<Bitmap?>(null)};var error by remember(media.uri){mutableStateOf("")}
 LaunchedEffect(media.uri){if(!media.video)try{bitmap=withContext(Dispatchers.IO){if(Build.VERSION.SDK_INT>=28){val decoder=android.graphics.ImageDecoder.createSource(context.contentResolver,media.uri);android.graphics.ImageDecoder.decodeBitmap(decoder){info,source,_->val max=maxOf(source.size.width,source.size.height);if(max>2048)info.setTargetSampleSize((max+2047)/2048)}}else galleryThumb(context,media)}}catch(e:CancellationException){throw e}catch(_:Exception){error="预览失败，可返回重新选择"}}
 BackHandler(onBack=onClose)
 Column(Modifier.fillMaxSize().background(Color.Black)){
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){TextButton(onClose){Text("返回",color=Color.White)};Text("${index+1}/$total",Modifier.weight(1f),color=Color.White);TextButton(onSelect){Text(if(selected)"✓ 已选"else "○ 选择",color=Color.White)}}
  Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
   if(media.video)key(media.uri){AndroidView(factory={ctx->VideoView(ctx).apply{setVideoURI(media.uri);setMediaController(MediaController(ctx));setOnPreparedListener{start()};setOnErrorListener{_,_,_->error="视频预览失败，请返回重试";true}}},modifier=Modifier.fillMaxSize(),onRelease={it.stopPlayback()})}
   else bitmap?.let{Image(it.asImageBitmap(),media.name,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)}
   if(error.isNotBlank())Text(error,color=Color.White)
  }
  Row(Modifier.fillMaxWidth().height(68.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){TextButton(onPrevious,enabled=index>0){Text("上一张",color=Color.White)};Button(onConfirm){Text(confirmLabel)};TextButton(onNext,enabled=index<total-1){Text("下一张",color=Color.White)}}
 }
}
