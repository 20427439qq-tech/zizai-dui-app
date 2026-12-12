package cn.goodsilk.zzdoa

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.time.*
import java.util.UUID

internal fun activityAsset(p:JSONObject)=Asset(p.getString("photoId"),p.getString("originalName"),p.getString("contentType"),p.getLong("byteSize"),p.getString("sha256"),"activity_photo",p.getString("status"),p.optString("uploadedAt"))
private fun albumVideo(photo:JSONObject)=photo.optString("contentType").startsWith("video/")
@Composable fun ActivityPhotoThumbnail(api:ArchiveApi,activity:String,photo:JSONObject,modifier:Modifier=Modifier){
 var bitmap by remember(photo.getString("photoId")){mutableStateOf<Bitmap?>(null)};var error by remember(photo.getString("photoId")){mutableStateOf("")};var retry by remember(photo.getString("photoId")){mutableIntStateOf(0)}
 LaunchedEffect(activity,photo.getString("photoId"),retry){
  error=""
  for(attempt in 0..3){
   try{val f=api.download(activityAsset(photo),{_,_->},false,preview=true,activityId=activity);bitmap=decodeArchivedImage(f)?:throw java.io.IOException("缩略图无法解码");break}
   catch(e:CancellationException){throw e}
   catch(e:Exception){val transient=e is java.io.IOException || e is ApiFailure && (e.status>=500||e.status==429);if(!transient||attempt==3){error="缩略图暂未显示";break};delay((400L shl attempt))}
  }
 }
 Box(modifier.background(Color(0xFFE5E9EE)),contentAlignment=Alignment.Center){if(bitmap!=null)Image(bitmap!!.asImageBitmap(),photo.getString("originalName"),Modifier.fillMaxSize(),contentScale=ContentScale.Crop)else if(error.isBlank())CircularProgressIndicator(Modifier.size(22.dp),strokeWidth=2.dp)else TextButton({retry++}){Text("重新加载",fontSize=13.sp,color=OaPalette.Primary)}
  if(albumVideo(photo)&&error.isBlank()) Text("▶",color=Color.White,fontSize=18.sp,modifier=Modifier.align(Alignment.TopEnd).padding(5.dp).background(Color.Black.copy(alpha=.65f),RoundedCornerShape(4.dp)).padding(horizontal=6.dp,vertical=2.dp).semantics{contentDescription="视频"})
 }
}
@Composable fun ActivityDetails(api:ArchiveApi,me:Member,id:String,onClose:()->Unit,onEdit:(JSONObject)->Unit){
 var activity by remember{mutableStateOf<JSONObject?>(null)};var rows by remember{mutableStateOf<List<JSONObject>>(emptyList())};var cursor by remember{mutableStateOf<String?>(null)};var mine by rememberSaveable{mutableStateOf(false)};var day by rememberSaveable{mutableStateOf("")};var revision by remember{mutableIntStateOf(0)};var error by remember{mutableStateOf("")};var loading by remember{mutableStateOf(false)};var more by remember{mutableStateOf(false)};var info by rememberSaveable{mutableStateOf(false)};var upload by rememberSaveable{mutableStateOf(false)};var selected by remember{mutableStateOf<JSONObject?>(null)};var datePicker by remember{mutableStateOf(false)};val scope=rememberCoroutineScope()
 var selectedUploader by remember{mutableStateOf("")};var personalRows by remember{mutableStateOf<List<JSONObject>>(emptyList())};var personalCursor by remember{mutableStateOf<String?>(null)};var openingUploader by remember{mutableStateOf(false)}
 fun openUploader(p:JSONObject){if(openingUploader)return;scope.launch{openingUploader=true;try{val uploader=p.getString("uploaderId");require(uploader.matches(Regex("[a-zA-Z0-9-]{1,100}")));var next:String?=null;var found=emptyList<JSONObject>();do{val r=api.call("/activities/$id/photos?includeVideo=1&uploaderId=$uploader"+(next?.let{"&before="+java.net.URLEncoder.encode(it,"UTF-8")}.orEmpty()));val page=jsonRows(r.getJSONArray("items"));check(page.all{it.getString("uploaderId")==uploader}){"上传人筛选结果不一致"};found=(found+page).distinctBy{it.getString("photoId")};val cursor=if(r.isNull("nextCursor"))null else r.getString("nextCursor");check(cursor==null||cursor!=next){"照片分页未推进"};next=cursor}while(next!=null&&found.none{it.getString("photoId")==p.getString("photoId")});check(found.isNotEmpty()){"该队员暂无可查看的活动照片"};personalRows=found;personalCursor=next;selectedUploader=uploader;selected=found.firstOrNull{it.getString("photoId")==p.getString("photoId")}?:found.first()}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{openingUploader=false}}}
 fun path()="/activities/$id/photos?includeVideo=1&mine=${if(mine)1 else 0}"+(if(day.isBlank())""else "&date=$day")
 LaunchedEffect(id,revision,mine,day){loading=true;rows=emptyList();error="";cursor=null;try{val a=api.call("/activities/$id");activity=a;val r=api.call(path());rows=jsonRows(r.getJSONArray("items"));cursor=if(r.isNull("nextCursor"))null else r.getString("nextCursor")}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{loading=false}}
 if(info)ActivityInformation(api,me,id,onClose={info=false;revision++},onEdit=onEdit)
 activity?.let{a->if(upload)ActivityPhotoUpload(api,me,a,onClose={upload=false;revision++});if(datePicker)ActivityDatePicker(day.ifBlank{a.getString("startDate")},a.getString("startDate"),a.getString("endDate"),onDismiss={datePicker=false},onSelected={day=it;datePicker=false})}
 selected?.let{p->val personal=selectedUploader.isNotBlank();ActivityPhotoDetails(api,id,p,photos=if(personal)personalRows else rows,hasMore=if(personal)personalCursor!=null else cursor!=null,onMore={
  if(personal){val uploader=selectedUploader;val before=personalCursor;if(before!=null){val r=api.call("/activities/$id/photos?includeVideo=1&uploaderId=$uploader&before=${java.net.URLEncoder.encode(before,"UTF-8")}");val fresh=jsonRows(r.getJSONArray("items"));check(selectedUploader==uploader&&fresh.all{it.getString("uploaderId")==uploader}){"上传人筛选条件已变化"};personalRows=(personalRows+fresh).distinctBy{it.getString("photoId")};personalCursor=if(r.isNull("nextCursor"))null else r.getString("nextCursor")};personalRows}
  else{val requestPath=path();val before=cursor;if(before!=null){val r=api.call(requestPath+"&before=${java.net.URLEncoder.encode(before,"UTF-8")}");check(path()==requestPath){"筛选条件已变化"};rows=(rows+jsonRows(r.getJSONArray("items"))).distinctBy{it.getString("photoId")};cursor=if(r.isNull("nextCursor"))null else r.getString("nextCursor")};rows}
 },onClose={selected=null;selectedUploader=""},onRemoved={selected=null;selectedUploader="";revision++})}

 FullPage(activity?.optString("title")?:"活动相册",onClose,actions={if(activity?.optBoolean("canManage")==true&&activity?.optBoolean("cancelled")!=true)TextButton({activity?.let(onEdit)}){Text("编辑")};TextButton({info=true},enabled=activity!=null){Text("介绍")}}){Column(Modifier.fillMaxSize()){
  activity?.let{a->Text(activityDateRange(a.getString("startDate"),a.getString("endDate"))+" · ${a.getInt("photoCount")} 张照片 · ${a.optInt("videoCount")} 个视频",Modifier.padding(horizontal=16.dp,vertical=10.dp),fontSize=14.sp,color=OaPalette.TextSub,maxLines=1)}
  Row(Modifier.padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(!mine,{mine=false},label={Text("全部")},colors=FilterChipDefaults.filterChipColors(selectedContainerColor=OaPalette.Primary,selectedLabelColor=Color.White));FilterChip(mine,{mine=true},label={Text("我上传的")},colors=FilterChipDefaults.filterChipColors(selectedContainerColor=OaPalette.Primary,selectedLabelColor=Color.White));Spacer(Modifier.weight(1f));TextButton({if(day.isBlank())datePicker=true else day=""},enabled=activity!=null){Text(if(day.isBlank())"按日期"else "$day ×",fontSize=13.sp)}}
  if(error.isNotBlank())Column(Modifier.padding(horizontal=16.dp)){ErrorLine(error);TextButton({revision++}){Text("重新读取")}}
  Box(Modifier.weight(1f).fillMaxWidth()){
   LazyVerticalGrid(GridCells.Fixed(3),Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=12.dp,vertical=6.dp),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
    rows.groupBy{it.getString("photoDate")}.forEach{(date,photos)->
     item(key="day-$date",span={GridItemSpan(3)}){Text(date,Modifier.padding(top=12.dp,bottom=6.dp),fontSize=18.sp,fontWeight=FontWeight.SemiBold)}
     items(photos,key={it.getString("photoId")}){p->Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(5.dp)).clickable{selectedUploader="";selected=p}.semantics{contentDescription="查看活动文件：${p.getString("photoId")}"}){ActivityPhotoThumbnail(api,id,p,Modifier.fillMaxSize());Text(p.getString("uploaderName")+"上传",fontSize=13.sp,color=Color.White,maxLines=1,modifier=Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha=.5f)).clickable(enabled=!openingUploader){openUploader(p)}.semantics{contentDescription="只看${p.getString("uploaderName")}上传的内容"}.heightIn(min=44.dp).padding(horizontal=4.dp,vertical=8.dp))}}
    }
    if(cursor!=null)item(span={GridItemSpan(3)}){TextButton({if(!more)scope.launch{more=true;try{val requestPath=path();val r=api.call(requestPath+"&before=${java.net.URLEncoder.encode(cursor,"UTF-8")}");if(path()!=requestPath)return@launch;rows=(rows+jsonRows(r.getJSONArray("items"))).distinctBy{it.getString("photoId")};cursor=if(r.isNull("nextCursor"))null else r.getString("nextCursor")}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{more=false}}},enabled=!more,modifier=Modifier.fillMaxWidth()){Text(if(more)"正在读取"else "加载更多")}}
   }
   if(loading)CircularProgressIndicator(Modifier.align(Alignment.Center))else if(rows.isEmpty()&&error.isBlank())Text(if(mine)"你还没有上传照片或视频"else "暂无照片或视频",Modifier.align(Alignment.Center).padding(20.dp),fontSize=15.sp,color=OaPalette.TextSub)
  }
  Text("原文件保存 · 可查看和下载",Modifier.align(Alignment.CenterHorizontally).padding(vertical=6.dp),fontSize=13.sp,color=OaPalette.TextSub)
  Button({upload=true},enabled=activity!=null&&activity?.optBoolean("cancelled")!=true,modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp).heightIn(min=48.dp),shape=RoundedCornerShape(8.dp)){Text(if(activity?.optBoolean("cancelled")==true)"活动已取消"else "上传照片或视频",fontSize=17.sp)}
 }}
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ActivityDatePicker(value:String,min:String?=null,max:String?=null,onDismiss:()->Unit,onSelected:(String)->Unit){
 val selected=runCatching{LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()}.getOrNull();val state=rememberDatePickerState(initialSelectedDateMillis=selected,selectableDates=object:SelectableDates{override fun isSelectableDate(utcTimeMillis:Long):Boolean{val day=Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().toString();return (min==null||day>=min)&&(max==null||day<=max)}})
 DatePickerDialog(onDismissRequest=onDismiss,confirmButton={TextButton({state.selectedDateMillis?.let{onSelected(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())}},enabled=state.selectedDateMillis!=null){Text("确定")}},dismissButton={TextButton(onDismiss){Text("取消")}}){DatePicker(state,title={Text("选择日期",Modifier.padding(16.dp))})}
}
@Composable fun ActivityPhotoUpload(api:ArchiveApi,me:Member,a:JSONObject,onClose:()->Unit){
 val context=LocalContext.current;val aid=a.getString("activityId");val store=remember{ActivityPhotoStore(context)};var rows by remember{mutableStateOf<List<ActivityPhotoDraft>>(emptyList())};var fallback by rememberSaveable{mutableStateOf(activityDefaultDay(a.getString("startDate"),a.getString("endDate")))};var gallery by remember{mutableStateOf(false)};var dateTarget by remember{mutableStateOf("")};var preparing by remember{mutableStateOf(true)};var busy by remember{mutableStateOf(false)};var current by remember{mutableStateOf("")};var progress by remember{mutableStateOf<Float?>(0f)};var completed by remember{mutableIntStateOf(0)};var error by remember{mutableStateOf("")};val scope=rememberCoroutineScope()
 suspend fun reload(){try{rows=withContext(Dispatchers.IO){store.list(me.id,aid)}}catch(e:CancellationException){throw e}catch(e:Exception){error="待上传记录读取失败："+friendly(e)}}
 LaunchedEffect(me.id,aid){try{reload()}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{preparing=false}}
 if(dateTarget.isNotBlank()){val row=rows.firstOrNull{it.file.id==dateTarget};ActivityDatePicker(row?.photoDate?:fallback,a.getString("startDate"),a.getString("endDate"),onDismiss={dateTarget=""},onSelected={date->if(row==null)fallback=date else {scope.launch{preparing=true;try{withContext(Dispatchers.IO){store.save(row.copy(photoDate=date))};reload()}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{preparing=false}}};dateTarget=""})}
 if(gallery)MediaGallery(maxSelection=(20-rows.size).coerceAtLeast(1),confirmLabel="选择",originals=true,onDismiss={gallery=false},onChosen={uris->gallery=false;scope.launch{preparing=true;error="";try{for(uri in uris){require(api.member?.id==me.id);store.attach(me.id,aid,uri,a.getString("startDate"),a.getString("endDate"),fallback)}}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{reload();preparing=false}}})
 FullPage("上传活动照片或视频",onClose={if(!busy&&!preparing)onClose()}){Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
  Text("上传原文件，不压缩",fontSize=20.sp,fontWeight=FontWeight.SemiBold);Text("优先使用照片拍摄日期。视频及缺少拍摄日期的照片使用下方日期，可逐项修改。",fontSize=14.sp,color=OaPalette.TextSub)
  TextButton({dateTarget="fallback"},enabled=!busy&&!preparing){Text("默认归入：$fallback")}
  if(completed>0)Text("已上传 $completed 项",color=OaPalette.Primary)
  ErrorLine(error)
  if(preparing)LinearProgressIndicator(Modifier.fillMaxWidth())
  LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
   items(rows,key={it.file.id}){d->Card(colors=CardDefaults.cardColors(containerColor=Color.White)){
    Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(d.file.name,fontSize=15.sp,maxLines=2);Text(Rules.bytes(d.file.bytes),fontSize=13.sp,color=OaPalette.TextSub);if(d.photoId.isBlank())TextButton({dateTarget=d.file.id},enabled=!busy){Text(d.photoDate,fontSize=14.sp)}else Text(d.photoDate,fontSize=14.sp)}
     if(current==d.file.id){if(progress==null)CircularProgressIndicator(Modifier.size(28.dp),strokeWidth=2.dp)else CircularProgressIndicator(progress={progress!!},modifier=Modifier.size(28.dp),strokeWidth=2.dp)}else TextButton({scope.launch{preparing=true;try{withContext(Dispatchers.IO){store.discard(d)};reload()}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{preparing=false}}},enabled=!busy&&!preparing){Text("移除")}
    }
   }}
  }
  OutlinedButton({gallery=true},enabled=!busy&&!preparing&&rows.size<20,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("选择照片或视频（${rows.size}/20）")}
  Button({scope.launch{busy=true;error="";try{for(d in rows.toList()){check(api.member?.id==me.id){"登录身份已变化"};current=d.file.id;progress=0f;api.uploadActivityPhoto(d){value->scope.launch{progress=value}};withContext(Dispatchers.IO){store.discard(d)};completed++;reload()};current=""}catch(e:CancellationException){throw e}catch(e:Exception){error="${friendly(e)}，未完成的文件已保留，可重试。";reload()}finally{busy=false;current=""}}},enabled=rows.isNotEmpty()&&!busy&&!preparing,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(busy)"正在上传"else if(error.isNotBlank())"重试上传"else "上传 ${rows.size} 项")}
  if(busy)Text("请等待文件归档完成",fontSize=13.sp,color=OaPalette.TextSub)
 }}
}
@Composable fun ActivityPhotoDetails(api:ArchiveApi,aid:String,initial:JSONObject,photos:List<JSONObject> = listOf(initial),hasMore:Boolean=false,onMore:suspend ()->List<JSONObject> = {photos},onClose:()->Unit,onRemoved:()->Unit){
 val context=LocalContext.current;val scope=rememberCoroutineScope();var selectedId by remember{mutableStateOf(initial.getString("photoId"))};val p=photos.firstOrNull{it.getString("photoId")==selectedId}?:initial;val video=albumVideo(p);var playing by remember(selectedId){mutableStateOf(false)};val index=photos.indexOfFirst{it.getString("photoId")==selectedId}.coerceAtLeast(0)
 var compatible by remember(selectedId){mutableStateOf(false)};var file by remember(selectedId){mutableStateOf<File?>(null)};var bitmap by remember(selectedId){mutableStateOf<Bitmap?>(null)};var error by remember(selectedId){mutableStateOf("")};var retry by remember(selectedId){mutableIntStateOf(0)};var busy by remember(selectedId){mutableStateOf(true)};var removing by remember{mutableStateOf(false)};var confirm by remember{mutableStateOf(false)};var saved by remember(selectedId){mutableStateOf(false)};var expanded by remember{mutableStateOf(false)};var loadingMore by remember{mutableStateOf(false)};val owner=api.member?.id
 DisposableEffect(file, video) {
  val downloadedVideo = file?.takeIf { video }
  onDispose { downloadedVideo?.delete() }
 }
 val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(p.getString("contentType"))){uri->val source=file;if(uri!=null&&source!=null)scope.launch{try{withContext(Dispatchers.IO){require(api.member?.id==owner){"登录身份已变化"};context.contentResolver.openOutputStream(uri)?.use{output->source.inputStream().use{input->input.copyTo(output)}}?:error("无法保存照片")};saved=true}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}}
 LaunchedEffect(selectedId,retry){
  busy=true;error="";compatible=false
  try{
   val original=api.download(activityAsset(p),{_,_->},false,activityId=aid);ensureActive();file=original
   if(video)return@LaunchedEffect
   // Keep the verified original downloadable even when the device decoder cannot read it.
   val heic=p.getString("contentType") in setOf("image/heic","image/heif")||p.getString("originalName").substringAfterLast('.').lowercase() in setOf("heic","heif")
   val native=if(heic)null else try{decodeArchivedImage(original)}catch(e:CancellationException){throw e}catch(_:Exception){null}
   ensureActive()
   if(native!=null)bitmap=native else{
    val rendered=try{api.download(activityAsset(p),{_,_->},false,activityId=aid,view=true)}catch(e:CancellationException){throw e}catch(_:Exception){api.download(activityAsset(p),{_,_->},false,activityId=aid,preview=true)}
    val image=decodeArchivedImage(rendered)?:throw java.io.IOException("这张照片暂时无法显示，可下载原图或重试")
    ensureActive();bitmap=image;compatible=true
   }
  }catch(e:CancellationException){throw e}catch(e:Exception){error=if(file!=null)"这张照片暂时无法显示，可下载原图或重试"else friendly(e)}finally{busy=false}
 }
 fun move(delta:Int){if(removing||loadingMore)return;val next=index+delta;if(next in photos.indices)selectedId=photos[next].getString("photoId") else if(delta>0&&hasMore)scope.launch{loadingMore=true;try{val all=onMore();if(next in all.indices)selectedId=all[next].getString("photoId")}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{loadingMore=false}}}
 @Composable fun strip(){val state=rememberLazyListState();LaunchedEffect(selectedId){state.animateScrollToItem(index)};Column{LazyRow(state=state,modifier=Modifier.fillMaxWidth().height(76.dp),contentPadding=PaddingValues(8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){items(photos,key={it.getString("photoId")}){photo->val id=photo.getString("photoId");Box(Modifier.size(60.dp).border(if(id==selectedId)3.dp else 1.dp,if(id==selectedId)OaPalette.Primary else Color.LightGray,RoundedCornerShape(5.dp)).padding(3.dp).clip(RoundedCornerShape(3.dp)).clickable(enabled=!removing&&!loadingMore){selectedId=id}.semantics{contentDescription="查看缩略图：${photo.getString("originalName")}"}){ActivityPhotoThumbnail(api,aid,photo,Modifier.fillMaxSize())}}};Text("${index+1} / ${photos.size}"+(if(hasMore)" · 可继续浏览"else ""),fontSize=13.sp,color=OaPalette.TextSub,modifier=Modifier.align(Alignment.CenterHorizontally))}}
 @Composable fun canvas(full:Boolean,modifier:Modifier){
  AlbumPhotoCanvas(bitmap,p.getString("originalName"),busy||loadingMore,selectedId,index>0,index<photos.lastIndex||hasMore,{move(-1)},{move(1)},{if(!full)expanded=true},modifier,
   videoContent=if(video) {{
    ActivityPhotoThumbnail(api,aid,p,Modifier.fillMaxSize())
    if(file!=null&&!busy) Button({expanded=false;playing=true},Modifier.align(Alignment.Center)){Text("播放视频")}
   }} else null)
 }
 if(playing && file!=null)MediaPreview(file!!,activityAsset(p),onClose={playing=false})
 if(confirm)AlertDialog(onDismissRequest={if(!removing)confirm=false},title={Text(if(video)"移除视频"else "移除照片")},text={Text("移除后不再出现在活动相册中。")},confirmButton={TextButton({val target=selectedId;scope.launch{removing=true;try{api.call("/activities/$aid/photos/$target","DELETE",JSONObject().put("clientRequestId",UUID.randomUUID().toString()));onRemoved()}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{removing=false}}},enabled=!removing){Text("移除")}},dismissButton={TextButton({confirm=false},enabled=!removing){Text("取消")}})
 if(expanded)SafeDialog({expanded=false}){Surface(color=Color.Black,modifier=Modifier.fillMaxSize()){Column{TextButton({expanded=false}){Text("关闭大图",color=Color.White)};canvas(true,Modifier.weight(1f).fillMaxWidth());strip()}}}
 FullPage(if(video)"活动视频"else "活动照片",onClose){Column(Modifier.fillMaxSize()){
  Column(Modifier.padding(horizontal=16.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){Text(p.getString("uploaderName")+"上传 · "+p.getString("photoDate"),fontSize=16.sp);Text("上传于 "+Rules.displayTime(p.optString("uploadedAt")),fontSize=13.sp,color=OaPalette.TextSub)}
  canvas(false,Modifier.weight(1f).fillMaxWidth());strip()
  Column(Modifier.padding(horizontal=16.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){Text(p.getString("originalName")+" · "+Rules.bytes(p.getLong("byteSize")),fontSize=13.sp,color=OaPalette.TextSub,maxLines=2);if(compatible)Text("兼容预览 · 下载仍为原图",fontSize=13.sp,color=OaPalette.TextSub);ErrorLine(error);if(saved)Text("原图已保存",color=OaPalette.Primary);if(error.isNotBlank())TextButton({retry++}){Text("重新读取原图")};Button({save.launch(p.getString("originalName"))},enabled=file!=null&&!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(video)"下载原视频"else "下载原图")};if(p.optBoolean("canDelete"))TextButton({confirm=true},enabled=!removing){Text(if(video)"移除视频"else "移除照片",color=MaterialTheme.colorScheme.error)}}
 }}
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun AlbumPhotoCanvas(bitmap:Bitmap?,name:String,busy:Boolean,id:String,previous:Boolean,next:Boolean,onPrevious:()->Unit,onNext:()->Unit,onExpand:()->Unit,modifier:Modifier,videoContent:(@Composable BoxScope.()->Unit)?=null){
 var scale by remember(id){mutableFloatStateOf(1f)};var offset by remember(id){mutableStateOf(androidx.compose.ui.geometry.Offset.Zero)}
 val transform=rememberTransformableState{zoom,pan,_->scale=(scale*zoom).coerceIn(1f,5f);offset=if(scale==1f)androidx.compose.ui.geometry.Offset.Zero else offset+pan}
 Box(modifier.background(Color(0xFFE5E9EE)).clipToBounds(),contentAlignment=Alignment.Center){
  bitmap?.let{Image(it.asImageBitmap(),name,Modifier.fillMaxSize().transformable(transform).combinedClickable(onClick=onExpand,onDoubleClick={scale=if(scale>1f)1f else 2.5f;offset=androidx.compose.ui.geometry.Offset.Zero}).graphicsLayer{scaleX=scale;scaleY=scale;translationX=offset.x;translationY=offset.y},contentScale=ContentScale.Fit)}
  videoContent?.invoke(this)
  if(busy)CircularProgressIndicator()else if(bitmap==null&&videoContent==null)Text("本机暂不支持预览，可下载原图",Modifier.padding(40.dp),fontSize=14.sp)
  TextButton(onPrevious,enabled=previous&&!busy,modifier=Modifier.align(Alignment.CenterStart).size(48.dp,56.dp).background(Color.Black.copy(alpha=.4f)).semantics{contentDescription="上一张照片"}){Text("‹",fontSize=32.sp,color=if(previous)Color.White else Color.Gray)}
  TextButton(onNext,enabled=next&&!busy,modifier=Modifier.align(Alignment.CenterEnd).size(48.dp,56.dp).background(Color.Black.copy(alpha=.4f)).semantics{contentDescription="下一张照片"}){Text("›",fontSize=32.sp,color=if(next)Color.White else Color.Gray)}
 }
}
