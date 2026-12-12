package cn.goodsilk.zzdoa

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/** A separate Activity preserves the user's current chat and its unsent draft. */
class IncomingShareActivity:ComponentActivity() {
 private lateinit var model:IncomingShareModel
 override fun onCreate(savedInstanceState:Bundle?) {
  super.onCreate(savedInstanceState)
  androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window,false)
  model=ViewModelProvider(this)[IncomingShareModel::class.java]
  model.initialize(intent,savedInstanceState?.getString("incomingShareId"))
  setContent { ZzdTheme {
   val state by model.state.collectAsState()
   val close={model.close { finish() }}
   BackHandler { close() }
   Column(Modifier.fillMaxSize().background(OaPalette.PageBg).statusBarsPadding().navigationBarsPadding()) {
    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.SpaceBetween) {
     Text("分享到自在队 OA",Modifier.padding(vertical=15.dp),fontSize=20.sp)
     TextButton(close,enabled=!state.sending) { Text(if(state.batch?.messageId?.isNotBlank()==true)"完成"else "取消",fontSize=14.sp) }
    }
    HorizontalDivider()
    when {
     state.receiving -> Column(Modifier.padding(24.dp)) { LinearProgressIndicator(Modifier.fillMaxWidth());Text("正在接收分享文件…",Modifier.padding(top=16.dp),fontSize=16.sp) }
     state.batch==null -> Text(state.error,Modifier.padding(24.dp),color=MaterialTheme.colorScheme.error,fontSize=16.sp)
     else -> Box(Modifier.weight(1f)) {
      ZzdApp(sharedContent={api,me -> IncomingShareScreen(model,api,me,close) })
     }
    }
   }
  } }
 }
 override fun onSaveInstanceState(outState:Bundle) { outState.putString("incomingShareId",model.batchId);super.onSaveInstanceState(outState) }
}

@Composable internal fun IncomingShareScreen(model:IncomingShareModel,api:ArchiveApi,me:Member,onClose:()->Unit) {
 val state by model.state.collectAsState();val batch=state.batch ?: return
 var rows by remember(me.id,batch.id) { mutableStateOf<List<JSONObject>>(emptyList()) }
 var loading by remember(me.id,batch.id) { mutableStateOf(true) }
 var error by remember(me.id,batch.id) { mutableStateOf("") }
 var retry by remember { mutableIntStateOf(0) }
 var search by rememberSaveable { mutableStateOf("") }
 var selectedId by rememberSaveable(batch.id,me.id) { mutableStateOf(batch.conversationId) }
 var selectedName by rememberSaveable(batch.id,me.id) { mutableStateOf(batch.conversationName) }
 val wrongOwner=batch.ownerId.isNotBlank()&&batch.ownerId!=me.id
 LaunchedEffect(me.id,batch.id,retry) {
  if(wrongOwner)return@LaunchedEffect
  loading=true;error=""
  try { rows=jsonRows(api.call("/social/share-targets","POST",JSONObject()).getJSONArray("items")) }
  catch(e:CancellationException) { throw e }
  catch(e:Exception) { error=friendly(e) }
  finally { loading=false }
 }
 if(wrongOwner) { Text("这份分享属于其他账号，请取消后重新分享。",Modifier.padding(24.dp),fontSize=16.sp);return }
 if(batch.messageId.isNotBlank()) {
  Column(Modifier.fillMaxWidth().padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
   Text("已发送",fontSize=24.sp,color=OaPalette.Primary)
   Text("已发送到：${batch.conversationName}",fontSize=17.sp)
   Text(if(batch.files.isEmpty())"文字已发送"else "${batch.files.size}份文件已发送",fontSize=16.sp)
   Button(onClose,Modifier.fillMaxWidth()) { Text("完成",fontSize=16.sp) }
  };return
 }
 Column(Modifier.fillMaxSize()) {
  Text("发送账号：${me.name}",Modifier.padding(horizontal=16.dp,vertical=8.dp),fontSize=14.sp,color=OaPalette.TextSub)
  LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(horizontal=16.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
   item { Text("待发送内容",fontSize=20.sp) }
   items(batch.files,key={it.id}) { file ->
    OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) { Text(file.name,fontSize=16.sp);Text(Rules.bytes(file.bytes),fontSize=14.sp,color=OaPalette.TextSub) } }
   }
   if(batch.text.isNotBlank())item { Text(batch.text,fontSize=16.sp) }
   item { HorizontalDivider(Modifier.padding(vertical=6.dp));Text(if(selectedId.isBlank())"选择聊天或群"else "发送到：$selectedName",fontSize=20.sp) }
   if(selectedId.isNotBlank()) {
    if(batch.conversationId.isBlank()&&!state.sending)item { TextButton({selectedId="";selectedName=""}) { Text("重新选择",fontSize=14.sp) } }
   } else {
    item { OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),placeholder={Text("搜索聊天或群")},singleLine=true) }
    if(loading)item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
    if(error.isNotBlank())item { Text(error,color=MaterialTheme.colorScheme.error,fontSize=14.sp);TextButton({retry++}) { Text("重新读取") } }
    val filtered=rows.filter { search.isBlank()||it.optString("name").contains(search,ignoreCase=true) }
    if(!loading&&error.isBlank()&&filtered.isEmpty())item { Text("暂无匹配的聊天。可先在自在队中建立聊天，再回来分享。",fontSize=16.sp) }
    items(filtered,key={it.getString("conversationId")}) { row ->
     Row(Modifier.fillMaxWidth().clickable { selectedId=row.getString("conversationId");selectedName=row.getString("name") }.padding(vertical=14.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
      Avatar(row.getString("name"),40)
      Column {
       Text(row.getString("name"),fontSize=17.sp)
       Text(when {
        row.optBoolean("homeworkIntake") -> "作业归档 · 识别成功后同步到全员群"
        row.optBoolean("sundayShareIntake") -> "周日分享 · 视频、文档和合照自动归档"
        row.optString("kind") == "direct" -> "私聊"
        else -> "群聊"
       },fontSize=14.sp,color=OaPalette.TextSub)
      }
     };HorizontalDivider()
    }
   }
   if(state.error.isNotBlank())item { Text(state.error,color=MaterialTheme.colorScheme.error,fontSize=15.sp) }
  }
  Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
   if(state.sending) {
    val progress=state.progress?.fraction
    if(progress==null)LinearProgressIndicator(Modifier.fillMaxWidth())else LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth())
    Text("正在上传并发送，请稍候…",fontSize=14.sp)
   }
   Text("确认后才会上传并发送到所选聊天",fontSize=13.sp,color=OaPalette.TextSub)
   Button({model.send(me,selectedId,selectedName)},Modifier.fillMaxWidth().heightIn(min=48.dp),enabled=selectedId.isNotBlank()&&!state.sending) {
    Text(if(state.sending)"正在发送"else if(batch.conversationId.isNotBlank())"重试发送到“$selectedName”"else if(selectedId.isBlank())"请先选择聊天"else "发送到“$selectedName”",fontSize=16.sp)
   }
  }
 }
}
