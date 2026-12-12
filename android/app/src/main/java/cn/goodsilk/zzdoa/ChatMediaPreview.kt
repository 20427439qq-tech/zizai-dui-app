package cn.goodsilk.zzdoa

import android.content.Context
import android.net.Uri
import android.widget.VideoView
import android.widget.MediaController
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File

data class ChatVisualMedia(val name:String,val kind:String,val duration:Long,val width:Int,val height:Int,val sourceDurationLabel:String="")
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatMediaPreview(media:ChatVisualMedia,bitmap:android.graphics.Bitmap?,error:String,availableWidth:Float,onLongPress:(()->Unit)?=null,onOpen:()->Unit){
    val bounds=chatPreviewBounds(bitmap?.width?:media.width,bitmap?.height?:media.height,availableWidth)
    Box(Modifier.size(bounds.width.dp,bounds.height.dp).clip(RoundedCornerShape(6.dp)).background(if(media.kind=="video")Color.Black else Color(0xFFE7EAED)).semantics{contentDescription="查看附件：${media.name}"}.combinedClickable(onClick=onOpen,onLongClick=onLongPress)){
        bitmap?.let{Image(it.asImageBitmap(),media.name,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)}
        if(media.kind=="video"){
            Canvas(Modifier.size(40.dp).align(Alignment.Center)){
                drawCircle(Color.Black.copy(alpha=.2f));drawCircle(Color.White,style=Stroke(1.5.dp.toPx()))
                val triangle=Path().apply{moveTo(size.width*.40f,size.height*.28f);lineTo(size.width*.71f,size.height*.50f);lineTo(size.width*.40f,size.height*.72f);close()};drawPath(triangle,Color.White)
            }
            Text(chatVideoDisplayDuration(media.duration,media.sourceDurationLabel),fontSize=14.sp,color=Color.White,modifier=Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha=.35f),RoundedCornerShape(3.dp)).padding(horizontal=3.dp))
        }else if(bitmap==null&&error.isBlank())Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator(Modifier.size(22.dp),strokeWidth=2.dp)}
        if(error.isNotBlank())Text(error,fontSize=13.sp,color=Color.White,modifier=Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Color.Black.copy(alpha=.7f)).padding(6.dp),maxLines=3)
    }
}
