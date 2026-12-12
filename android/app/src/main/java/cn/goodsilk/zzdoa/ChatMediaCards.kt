package cn.goodsilk.zzdoa

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.min

data class ChatPreviewBounds(val width:Float,val height:Float)
/** Fit the original proportions without crop or stretch. */
fun chatPreviewBounds(width:Int,height:Int,availableWidth:Float):ChatPreviewBounds{
    val maxWidth=min(176f,availableWidth.coerceAtLeast(1f));val maxHeight=184f
    if(width<=0||height<=0){val edge=min(140f,maxWidth);return ChatPreviewBounds(edge,edge)}
    val scale=min(maxWidth/width,maxHeight/height)
    return ChatPreviewBounds(width*scale,height*scale)
}
fun chatFileSize(bytes:Long?):String=when{
    bytes==null||bytes<=0->"大小待读取"
    bytes<1024->bytes.toString()+"B"
    bytes<1024*1024->((bytes+1023)/1024).toString()+"KB"
    else->String.format(Locale.ROOT,"%.2fMB",bytes/1048576.0)
}
data class ChatFileIconStyle(val label:String,val rgb:Long)
fun chatFileIconStyle(name:String):ChatFileIconStyle=when(name.substringAfterLast('.',"").lowercase(Locale.ROOT)){
    "doc","docx"->ChatFileIconStyle("W",0xFF305897)
    "xls","xlsx","csv"->ChatFileIconStyle("X",0xFF28754A)
    "ppt","pptx"->ChatFileIconStyle("P",0xFFD56334)
    "pdf"->ChatFileIconStyle("PDF",0xFFC74B46)
    "m4a","mp3","aac","wav","ogg","flac"->ChatFileIconStyle("♪",0xFF4C8E9E)
    "zip","rar","7z"->ChatFileIconStyle("ZIP",0xFFB9923A)
    else->ChatFileIconStyle("?",0xFFF0F0F0)
}
fun chatVideoDuration(duration:Long):String{
    if(duration<=0)return "时长待读取"
    val sec=duration/1000+if(duration%1000>=500)1 else 0
    return if(sec>=3600)String.format(Locale.ROOT,"%d:%02d:%02d",sec/3600,(sec/60)%60,sec%60)
    else String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60)
}
fun chatVideoDisplayDuration(duration:Long,sourceLabel:String=""):String{
 if(!Regex("(?:\\d{1,2}:[0-5]\\d:[0-5]\\d|\\d{1,4}:[0-5]\\d)").matches(sourceLabel))return chatVideoDuration(duration)
 val millis=sourceLabel.split(':').fold(0L){total,n->total*60+n.toLong()}*1000
 return if(duration>0&&millis in 1..86400000&&kotlin.math.abs(millis-duration)<=1000)sourceLabel else chatVideoDuration(duration)
}
@Composable
fun ChatFileTypeIcon(name:String){
    val style=chatFileIconStyle(name)
    Box(Modifier.size(40.dp,50.dp),contentAlignment=Alignment.Center){
        Canvas(Modifier.fillMaxSize()){
            val fold=size.width*.32f
            val paper=Path().apply{moveTo(0f,0f);lineTo(size.width-fold,0f);lineTo(size.width,fold);lineTo(size.width,size.height);lineTo(0f,size.height);close()}
            drawPath(paper,Color(style.rgb))
            val corner=Path().apply{moveTo(size.width-fold,0f);lineTo(size.width-fold,fold);lineTo(size.width,fold);close()}
            drawPath(corner,if(style.label=="?")Color(0xFFDADADA)else Color.Black.copy(alpha=.17f))
        }
        Text(style.label,color=if(style.label=="?")Color(0xFFAAAAAA)else Color.White,fontSize=if(style.label.length==1)24.sp else 13.sp,modifier=Modifier.padding(top=9.dp))
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatFileCard(name:String,sizeLabel:String,onClick:()->Unit,modifier:Modifier=Modifier,mine:Boolean?=null,onLongPress:(()->Unit)?=null){
    Row(modifier.widthIn(max=244.dp).fillMaxWidth().drawBehind{
        if(mine!=null){val edge=if(mine)size.width else 0f;val tip=if(mine)edge+5.dp.toPx()else -5.dp.toPx();drawPath(Path().apply{moveTo(edge,12.dp.toPx());lineTo(tip,17.dp.toPx());lineTo(edge,23.dp.toPx());close()},Color.White)}
    }.background(Color.White,RoundedCornerShape(7.dp)).combinedClickable(onClick=onClick,onLongClick=onLongPress).padding(horizontal=12.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
            Text(chatSearchAnnotated(name,LocalChatSearchKeyword.current),fontSize=16.sp,lineHeight=22.sp,maxLines=2,overflow=TextOverflow.Ellipsis,color=Color(0xFF1D1D1D))
            Text(sizeLabel,fontSize=13.sp,color=Color(0xFF9A9A9A),modifier=Modifier.padding(top=7.dp))
        }
        Spacer(Modifier.width(14.dp));ChatFileTypeIcon(name)
    }
}
