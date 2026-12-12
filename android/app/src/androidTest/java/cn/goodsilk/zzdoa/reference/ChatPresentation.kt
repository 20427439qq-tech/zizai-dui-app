package cn.goodsilk.fangdaoa

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.drawBehind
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

enum class ChatInputPanel { None, Emoji, Attachments }
enum class ChatTool { Smile, Plus, Keyboard, Image, Camera, Video, File, Question }

fun chatMessageIsMine(serverMine:Boolean?,senderId:String,actorId:String):Boolean = serverMine ?: (actorId.isNotBlank()&&senderId==actorId)

fun replaceChatSelection(text:String,start:Int,end:Int,value:String):Pair<String,Int>{
    val from=minOf(start,end).coerceIn(0,text.length);val to=maxOf(start,end).coerceIn(from,text.length)
    return (text.substring(0,from)+value+text.substring(to)) to (from+value.length)
}
fun eraseChatSelection(text:String,start:Int,end:Int):Pair<String,Int>{
    val from=minOf(start,end).coerceIn(0,text.length);val to=maxOf(start,end).coerceIn(from,text.length)
    if(from!=to)return replaceChatSelection(text,from,to,"")
    if(from==0)return text to 0
    val boundary=java.text.BreakIterator.getCharacterInstance().apply{setText(text)}.preceding(from).coerceAtLeast(0)
    return replaceChatSelection(text,boundary,from,"")
}
fun chatMediaCaption(content:String,attachmentLines:List<String>):String{
    if(attachmentLines.isEmpty())return content
    val suffix=attachmentLines.joinToString("\n")
    return if(content.endsWith(suffix))content.removeSuffix(suffix).trimEnd() else content
}
val chatEmojiChoices=listOf("😀","😃","😄","😁","😊","🙂","😂","😉","😍","😘","😎","🤔","😅","😢","😭","😡","👍","👎","👏","🙏","💪","🎉","🌹","❤")

@Composable
fun ChatToolIcon(tool:ChatTool,description:String,modifier:Modifier=Modifier,tint:Color=OaPalette.TextMain){
    Canvas(modifier.semantics{contentDescription=description}){
        val w=size.width;val h=size.height;val stroke=Stroke(width=(w/14f).coerceAtLeast(1.8.dp.toPx()));val c=Offset(w/2,h/2)
        fun line(x:Float,y:Float,x2:Float,y2:Float)=drawLine(tint,Offset(w*x,h*y),Offset(w*x2,h*y2),stroke.width)
        when(tool){
            ChatTool.Question->{drawCircle(tint,w*.43f,c,style=stroke);val p=Path().apply{moveTo(w*.33f,h*.35f);cubicTo(w*.33f,h*.15f,w*.74f,h*.19f,w*.64f,h*.42f);cubicTo(w*.6f,h*.50f,w*.5f,h*.51f,w*.5f,h*.63f)};drawPath(p,tint,style=stroke);drawCircle(tint,w*.035f,Offset(w*.5f,h*.76f))}
            ChatTool.Plus->{drawCircle(tint,w*.43f,c,style=stroke);line(.25f,.5f,.75f,.5f);line(.5f,.25f,.5f,.75f)}
            ChatTool.Smile->{drawCircle(tint,w*.43f,c,style=stroke);drawCircle(tint,w*.045f,Offset(w*.34f,h*.38f));drawCircle(tint,w*.045f,Offset(w*.66f,h*.38f));drawArc(tint,0f,180f,false,Offset(w*.27f,h*.45f),Size(w*.46f,h*.3f),style=stroke)}
            ChatTool.Keyboard->{drawRoundRect(tint,Offset(w*.08f,h*.24f),Size(w*.84f,h*.52f),androidx.compose.ui.geometry.CornerRadius(w*.07f),style=stroke);for(y in listOf(.38f,.51f))for(x in listOf(.26f,.43f,.60f,.77f))drawCircle(tint,w*.018f,Offset(w*x,h*y));line(.30f,.65f,.70f,.65f)}
            ChatTool.Image->{drawRoundRect(tint,Offset(w*.07f,h*.16f),Size(w*.86f,h*.68f),androidx.compose.ui.geometry.CornerRadius(w*.07f),style=stroke);drawCircle(tint,w*.07f,Offset(w*.70f,h*.34f));val p=Path().apply{moveTo(w*.12f,h*.77f);lineTo(w*.35f,h*.45f);lineTo(w*.53f,h*.65f);lineTo(w*.66f,h*.52f);lineTo(w*.89f,h*.77f)};drawPath(p,tint,style=stroke)}
            ChatTool.Camera->{drawRoundRect(tint,Offset(w*.07f,h*.27f),Size(w*.86f,h*.57f),androidx.compose.ui.geometry.CornerRadius(w*.06f),style=stroke);drawRoundRect(tint,Offset(w*.34f,h*.14f),Size(w*.32f,h*.15f),androidx.compose.ui.geometry.CornerRadius(w*.04f),style=stroke);drawCircle(tint,w*.17f,Offset(w*.5f,h*.55f),style=stroke)}
            ChatTool.Video->{drawRoundRect(tint,Offset(w*.06f,h*.24f),Size(w*.6f,h*.52f),androidx.compose.ui.geometry.CornerRadius(w*.08f),style=stroke);val p=Path().apply{moveTo(w*.68f,h*.39f);lineTo(w*.94f,h*.25f);lineTo(w*.94f,h*.75f);lineTo(w*.68f,h*.61f);close()};drawPath(p,tint,style=stroke)}
            ChatTool.File->{val p=Path().apply{moveTo(w*.22f,h*.08f);lineTo(w*.62f,h*.08f);lineTo(w*.82f,h*.28f);lineTo(w*.82f,h*.92f);lineTo(w*.22f,h*.92f);close()};drawPath(p,tint,style=stroke);line(.60f,.1f,.60f,.3f);line(.60f,.3f,.80f,.3f);line(.36f,.49f,.67f,.49f);line(.36f,.66f,.67f,.66f)}
        }
    }
}

