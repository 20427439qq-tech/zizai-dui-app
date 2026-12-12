package cn.goodsilk.zzdoa

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.*
import org.json.*

class ChatActionsState {
 var menu by mutableStateOf<JSONObject?>(null)
 var quote by mutableStateOf<JSONObject?>(null)
 var selected by mutableStateOf<Set<String>>(emptySet())
 var selecting by mutableStateOf(false)
 var forwarding by mutableStateOf<List<String>?>(null)
 var deleting by mutableStateOf<List<String>?>(null)
 var recalling by mutableStateOf<JSONObject?>(null)
 var favorites by mutableStateOf(false)
 var searching by mutableStateOf(false)
 var favoriting by mutableStateOf<List<String>?>(null)
 fun choose(m:JSONObject){val id=m.getString("messageId");if(selecting){selected=if(id in selected)selected-id else (selected+id).take(50).toSet()}else menu=m}
 fun clearSelection(){selecting=false;selected=emptySet()}
}
fun readableChatMessage(m:JSONObject):String=m.optString("text").ifBlank{jsonRows(m.optJSONArray("attachments")).joinToString("\n"){it.optString("originalName")}.ifBlank{"附件消息"}}

@Composable fun ChatMessageActionMenu(onAction:(String)->Unit,onDismiss:()->Unit,canRecall:Boolean=false){
 val items=listOf("复制" to null,"编号" to null,"转发" to Icons.Default.Send,"收藏" to Icons.Default.Star,"删除" to Icons.Default.Delete,"多选" to Icons.Default.List,"引用" to Icons.Default.Info)+if(canRecall)listOf("撤回" to Icons.Default.Refresh)else emptyList()
 Popup(Alignment.Center,onDismissRequest=onDismiss,properties=PopupProperties(focusable=true)){
  Column(Modifier.width(280.dp).background(Color(0xFF474747),RoundedCornerShape(8.dp)).padding(horizontal=4.dp,vertical=8.dp).semantics{contentDescription="消息操作菜单"}){
   items.chunked(3).forEachIndexed{index,row->
    Row{row.forEach{(label,icon)->Column(Modifier.width(90.dp).clickable{onDismiss();onAction(label)}.padding(vertical=12.dp),horizontalAlignment=Alignment.CenterHorizontally){if(label=="复制")ComposerIcon(ComposerTool.Copy,Modifier.size(24.dp),Color.White)else if(icon==null)Text("#",fontSize=25.sp,lineHeight=26.sp,color=Color.White,fontWeight=FontWeight.Bold)else Icon(icon,null,tint=Color.White,modifier=Modifier.size(24.dp));Spacer(Modifier.height(7.dp));Text(label,fontSize=14.sp,color=Color.White)}}}
    if(index<2)HorizontalDivider(color=Color(0xFF5A5A5A),thickness=.5.dp)
   }
  }
 }
}

