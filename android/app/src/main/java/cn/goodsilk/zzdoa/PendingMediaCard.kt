package cn.goodsilk.zzdoa

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import java.io.File

/** Visual progress is a ring only. Stage and measured fraction remain accessible to screen readers. */
@Composable internal fun MediaProgressRing(transfer:MediaTransfer,modifier:Modifier=Modifier){
 Box(modifier.size(44.dp).background(Color.Black.copy(alpha=.35f),RoundedCornerShape(22.dp)).semantics{contentDescription=transfer.stage.label;stateDescription=transfer.fraction?.let{"${(it*100).toInt()}%"}?:"处理中"},contentAlignment=Alignment.Center){
  if(transfer.fraction==null)CircularProgressIndicator(Modifier.size(34.dp),color=Color.White,strokeWidth=3.dp)
  else CircularProgressIndicator(progress={transfer.fraction.coerceIn(0f,1f)},modifier=Modifier.size(34.dp),color=Color.White,trackColor=Color.White.copy(alpha=.3f),strokeWidth=3.dp)
 }
}
@Composable internal fun PendingMediaCard(file:DraftFile,transfer:MediaTransfer?,failed:Boolean=false,onRemove:(()->Unit)?=null){
 var preview by remember(file.id){mutableStateOf<PreparedChatPreview?>(null)}
 var bitmap by remember(file.id){mutableStateOf<Bitmap?>(null)}
 LaunchedEffect(file.id){val p=prepareChatPreview(file);preview=p;try{bitmap=p?.thumbnail?.let{withContext(Dispatchers.IO){BitmapFactory.decodeFile(it.path)}}}finally{p?.thumbnail?.let{File(it.path).delete()}}}
 if(localMediaKind(file)!="file"){
  val bounds=chatPreviewBounds(bitmap?.width?:preview?.width?:0,bitmap?.height?:preview?.height?:0,260f)
  Box(Modifier.size(bounds.width.dp,bounds.height.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF333333)).semantics{contentDescription="待发送附件：${file.name}"}){
   bitmap?.let{Image(it.asImageBitmap(),file.name,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)}
   if(localMediaKind(file)=="video")Text(chatVideoDuration(preview?.durationMillis?:0),Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha=.35f),RoundedCornerShape(3.dp)).padding(horizontal=3.dp),color=Color.White,fontSize=14.sp)
   if(transfer!=null&&transfer.stage!=TransferStage.Failed)MediaProgressRing(transfer,Modifier.align(Alignment.Center))
   if(failed)Text("发送失败，可重试",Modifier.align(Alignment.Center).background(Color.Black.copy(alpha=.65f)).padding(8.dp),color=Color.White,fontSize=14.sp)
   if(onRemove!=null)TextButton(onRemove,Modifier.align(Alignment.TopEnd)){Text("移除",color=Color.White,fontSize=13.sp)}
  }
 }else Row(verticalAlignment=Alignment.CenterVertically){Text(file.name,Modifier.weight(1f),fontSize=14.sp);if(transfer!=null)MediaProgressRing(transfer);if(onRemove!=null)TextButton(onRemove){Text("移除")}}
}