@Composable
fun ChatAttachmentPanel(enabled:Boolean,onImage:()->Unit,onCamera:()->Unit,onVideo:()->Unit,onFile:()->Unit,onQuestions:(()->Unit)?=null,imageOnly:Boolean=false){
    Column(Modifier.fillMaxWidth().background(Color(0xFFF1F3F6)).padding(top=20.dp,bottom=24.dp)){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
            (listOf(Triple(ChatTool.Image,"图片",onImage),Triple(ChatTool.Camera,"拍照",onCamera),Triple(ChatTool.Video,"视频",onVideo),Triple(ChatTool.File,"文件",onFile))+if(onQuestions!=null)listOf(Triple(ChatTool.Question,"问题",onQuestions))else emptyList()).filter{!imageOnly||(it.first!=ChatTool.Video&&it.first!=ChatTool.File)}.forEach{(icon,name,action)->
                Column(Modifier.weight(1f).clickable(enabled=enabled,onClick=action).padding(horizontal=5.dp),horizontalAlignment=Alignment.CenterHorizontally){
                    Box(Modifier.size(60.dp).background(Color.White,RoundedCornerShape(16.dp)),contentAlignment=Alignment.Center){ChatToolIcon(icon,name,Modifier.size(30.dp),if(enabled)OaPalette.TextMain else OaPalette.TextSub)}
                    Text(name,fontSize=14.sp,color=OaPalette.TextSub,maxLines=1,softWrap=false,modifier=Modifier.padding(top=8.dp))
                }
            }
        }
    }
}

@Composable
fun ChatEmojiPanel(enabled:Boolean,onEmoji:(String)->Unit,onErase:()->Unit){
    Column(Modifier.fillMaxWidth().background(Color(0xFFF1F3F6)).padding(horizontal=6.dp,vertical=6.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("常用表情",fontSize=14.sp,color=OaPalette.TextSub,modifier=Modifier.weight(1f).padding(start=10.dp));Text("⌫",fontSize=24.sp,modifier=Modifier.size(48.dp).clickable(enabled=enabled,onClick=onErase).wrapContentSize().semantics{contentDescription="删除前一个字符"})}
        chatEmojiChoices.chunked(6).forEach{row->Row(Modifier.fillMaxWidth()){row.forEach{emoji->Box(Modifier.weight(1f).height(40.dp).clickable(enabled=enabled){onEmoji(emoji)},contentAlignment=Alignment.Center){Text(emoji,fontSize=26.sp)}}}}
    }
}

