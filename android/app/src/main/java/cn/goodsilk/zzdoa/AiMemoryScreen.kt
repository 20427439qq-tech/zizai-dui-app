package cn.goodsilk.zzdoa

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable fun AiMemoryScreen(api:ArchiveApi,me:Member,onClose:()->Unit){
 var target by remember{mutableStateOf(me.id)}
 var data by remember{mutableStateOf<JSONObject?>(null)}
 var members by remember{mutableStateOf<List<JSONObject>>(emptyList())}
 var showMembers by remember{mutableStateOf(false)}
 var editing by remember{mutableStateOf<JSONObject?>(null)}
 var adding by remember{mutableStateOf(false)}
 var confirm by remember{mutableStateOf<JSONObject?>(null)}
 var clearPrivate by remember{mutableStateOf(false)}
 var error by remember{mutableStateOf("")}
 var busy by remember{mutableStateOf(false)}
 var reload by remember{mutableIntStateOf(0)}
 val scope=rememberCoroutineScope()
 val self=target==me.id
 fun perform(path:String,method:String,input:JSONObject){busy=true;error="";scope.launch{try{api.call(path,method,input.put("memberId",target));editing=null;adding=false;confirm=null;clearPrivate=false;reload++}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}}
 LaunchedEffect(target,reload){data=null;try{data=api.call("/ai-memory?memberId=$target");if(me.isSuperadmin)members=jsonRows(api.call("/ai-memory/members").optJSONArray("items"));error=""}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}
 FullPage("AI记忆",onClose,actions={if(me.isSuperadmin)TextButton({showMembers=true},enabled=!busy){Text("统一管理")}}){
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
   if(error.isNotBlank()){ErrorLine(error);TextButton({reload++}){Text("重新读取")}}
   if(data==null&&error.isBlank())LinearProgressIndicator(Modifier.fillMaxWidth())
   data?.let{o->
    Text(if(self)"我的记忆" else "${o.optString("name")}的记忆",fontSize=22.sp)
    Text(if(self)"你可以纠正、删除记忆。删除记忆不会删除原作业。"else "私聊正文仅本人可见；超管可停用和清除。",fontSize=14.sp,color=OaPalette.TextSub)
    val prefs=o.getJSONObject("preferences")
    PageCard("资料与关心"){
     val switches=if(self)listOf("assignmentEnabled" to "作业正文参与记忆","groupEnabled" to "群内表达参与记忆","privateEnabled" to "与拾光私聊参与记忆","groupCare" to "允许群内主动关心","privateCare" to "允许私聊主动关心")else listOf("stopped" to "停用该成员全部AI记忆","privateStopped" to "停用该成员私聊记忆","groupCare" to "允许群内主动关心")
     switches.forEach{(key,label)->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Text(label,Modifier.weight(1f),fontSize=16.sp);Switch(prefs.optBoolean(key),{v->perform("/ai-memory/preferences","PATCH",requestData().put("revision",prefs.getInt("revision")).put(key,v))},enabled=!busy)}}
     if(self)jsonRows(o.optJSONArray("assignmentTypes")).forEach{type->Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Checkbox(type.optBoolean("enabled"),{v->perform("/ai-memory/preferences","PATCH",requestData().put("revision",prefs.getInt("revision")).put("assignmentType",type.getString("key")).put("enabled",v))},enabled=!busy);Text(type.optString("label"),fontSize=14.sp)}}
     if(self&&(prefs.optBoolean("stopped")||prefs.optBoolean("privateStopped")))Text("部分记忆已由超管停用。",fontSize=14.sp)
     Text("额外关心全群每天最多2次，同一人至少间隔3天；私聊需本人开启，最多每周1次。22:30—08:00不主动打扰。",fontSize=14.sp,color=OaPalette.TextSub)
    }
    if(!self)PageCard("私聊记忆"){Text("${o.optInt("privateCount")}条 · 正文仅本人可见",fontSize=16.sp);OutlinedButton({clearPrivate=true},enabled=!busy&&o.optInt("privateCount")>0){Text("清除私聊记忆")}}
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Text(if(self)"记住的内容"else "群内记忆",fontSize=20.sp);if(self)TextButton({adding=true;editing=null},enabled=!busy){Text("添加记忆")}}
    val items=jsonRows(o.optJSONArray("items"))
    if(items.isEmpty())Text("暂无记忆。AI只从本人明确表达中摘录，不推测情绪或性格。",fontSize=16.sp)
    items.forEach{r->PageCard(if(r.optString("visibility")=="private")"仅本人可见"else "群内可用"){
     Text(r.optString("body"),fontSize=17.sp)
     Text("${r.optString("sourceDate")} · ${r.optString("sourceLabel")}${if(r.optBoolean("edited"))" · 已更正"else ""}",fontSize=14.sp,color=OaPalette.TextSub)
     Row{TextButton({editing=r;adding=false},enabled=!busy){Text("更正")};TextButton({confirm=r},enabled=!busy){Text("删除")}}
    }}
   }
  }
 }
 if(showMembers)FullPage("统一管理AI记忆",{showMembers=false}){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)){
  Text("选择成员，管理群内记忆及参与设置。私聊正文不会向超管开放。",fontSize=16.sp)
  members.forEach{r->TextButton({target=r.getString("id");showMembers=false;error=""},Modifier.fillMaxWidth()){Text("${r.optString("name")} · ${r.optString("studentNo")}",fontSize=18.sp)}}
 }}
 if(adding||editing!=null){
  val old=editing
  var text by remember(old?.optString("id"),adding){mutableStateOf(old?.optString("body").orEmpty())}
  var privateMemory by remember{mutableStateOf(true)}
  FullPage(if(adding)"添加记忆"else "更正记忆",{if(!busy){editing=null;adding=false}}){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
   Text("只填写你愿意让AI记住的内容。更正后将使用新内容，旧来源不再自动提取。",fontSize=16.sp)
   OutlinedTextField(text,{text=it.take(800)},Modifier.fillMaxWidth(),label={Text("记忆内容")},minLines=5,enabled=!busy)
   if(adding)Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Checkbox(privateMemory,{privateMemory=it},enabled=!busy);Text("仅本人可见",fontSize=16.sp)}
   if(error.isNotBlank())ErrorLine(error)
   Button({if(adding)perform("/ai-memory/items","POST",requestData().put("body",text).put("visibility",if(privateMemory)"private"else "group"))else perform("/ai-memory/items/${old!!.getString("id")}","PATCH",requestData().put("body",text).put("revision",old.getInt("revision")))},enabled=!busy&&text.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text(if(busy)"正在保存…"else "保存")}
  }}
 }
 if(confirm!=null||clearPrivate)AlertDialog(onDismissRequest={if(!busy){confirm=null;clearPrivate=false}},title={Text(if(clearPrivate)"清除私聊记忆？"else "删除这条记忆？")},text={Text("AI将停止使用这些记忆，原作业和聊天记录保留。")},confirmButton={TextButton({if(clearPrivate)perform("/ai-memory/private-clear","POST",requestData())else confirm?.let{perform("/ai-memory/items/${it.getString("id")}","DELETE",requestData().put("revision",it.getInt("revision")))}},enabled=!busy){Text("清除")}},dismissButton={TextButton({confirm=null;clearPrivate=false},enabled=!busy){Text("取消")}})
}
