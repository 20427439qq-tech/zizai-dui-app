package cn.goodsilk.zzdoa

import androidx.compose.foundation.*
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.URLEncoder

val LocalChatSearchKeyword=staticCompositionLocalOf{""}
fun chatSearchAnnotated(value:String,query:String)=buildAnnotatedString{append(value);chatKeywordRanges(value,query).forEach{addStyle(SpanStyle(background=Color(0xFFFFE6AF),fontWeight=FontWeight.SemiBold),it.first,it.last+1)}}

private data class ChatSearchFilters(val query: String, val kind: String, val date: String?) {
 val isEmpty: Boolean get() = query.isEmpty() && kind == "all" && date == null

 fun path(id: String, before: Int? = null): String = buildString {
  append("/social/conversations/$id/search?q=${URLEncoder.encode(query, "UTF-8")}&kind=$kind")
  date?.let { append("&date=$it") }
  before?.let { append("&before=$it") }
 }

 fun checkDate(result: JSONObject) {
  check(date == null || result.optString("date") == date) { "服务端暂不支持按日期查找" }
 }
}

@Composable fun ChatSearchEntry(onClick:()->Unit){
 Box(Modifier.fillMaxWidth().background(Color(0xFFEDEDED)).padding(horizontal=8.dp,vertical=7.dp)){
  Row(Modifier.fillMaxWidth().height(36.dp).background(Color.White,RoundedCornerShape(7.dp)).clickable(onClick=onClick),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.Search,null,tint=Color(0xFFAAAAAA),modifier=Modifier.size(20.dp));Spacer(Modifier.width(6.dp));Text("搜索",fontSize=16.sp,color=Color(0xFFAAAAAA))}
 }
}
@Composable fun SearchHighlightedText(value:String,query:String,modifier:Modifier=Modifier,maxLines:Int=4,sourceVisualBody:JSONObject?=null){
 val visual=sourceVisualBody?.toString()
 val glyphs=remember(value,visual){capturedGlyphRuns(value,sourceVisualBody)}
 val inline=capturedGlyphContent(glyphs)
 val text=remember(value,query,glyphs){
  val highlighted=chatSearchAnnotated(value,query)
  if(glyphs==null)highlighted else buildAnnotatedString{
   glyphs.forEachIndexed{i,r->if(r.kind=="text")append(r.text)else appendInlineContent("native-glyph-$i","\ufffc")}
   highlighted.spanStyles.forEach{addStyle(it.item,it.start,it.end)}
  }
 }
 Text(text,modifier,fontSize=16.sp,maxLines=maxLines,inlineContent=inline)
}
@Composable fun ChatSearchPage(api:ArchiveApi,id:String,demo:Boolean,initialKind:String="all",onClose:()->Unit,onLocate:(String,String)->Unit){
 var query by remember{mutableStateOf("")};var kind by remember{mutableStateOf(initialKind)};var items by remember{mutableStateOf<List<JSONObject>>(emptyList())};var cursor by remember{mutableStateOf<Int?>(null)};var busy by remember{mutableStateOf(false)};var failure by remember{mutableStateOf("")};var revision by remember{mutableIntStateOf(0)};var nextPage by remember{mutableStateOf(false)};var applied by remember{mutableStateOf("")}
 var date by remember { mutableStateOf<String?>(null) }
 var showDatePicker by remember { mutableStateOf(false) }
 var pagination by remember { mutableStateOf<Job?>(null) }
 var generation by remember{mutableIntStateOf(0)};val scope=rememberCoroutineScope();val kinds=listOf("all" to "全部","image" to "图片","video" to "视频","audio" to "音频","document" to "文档")
 fun currentFilters() = ChatSearchFilters(query.trim(), kind, date)
 val filters = currentFilters()
 LaunchedEffect(filters, revision){generation++;val epoch=generation;pagination?.cancel();nextPage=false;items=emptyList();cursor=null;failure="";applied=filters.query;if(filters.isEmpty){busy=false;return@LaunchedEffect};busy=true
  try{delay(300);if(demo)throw IllegalStateException("演示不读取真实聊天记录");val r=api.call(filters.path(id));if(generation==epoch&&filters==currentFilters()){filters.checkDate(r);items=jsonRows(r.getJSONArray("items")).filter{it.optString("messageId").isNotBlank()}.distinctBy{it.optString("messageId")};cursor=if(r.isNull("nextCursor"))null else r.getInt("nextCursor")}}
  catch(e:CancellationException){throw e}catch(e:Exception){if(generation==epoch)failure=friendly(e)}finally{if(generation==epoch)busy=false}
 }
 if (showDatePicker) {
  val today = Rules.today().toString()
  ActivityDatePicker(date ?: today, max = today, onDismiss = { showDatePicker = false }) {
   date = it
   showDatePicker = false
  }
 }
 FullPage("查找聊天内容",onClose,centerTitle=true){Column(Modifier.fillMaxSize()){
  OutlinedTextField(query,{query=it.take(80)},Modifier.fillMaxWidth().padding(12.dp),placeholder={Text("搜索聊天文字、发送人或文件名")},leadingIcon={Icon(Icons.Default.Search,null)},singleLine=true,shape=RoundedCornerShape(8.dp))
  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){kinds.forEach{(key,label)->FilterChip(kind==key,{kind=key},label={Text(label,fontSize=14.sp)})}}
  Row(Modifier.fillMaxWidth().padding(horizontal=12.dp), verticalAlignment=Alignment.CenterVertically) {
   OutlinedButton(onClick = { showDatePicker = true }, shape = RoundedCornerShape(8.dp)) {
    Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text(date ?: "按日期", fontSize = 14.sp)
   }
   if (date != null) TextButton(onClick = { date = null }) { Text("清除日期") }
  }
  if(failure.isNotBlank())Column(Modifier.padding(12.dp)){ErrorLine(failure);TextButton({revision++}){Text("重新搜索")}}
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
  LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(vertical=8.dp)){
   if(!busy&&failure.isBlank()&&items.isEmpty())item{Text(if(filters.isEmpty)"输入关键词或选择日期，查找可见历史消息"else "未找到匹配消息",Modifier.padding(18.dp),fontSize=15.sp,color=OaPalette.TextSub)}
   items(items,key={it.getString("messageId")}){m->Column(Modifier.fillMaxWidth().background(Color.White).clickable{onLocate(m.getString("messageId"),applied)}.padding(horizontal=16.dp,vertical=13.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
    Row{Text(m.optString("senderName"),Modifier.weight(1f),fontSize=15.sp,fontWeight=FontWeight.SemiBold);Text(m.optJSONObject("sourceOrigin")?.takeIf{it.optString("kind")=="wechat"}?.let{bridgeSearchTimeLabel(it.optString("sourceTimeRaw"),it.optString("timePrecision"),it.optString("sourceSentAt"),it.optString("sourceTimeZone","Asia/Shanghai"))}?:Rules.displayTime(m.optString("createdAt")),fontSize=13.sp,color=OaPalette.TextSub)}
    SearchHighlightedText(readableChatMessage(m),applied,sourceVisualBody=m.optJSONObject("sourceVisualBody"));if(bridgeCaption(m.optJSONObject("sourceOrigin")?.optString("kind")=="wechat",m.optString("text"),jsonRows(m.optJSONArray("attachments")).map{it.optString("originalName")}).isNotBlank())jsonRows(m.optJSONArray("attachments")).forEach{SearchHighlightedText(it.optString("originalName"),applied,maxLines=2)}
    Text("定位消息  ›",fontSize=13.sp,color=OaPalette.Primary)
   };HorizontalDivider(color=OaPalette.Line)}
   if (cursor != null) item {
    TextButton(onClick = {
     val before = cursor ?: return@TextButton
     if (nextPage || busy || filters != currentFilters()) return@TextButton
     nextPage = true
     val epoch = generation
     pagination = scope.launch {
      try {
       val result = api.call(filters.path(id, before))
       if (generation == epoch && filters == currentFilters()) {
        filters.checkDate(result)
        items = (items + jsonRows(result.getJSONArray("items")))
         .filter { it.optString("messageId").isNotBlank() }.distinctBy { it.optString("messageId") }
        cursor = if (result.isNull("nextCursor")) null else result.getInt("nextCursor")
       }
      } catch (e: CancellationException) {
       throw e
      } catch (e: Exception) {
       if (generation == epoch && filters == currentFilters()) failure = friendly(e)
      } finally {
       if (generation == epoch) nextPage = false
      }
     }
    }, enabled = !nextPage && !busy, modifier = Modifier.fillMaxWidth()) {
     Text(if (nextPage) "正在读取…" else "更多结果")
    }
   }
  }
 }}
}