/** The sender badge follows the message edge: own right, other left. */
@Composable
fun ChatMessageFrame(mine:Boolean,name:String,virtual:Boolean,selected:Boolean,onAvatar:()->Unit,chrome:ChatBubbleChrome=ChatBubbleChrome.Text,readCount:Int?=null,group:Boolean=false,content:@Composable ColumnScope.()->Unit){
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val receipt=if(mine)chatReceipt(readCount,group)else null
        val maxBubble=(maxWidth-(if(receipt!=null)76.dp else 52.dp)).coerceAtLeast(100.dp)
        val avatar:@Composable ()->Unit={
            Box(Modifier.size(36.dp).background(if(mine)OaPalette.Primary else OaPalette.AvatarColors[(name.hashCode() and Int.MAX_VALUE)%OaPalette.AvatarColors.size],RoundedCornerShape(9.dp)).clickable(onClick=onAvatar).semantics{contentDescription="消息操作"},contentAlignment=Alignment.Center){Text(name.take(1),fontSize=18.sp,color=Color.White);if(virtual)VirtualIdentityBadge(Modifier.align(Alignment.TopEnd).offset(x=3.dp,y=(-3).dp))}
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=if(mine)Arrangement.End else Arrangement.Start,verticalAlignment=Alignment.Top){
            if(!mine){avatar();Spacer(Modifier.width(8.dp))}
            if(receipt!=null)Box(Modifier.align(Alignment.Bottom).padding(end=8.dp,bottom=6.dp).size(14.dp).semantics{contentDescription=if(readCount==0)"对方未读"else if(group)"${readCount}人已读"else "对方已读"},contentAlignment=Alignment.Center){
                val tint=if(readCount==0||group)Color(0xFF58A6D3)else Color(0xFFBFC7CD)
                Canvas(Modifier.fillMaxSize()){
                    val stroke=Stroke(width=1.dp.toPx());drawCircle(tint,size.minDimension/2-1.dp.toPx(),style=stroke)
                    if(readCount!=null&&readCount>0&&!group){val p=Path().apply{moveTo(size.width*.24f,size.height*.50f);lineTo(size.width*.43f,size.height*.69f);lineTo(size.width*.77f,size.height*.32f)};drawPath(p,tint,style=stroke)}
                }
                if(group&&readCount!=null&&readCount>0)Text(readCount.toString(),color=tint,style=androidx.compose.ui.text.TextStyle(fontSize=10.sp,lineHeight=10.sp,platformStyle=androidx.compose.ui.text.PlatformTextStyle(includeFontPadding=false)))
            }
            Column(Modifier.widthIn(max=maxBubble),horizontalAlignment=if(mine)Alignment.End else Alignment.Start){
                if(!mine)Text(name,color=ChatColors.Person,fontSize=13.sp,modifier=Modifier.padding(bottom=4.dp),maxLines=1)
                val bubbleColor=if(chrome==ChatBubbleChrome.Media)Color.Transparent else if(selected)OaPalette.PrimarySoft else if(chrome==ChatBubbleChrome.File)Color.White else if(mine)Color(0xFFCBE8FC)else Color.White
                Column(Modifier.widthIn(min=40.dp,max=maxBubble).drawBehind{if(chrome!=ChatBubbleChrome.Media){val edge=if(mine)size.width else 0f;val tip=if(mine)edge+5.dp.toPx()else -5.dp.toPx();val tail=Path().apply{moveTo(edge,10.dp.toPx());lineTo(tip,15.dp.toPx());lineTo(edge,21.dp.toPx());close()};drawPath(tail,bubbleColor)}}.background(bubbleColor,RoundedCornerShape(topStart=if(mine)12.dp else 3.dp,topEnd=if(mine)3.dp else 12.dp,bottomStart=12.dp,bottomEnd=12.dp)),content=content)
            }
            if(mine){Spacer(Modifier.width(8.dp));avatar()}
        }
    }
}
