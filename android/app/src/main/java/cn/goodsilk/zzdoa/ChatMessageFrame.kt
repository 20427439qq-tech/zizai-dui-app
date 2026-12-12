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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class ChatBubbleChrome { Text, File, Media }
private val chatAvatarColors=listOf(Color(0xFF1F4E8C),Color(0xFF2E6E4E),Color(0xFF8C5A1F),Color(0xFF6E2E5A),Color(0xFF1F5E8C),Color(0xFF5A3A8C))
fun chatReceipt(count:Int?,group:Boolean):String?=count?.let{if(it<=0)"○"else if(group)it.toString()else "✓"}
fun <T> mergeChatRows(older:List<T>,fresh:List<T>,key:(T)->String,sequence:(T)->Int,time:((T)->Long)?=null,sourceOrder:((T)->Int)?=null):List<T> {
    val rows=(older+fresh).associateBy(key).values
    if(time==null)return rows.sortedBy(sequence)
    data class TimedRow<T>(val row:T,val at:Long,val order:Int,val seq:Int)
    return rows.map{row->val seq=sequence(row);TimedRow(row,time(row),sourceOrder?.invoke(row)?:seq,seq)}
        .sortedWith(compareBy<TimedRow<T>>{it.at}.thenBy{it.order}.thenBy{it.seq}).map{it.row}
}
@Composable private fun ChatAiBadge(modifier:Modifier=Modifier){Box(modifier.background(OaPalette.Primary,RoundedCornerShape(3.dp)).padding(horizontal=2.dp)){Text("AI",fontSize=8.sp,color=Color.White)}}
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatMessageFrame(mine:Boolean,name:String,virtual:Boolean,selected:Boolean,onAvatar:()->Unit,chrome:ChatBubbleChrome=ChatBubbleChrome.Text,readCount:Int?=null,group:Boolean=false,onLongPress:(()->Unit)?=null,onClick:()->Unit={},avatarLabel:String?=null,content:@Composable ColumnScope.()->Unit){
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val receipt=if(mine)chatReceipt(readCount,group)else null
        val maxBubble=(maxWidth-(if(receipt!=null)76.dp else 52.dp)).coerceAtLeast(100.dp)
        val avatar:@Composable ()->Unit={
            Box(Modifier.size(36.dp).background(if(virtual)chatAvatarColors[(name.hashCode() and Int.MAX_VALUE)%chatAvatarColors.size]else Color.Transparent,RoundedCornerShape(9.dp)).clickable(onClick=onAvatar).semantics{contentDescription=if(mine)"本人头像"else "与${name.removeSuffix(" · AI")}私聊"},contentAlignment=Alignment.Center){if(virtual&&isDoraemonDisplayName(name))DoraemonAvatarImage(Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)))else if(!virtual)GroupInfoAvatar(name,avatarLabel.orEmpty(),36)else Text(avatarLabel?:name.take(1),fontSize=18.sp,color=Color.White);if(virtual)ChatAiBadge(Modifier.align(Alignment.TopEnd).offset(x=3.dp,y=(-3).dp))}
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=if(mine)Arrangement.End else Arrangement.Start,verticalAlignment=Alignment.Top){
            if(!mine){avatar();Spacer(Modifier.width(8.dp))}
            if(receipt!=null&&chrome==ChatBubbleChrome.Text)ChatReadReceipt(readCount!!,group,Modifier.align(Alignment.Bottom).padding(end=8.dp,bottom=6.dp))
            Column(Modifier.widthIn(max=maxBubble),horizontalAlignment=if(mine)Alignment.End else Alignment.Start){
                if(!mine)Text(name,color=Color(0xFF343A40),fontSize=13.sp,modifier=Modifier.padding(bottom=4.dp),maxLines=1)
                val bubbleColor=if(chrome==ChatBubbleChrome.Media)Color.Transparent else if(selected)OaPalette.PrimarySoft else if(chrome==ChatBubbleChrome.File)Color.White else if(mine)Color(0xFFCBE8FC)else Color.White
                Column(Modifier.widthIn(min=40.dp,max=maxBubble).drawBehind{if(chrome!=ChatBubbleChrome.Media){val edge=if(mine)size.width else 0f;val tip=if(mine)edge+5.dp.toPx()else -5.dp.toPx();val tail=Path().apply{moveTo(edge,10.dp.toPx());lineTo(tip,15.dp.toPx());lineTo(edge,21.dp.toPx());close()};drawPath(tail,bubbleColor)}}.then(if(onLongPress!=null)Modifier.combinedClickable(onClick=onClick,onLongClick=onLongPress)else Modifier).background(bubbleColor,RoundedCornerShape(topStart=if(mine)12.dp else 3.dp,topEnd=if(mine)3.dp else 12.dp,bottomStart=12.dp,bottomEnd=12.dp)),horizontalAlignment=if(mine)Alignment.End else Alignment.Start){
                    CompositionLocalProvider(LocalAttachmentReceipt provides if(receipt!=null&&chrome!=ChatBubbleChrome.Text)AttachmentReceipt(readCount!!,group)else null){content()}
                }
            }
            if(mine){Spacer(Modifier.width(8.dp));avatar()}
        }
    }
}

internal data class AttachmentReceipt(val count:Int,val group:Boolean)
internal val LocalAttachmentReceipt=staticCompositionLocalOf<AttachmentReceipt?>{null}
@Composable internal fun ChatReadReceipt(count:Int,group:Boolean,modifier:Modifier=Modifier,attachmentName:String?=null){
 Box(modifier.size(14.dp).semantics{contentDescription=attachmentName?.let{"附件回执：$it"}?:if(count==0)"对方未读"else if(group)"${count}人已读"else "对方已读"},contentAlignment=Alignment.Center){
  val tint=if(count==0||group)Color(0xFF58A6D3)else Color(0xFFBFC7CD)
  Canvas(Modifier.fillMaxSize()){
   val stroke=Stroke(width=1.dp.toPx());drawCircle(tint,size.minDimension/2-1.dp.toPx(),style=stroke)
   if(count>0&&!group){val p=Path().apply{moveTo(size.width*.24f,size.height*.50f);lineTo(size.width*.43f,size.height*.69f);lineTo(size.width*.77f,size.height*.32f)};drawPath(p,tint,style=stroke)}
  }
  if(group&&count>0)Text(count.toString(),color=tint,style=androidx.compose.ui.text.TextStyle(fontSize=10.sp,lineHeight=10.sp,platformStyle=androidx.compose.ui.text.PlatformTextStyle(includeFontPadding=false)))
 }
}
