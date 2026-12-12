package cn.goodsilk.zzdoa

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable private fun ChatInfoRow(label:String,value:String="",onClick:(()->Unit)?=null){
 Row(Modifier.fillMaxWidth().background(Color.White).then(if(onClick!=null)Modifier.clickable(onClick=onClick)else Modifier).padding(horizontal=16.dp,vertical=17.dp),verticalAlignment=Alignment.CenterVertically){Text(label,fontSize=16.sp,modifier=Modifier.weight(1f));if(value.isNotBlank())Text(value,fontSize=14.sp,color=OaPalette.TextSub);if(onClick!=null)Text("  ›",fontSize=22.sp,color=OaPalette.TextSub)}
}
/** The number is part of the avatar graphic; the accessible full name below still follows font scaling. */
@Composable internal fun GroupInfoAvatar(name:String,number:String,size:Int=44){
 if(number=="AI"&&isDoraemonDisplayName(name)){DoraemonAvatarImage(Modifier.size(size.dp).clip(RoundedCornerShape(8.dp)));return}
 val fontScale=LocalDensity.current.fontScale
 val ratio=size/44f
 Box(Modifier.size(size.dp).background(OaPalette.Primary,RoundedCornerShape(8.dp)).semantics{contentDescription="头像：$name"}){
  Text(name.takeLast(2),Modifier.align(Alignment.BottomCenter).padding(bottom=(3*ratio).dp),fontSize=(16f*ratio/fontScale).sp,lineHeight=(19f*ratio/fontScale).sp,color=Color.White,maxLines=1,softWrap=false)
  if(number.isNotBlank())Text(number,Modifier.align(Alignment.TopStart).padding(start=(3*ratio).dp,top=ratio.dp).widthIn(max=(38*ratio).dp),fontSize=(12f*ratio/fontScale).sp,lineHeight=(14f*ratio/fontScale).sp,color=Color.White,maxLines=1,softWrap=false,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
 }
}
class GroupChatInfoState {
 var data by mutableStateOf<JSONObject?>(null)
 val scroll = LazyListState()
}
@Composable fun GroupChatInfoPage(api:ArchiveApi,me:Member,id:String,demo:Boolean,state:GroupChatInfoState,onClose:()->Unit,onSearch:(String)->Unit,onFavorites:()->Unit,onCode:()->Unit,onPeer:(String,String)->Unit,homework:@Composable ()->Unit){
 var data by state::data;var failure by remember(id){mutableStateOf("")};var retry by remember(id){mutableIntStateOf(0)};var busy by remember(id){mutableStateOf(false)};var announcementOpen by remember(id){mutableStateOf(false)};var editing by remember(id){mutableStateOf(false)};var draft by remember(id){mutableStateOf("")};val scope=rememberCoroutineScope()
 LaunchedEffect(id,retry){failure="";try{if(demo)throw IllegalStateException("演示不读取真实群资料");data=api.call("/social/groups/$id");failure=""}catch(e:CancellationException){throw e}catch(e:Exception){failure=friendly(e)}}
 val details=data;val members=remember(details){sortedChatInfoMembers(details?.let{jsonRows(it.optJSONArray("members"))}.orEmpty(),{it.optBoolean("isBot")},{it.optString("studentNo")})};val admin=data?.optString("role") in listOf("owner","admin")
 if(announcementOpen){FullPage("群公告",{if(!busy){announcementOpen=false;editing=false}},centerTitle=true){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
  if(editing)OutlinedTextField(draft,{draft=it.take(4000)},Modifier.fillMaxWidth().heightIn(min=200.dp),label={Text("群公告")})else Text(data?.optString("announcement").orEmpty().ifBlank{"暂无群公告"},fontSize=17.sp)
  ErrorLine(failure)
  if(admin)if(editing)Button({if(!busy){busy=true;scope.launch{try{val d=data?:return@launch;api.call("/social/groups/$id","PATCH",requestData().put("operation","update").put("revision",d.getInt("revision")).put("name",d.getString("name")).put("announcement",draft));data=api.call("/social/groups/$id");editing=false;failure=""}catch(e:CancellationException){throw e}catch(e:Exception){failure=friendly(e)}finally{busy=false}}}},enabled=!busy){Text(if(busy)"保存中…"else "保存公告")}else TextButton({draft=data?.optString("announcement").orEmpty();editing=true}){Text("编辑公告")}
 }}
 return}
 FullPage("聊天信息",onClose,centerTitle=true){LazyColumn(Modifier.fillMaxSize().background(Color(0xFFF0F0F0)),state=state.scroll,contentPadding=PaddingValues(bottom=24.dp)){
  if(details==null||failure.isNotBlank())item{Column(Modifier.padding(16.dp)){if(failure.isBlank())CircularProgressIndicator()else{ErrorLine(failure);TextButton({retry++}){Text("重新读取")}}}}
  if(details!=null){
   items(members.chunked(5)){row ->
    Row(Modifier.fillMaxWidth().background(Color.White).padding(horizontal=12.dp,vertical=10.dp)){
     repeat(5){index ->
      Box(Modifier.weight(1f),contentAlignment=Alignment.TopCenter){
       row.getOrNull(index)?.let{m ->
        Column(Modifier.clickable(enabled=m.getString("memberId")!=me.id&&!busy){
         if(!busy){busy=true;scope.launch{failure="";try{val chat=api.call("/social/conversations","POST",requestData().put("memberId",m.getString("memberId")));onPeer(chat.getString("conversationId"),m.getString("name"))}catch(e:CancellationException){throw e}catch(e:Exception){failure=friendly(e)}finally{busy=false}}}
        },horizontalAlignment=Alignment.CenterHorizontally){
         GroupInfoAvatar(m.getString("name"),if(m.optBoolean("isBot"))"AI"else m.optString("studentNo"))
         Text(m.getString("name"),Modifier.padding(top=6.dp),fontSize=13.sp,textAlign=TextAlign.Center,maxLines=2)
        }
       }
      }
     }
    }
   }
   item{Text("${members.count{!it.optBoolean("isBot")}} 位队友 · ${members.count{it.optBoolean("isBot")}} 位 AI",Modifier.fillMaxWidth().background(Color.White).padding(12.dp),fontSize=13.sp,color=OaPalette.TextSub,textAlign=TextAlign.Center);Spacer(Modifier.height(10.dp))}
   item{ChatInfoRow("群聊名称",details.optString("name"));HorizontalDivider(color=OaPalette.Line);ChatInfoRow("群公告",if(details.optString("announcement").isBlank())"暂无"else "查看"){failure="";announcementOpen=true};Spacer(Modifier.height(10.dp))}
   item{ChatInfoRow("查找聊天内容"){onSearch("all")};HorizontalDivider(color=OaPalette.Line);ChatInfoRow("图片、视频与文件"){onSearch("image")};HorizontalDivider(color=OaPalette.Line);ChatInfoRow("按编号定位消息"){onCode()};Spacer(Modifier.height(10.dp))}
   item{ChatInfoRow("我的收藏"){onFavorites()};HorizontalDivider(color=OaPalette.Line);Box(Modifier.fillMaxWidth().background(Color.White).padding(4.dp)){homework()}}
  }
 }}
}
