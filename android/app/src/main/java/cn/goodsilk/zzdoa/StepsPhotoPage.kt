package cn.goodsilk.zzdoa

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable internal fun StepsPhotoPage(
 api: ArchiveApi, member: Member, date: String, demo: Boolean,
 readRecord: suspend () -> JSONObject = { api.call("/checkins/steps/photos?date=$date") },
 onClose: () -> Unit,
) {
 val context=LocalContext.current
 val configuration=LocalConfiguration.current
 val activity=context.hostActivity()
 val heightPixels=if(Build.VERSION.SDK_INT>=30 && activity!=null)activity.windowManager.currentWindowMetrics.bounds.height() else context.resources.displayMetrics.heightPixels
 val bars=activity?.window?.decorView?.let{androidx.core.view.ViewCompat.getRootWindowInsets(it)}?.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.systemBars())
 // Compose 1.7 full-screen dialogs can measure beyond their actual Android 15 window.
 // Match the existing gallery: bound content to the host window excluding system bars.
 val pageHeight=if(activity==null)configuration.screenHeightDp.dp else with(LocalDensity.current){(heightPixels-(bars?.top?:0)-(bars?.bottom?:0)).coerceAtLeast(1).toDp()}
 val scope=rememberCoroutineScope()
 val store=remember(api.context){DraftStore(api.context)}
 var draft by remember { mutableStateOf<UploadDraft?>(null) }
 var record by remember { mutableStateOf<JSONObject?>(null) }
 var proof by remember { mutableStateOf<String?>(null) }
 var picker by remember { mutableStateOf(false) }
 var loading by remember { mutableStateOf(false) }
 var error by remember { mutableStateOf("") }
 var preview by remember { mutableStateOf<Pair<Asset,File>?>(null) }
 var revision by remember { mutableIntStateOf(0) }
 DisposableEffect(api.context) {
  val stop=HomeworkUploads.observe(api.context){scope.launch{revision++}}
  onDispose { stop() }
 }
 LaunchedEffect(revision,date,member.id) {
  try {
   draft=withContext(Dispatchers.IO){if(demo)null else store.forTask(member.id,date,"steps")}
   if(!demo){
    do {
     record=readRecord()
     val status=record?.optJSONObject("verification")?.optString("status")
     if(status !in listOf("processing","pending"))break
     kotlinx.coroutines.delay(3500)
    } while(true)
   }
  } catch(e:CancellationException){throw e} catch(e:Exception){error=friendly(e)}
 }
 val batch=draft?.takeIf{it.archivedSubmissionId==null}
 val job=batch?.let{HomeworkUploads.state(api.context,it.id)}
 val active=batch?.let{HomeworkUploads.active(api.context,it.id)}==true
 val qualified=record?.optBoolean("qualified")==true
 val frozen=batch?.stepProofId!=null || job!=null
 val chosen=when {
  frozen -> batch?.stepProofId
  qualified -> ""
  else -> proof ?: batch?.files?.singleOrNull()?.id
 }
 if(picker) MediaGallery(initialMime="image/*",photosOnly=true,maxSelection=5,confirmLabel="选好",onDismiss={picker=false},onChosen={urls->
  picker=false
  scope.launch {
   loading=true;error=""
   try {
    withContext(Dispatchers.IO){
     draft?.takeIf{it.archivedSubmissionId!=null}?.let(store::discard)
     for(uri in urls)store.attach(member.id,date,"steps",uri)
    }
   } catch(e:CancellationException){throw e} catch(e:Exception){error=friendly(e)}
   finally{proof=null;loading=false;revision++}
  }
 })
 else Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=true)) {
  Surface(Modifier.fillMaxWidth().height(pageHeight),color=CheckinPalette.Cream) {
   Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
    TextButton(onClose){Text("返回")}
    Text(if(batch?.files?.isNotEmpty()==true)"上传照片" else "万步及锻炼",style=MaterialTheme.typography.headlineSmall,color=CheckinPalette.Ink)
    Text(date,color=CheckinPalette.Muted)
    if(batch?.files?.isNotEmpty()==true) {
     Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
      Text("已选 ${batch.files.size}/5 张",style=MaterialTheme.typography.titleMedium)
      if(qualified && !frozen)Text("已达标，补充照片无需重新核验")
      else if(!frozen)Text("请选择一张作为步数凭证")
      batch.files.forEach { file ->
       val selected=chosen==file.id
       Card {
        Row(Modifier.fillMaxWidth().clickable(enabled=!qualified && !frozen && !active){proof=file.id}.padding(8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
         if(!qualified || selected)RadioButton(selected,onClick=null,enabled=!frozen && !active)
         StepPhotoImage(Modifier.size(58.dp),if(selected)"步数凭证" else "锻炼照片",file.id){decodeArchivedImage(File(file.path),300)}
         Text(if(selected)"步数凭证" else "锻炼照片")
        }
       }
      }
      if(active)Text(job?.optString("stage").orEmpty())
      ErrorLine(error.ifEmpty { if(job?.optString("status")=="failed")job.optString("stage") else "" })
     }
     Button({
      scope.launch {
       loading=true;error=""
       try {
        val selected=if(frozen)batch else withContext(Dispatchers.IO){store.selectStepProof(batch,requireNotNull(chosen))}
        HomeworkUploads.enqueue(api.context,selected)
       } catch(e:CancellationException){throw e} catch(e:Exception){error=friendly(e)}
       finally { loading=false;revision++ }
      }
     },enabled=!demo && !active && !loading && (chosen!=null || frozen),modifier=Modifier.fillMaxWidth()) {Text(if(job?.optString("status")=="failed")"重试保存" else "保存照片")}
     if(!active && !loading && !frozen)TextButton({scope.launch {withContext(Dispatchers.IO){store.discard(batch)};revision++}}){Text("清除所选照片")}
    } else {
     val photos=jsonRows(record?.optJSONArray("items"))
     Card(Modifier.fillMaxWidth()) {
      Column(Modifier.padding(16.dp)) {
       val status=if(qualified)"✓ 已达标" else when(record?.optJSONObject("verification")?.optString("status")) {"failed"->"✕ 未达标";"pending","processing"->"? 待核验";else->"万步目标 10,000 步"}
       Text(status,color=CheckinPalette.Ink,style=MaterialTheme.typography.titleLarge)
       record?.optInt("steps",-1)?.takeIf{it>=0}?.let{Text("${java.text.NumberFormat.getIntegerInstance().format(it)} 步",style=MaterialTheme.typography.headlineMedium)}
      }
     }
     Text("当天照片",style=MaterialTheme.typography.titleLarge)
     LazyVerticalGrid(GridCells.Fixed(3),Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
      items(photos,key={it.getString("attachmentId")}) { item ->
       val asset=chatAsset(item)
       val label=if(item.optString("role")=="proof")"步数凭证" else "锻炼照片"
       Card(Modifier.clickable{
        if(loading)return@clickable
        scope.launch {
         loading=true;error=""
         try { preview=asset to api.download(asset){_,_->} }
         catch(e:CancellationException){throw e} catch(e:Exception){error=friendly(e)}
         finally{loading=false}
        }
       }) {
        StepPhotoImage(Modifier.fillMaxWidth().aspectRatio(1f),label,asset.id){
         val file=api.download(asset){_,_->}
         try { decodeArchivedImage(file,360) } finally { file.delete() }
        }
        Text(label,Modifier.padding(horizontal=6.dp,vertical=4.dp))
       }
      }
     }
     if(qualified)Text("达标后补照片无需重新核验",color=CheckinPalette.Muted)
     ErrorLine(error)
     Button({picker=true},enabled=!loading && !demo && record!=null,modifier=Modifier.fillMaxWidth()) {Text(if(qualified)"补充照片" else "上传照片")}
    }
   }
  }
 }
 DisposableEffect(preview){val file=preview?.second;onDispose{file?.delete()}}
 preview?.let{(asset,file)->MediaPreview(file,asset,onClose={preview=null})}
}

@Composable private fun StepPhotoImage(modifier:Modifier,label:String,key:String,load:suspend ()->Bitmap?) {
 val bitmap by produceState<Bitmap?>(null,key) {
  try{value=load()}catch(e:CancellationException){throw e}catch(_:Exception){value=null}
 }
 Box(modifier,contentAlignment=Alignment.Center){
  bitmap?.let{Image(it.asImageBitmap(),label,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
   ?: Text("照片",color=CheckinPalette.Muted)
 }
}