@Composable fun ChatMessageActionsHost(api:ArchiveApi,me:Member,conversationId:String,demo:Boolean,state:ChatActionsState,onChanged:(Set<String>)->Unit,onLocate:(String)->Unit){
 val context=LocalContext.current;val clipboard=LocalClipboardManager.current;val scope=rememberCoroutineScope();var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf("")}
 fun notify(text:String){Toast.makeText(context,text,Toast.LENGTH_SHORT).show()}
 fun runAction(operation:String,ids:List<String>,target:String?=null,onSuccess:()->Unit={}){if(busy)return;busy=true;scope.launch{error="";try{if(demo)throw IllegalStateException("演示不修改真实消息");val b=JSONObject().put("operation",operation).put("messageIds",JSONArray(ids.sorted()));if(target!=null)b.put("targetConversationId",target);val prefs=context.getSharedPreferences("chat_action_requests",0);val key=digest((me.id+conversationId+b.toString()).toByteArray());val requestId=prefs.getString(key,null)?:java.util.UUID.randomUUID().toString().also{check(prefs.edit().putString(key,it).commit())};b.put("clientRequestId",requestId);api.call("/social/conversations/$conversationId/message-actions","POST",b);if(operation=="recall")state.quote=null;prefs.edit().remove(key).commit();if(operation=="hide")onChanged(ids.toSet())else onChanged(emptySet());state.clearSelection();onSuccess();notify(when(operation){"recall"->"已撤回，对应作业已同步更新";"hide"->"已从自己的会话中删除";"forward"->"已转发";"unfavorite"->"已取消收藏";else->"已收藏"})}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}}
 state.favoriting?.let{ids->LaunchedEffect(ids){state.favoriting=null;runAction("favorite",ids)}}
 BackHandler(state.selecting){state.clearSelection()}
 state.menu?.let{m->ChatMessageActionMenu({action->val mid=m.getString("messageId");when(action){
  "复制"->{clipboard.setText(AnnotatedString(readableChatMessage(m)));notify("已复制")}
  "编号"->{val code=m.optString("messageCode");if(code.isNotBlank()){clipboard.setText(AnnotatedString(code));notify("已复制编号 $code")}else notify("此消息编号待读取，请刷新后重试")}
  "转发"->state.forwarding=listOf(mid)
  "收藏"->runAction("favorite",listOf(mid))
  "撤回"->state.recalling=m
  "删除"->state.deleting=listOf(mid)
  "多选"->{state.selecting=true;state.selected=setOf(mid)}
  "引用"->state.quote=m
 }},{state.menu=null},canRecall=m.optBoolean("canRecall")&&runCatching{java.time.Instant.now().isBefore(java.time.Instant.parse(m.getString("recallDeadline")))}.getOrDefault(false))}
 state.recalling?.let{m->AlertDialog(onDismissRequest={if(!busy)state.recalling=null},title={Text("撤回这条消息？")},text={Text("所有人将不再看到原内容。若关联打卡作业，本次上传会从有效作业中移除，可重新上传；重新上传按新的提交时间计算。")},confirmButton={TextButton({runAction("recall",listOf(m.getString("messageId"))){state.recalling=null}},enabled=!busy){Text(if(busy)"撤回中…"else "撤回")}},dismissButton={TextButton({state.recalling=null},enabled=!busy){Text("取消")}})}
 state.deleting?.let{ids->AlertDialog(onDismissRequest={if(!busy)state.deleting=null},title={Text("删除${ids.size}条消息？")},text={Text("仅从你自己的会话中隐藏，其他队友仍可查看，服务器保留原始消息和作业档案。")},confirmButton={TextButton({runAction("hide",ids){state.deleting=null}},enabled=!busy){Text(if(busy)"删除中"else "删除")}},dismissButton={TextButton({state.deleting=null},enabled=!busy){Text("取消")}})}
 state.forwarding?.let{ids->
  var peers by remember{mutableStateOf<List<JSONObject>>(emptyList())};var chats by remember{mutableStateOf<List<JSONObject>>(emptyList())};var target by remember{mutableStateOf<JSONObject?>(null)};var openingTarget by remember{mutableStateOf(false)};var loaded by remember{mutableStateOf(false)};var loadError by remember{mutableStateOf("")};var search by remember{mutableStateOf("")}
  LaunchedEffect(Unit){try{if(!demo){chats=jsonRows(api.call("/social/conversations").getJSONArray("items"));peers=jsonRows(api.call("/social/directory").getJSONArray("members")).filter{it.optBoolean("active")&&it.getString("memberId")!=me.id}};loaded=true}catch(e:CancellationException){throw e}catch(e:Exception){loadError=friendly(e)}}
  FullPage("转发消息",{if(!busy)state.forwarding=null}){Column(Modifier.fillMaxSize()){
   Text("已选 ${ids.size} 条 · 选择接收会话",Modifier.padding(16.dp),fontSize=16.sp)
   OutlinedTextField(search,{search=it},Modifier.fillMaxWidth().padding(horizontal=16.dp),placeholder={Text("搜索队友姓名")},singleLine=true)
   if(loadError.isNotBlank())ErrorLine(loadError)
   if(!loaded&&loadError.isBlank())LinearProgressIndicator(Modifier.fillMaxWidth())
   LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(12.dp)){
    items(chats.filter{it.optString("kind")=="group"&&it.optString("name").contains(search)}){c->TextButton({target=c},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(c.optString("name"),fontSize=17.sp)}}
    items(peers.filter{it.optString("name").contains(search)}){p->TextButton({target=p},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(p.getString("name"),fontSize=17.sp)}}
    if(loaded&&peers.isEmpty()&&chats.isEmpty())item{Text(if(demo)"演示不读取或转发真实消息"else "暂无可转发的会话",Modifier.padding(16.dp))}
   }
  }}
  target?.let{to->AlertDialog(onDismissRequest={if(!busy)target=null},title={Text("转发给${to.getString("name")}？")},text={Text("将发送${ids.size}条消息及其中的图片、视频和文件。")},confirmButton={TextButton({if(!busy&&!openingTarget){openingTarget=true;scope.launch{try{val tid=if(to.has("conversationId"))to.getString("conversationId")else api.call("/social/conversations","POST",requestData().put("memberId",to.getString("memberId"))).getString("conversationId");runAction("forward",ids,tid){state.forwarding=null;target=null}}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{openingTarget=false}}}},enabled=!busy&&!openingTarget){Text("转发")}},dismissButton={TextButton({target=null},enabled=!busy){Text("取消")}})}
 }
 if(state.favorites){var rows by remember{mutableStateOf<List<JSONObject>>(emptyList())};var loaded by remember{mutableStateOf(false)};var failure by remember{mutableStateOf("")};LaunchedEffect(Unit){try{if(!demo)rows=jsonRows(api.call("/social/favorites").getJSONArray("items")).filter{it.optString("conversationId")==conversationId};loaded=true}catch(e:CancellationException){throw e}catch(e:Exception){failure=friendly(e)}}
  FullPage("本会话收藏",{state.favorites=false}){LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){item{if(failure.isNotBlank())ErrorLine(failure)else if(!loaded)CircularProgressIndicator()else if(rows.isEmpty())Text("暂无收藏")};items(rows,key={it.getString("messageId")}){m->PageCard(m.optString("senderName")){Text(readableChatMessage(m),maxLines=5);Text("编号 ${m.optString("messageCode")} · ${Rules.displayTime(m.optString("createdAt"))}",fontSize=13.sp,color=OaPalette.TextSub);Row{TextButton({state.favorites=false;onLocate(m.getString("messageId"))}){Text("定位消息")};TextButton({runAction("unfavorite",listOf(m.getString("messageId"))){rows=rows.filter{it.getString("messageId")!=m.getString("messageId")}}},enabled=!busy){Text("取消收藏")}}}}}}
 }
 if(state.searching){var code by remember{mutableStateOf("")};var failure by remember{mutableStateOf("")};AlertDialog(onDismissRequest={state.searching=false},title={Text("按编号定位消息")},text={Column{OutlinedTextField(code,{code=it.uppercase(java.util.Locale.ROOT).take(5)},singleLine=true,label={Text("4或5位消息编号")});ErrorLine(failure)}},confirmButton={TextButton({scope.launch{try{if(demo)error("演示不查询真实消息");val rows=jsonRows(api.call("/social/conversations/$conversationId/messages?code=$code").getJSONArray("items"));if(rows.isEmpty())error("当前会话未找到此编号");state.searching=false;onLocate(rows.first().getString("messageId"))}catch(e:CancellationException){throw e}catch(e:Exception){failure=friendly(e)}}},enabled=code.length in 4..5){Text("定位")}},dismissButton={TextButton({state.searching=false}){Text("取消")}})}
 if(error.isNotBlank())AlertDialog(onDismissRequest={error=""},title={Text("操作未完成")},text={Text(error)},confirmButton={TextButton({error=""}){Text("知道了")}})
}
@Composable fun ChatSelectionBar(state:ChatActionsState){Row(Modifier.fillMaxWidth().background(Color.White),verticalAlignment=Alignment.CenterVertically){TextButton({state.clearSelection()}){Text("取消")};Text("${state.selected.size}/50",Modifier.weight(1f),fontSize=14.sp);TextButton({state.forwarding=state.selected.toList()},enabled=state.selected.isNotEmpty()){Text("转发")};TextButton({state.favoriting=state.selected.toList()},enabled=state.selected.isNotEmpty()){Text("收藏")};TextButton({state.menu=null;state.deleting=state.selected.toList()},enabled=state.selected.isNotEmpty()){Text("删除")}}}
