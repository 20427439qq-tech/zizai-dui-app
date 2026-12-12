package cn.goodsilk.zzdoa

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import org.json.*
import java.io.File
import java.util.UUID

fun jsonRows(a:JSONArray?):List<JSONObject> =(0 until (a?.length()?:0)).map{a!!.getJSONObject(it)}
fun requestData():JSONObject=JSONObject().put("clientRequestId",UUID.randomUUID().toString())
fun jsonText(o:JSONObject,k:String,missing:String="未填写")=if(o.isNull(k)||o.optString(k).isBlank())missing else o.optString(k)
@Composable fun foreground():Boolean {
 val lifecycle=LocalContext.current.hostActivity()?.lifecycle
 var active by remember{mutableStateOf(lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED)?:true)}
 DisposableEffect(lifecycle){val observer=LifecycleEventObserver{_,_->active=lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED)?:true};lifecycle?.addObserver(observer);onDispose{lifecycle?.removeObserver(observer)}}
 return active
}
fun android.content.Context.hostActivity():ComponentActivity? {var value:Context=this;while(value is android.content.ContextWrapper){if(value is ComponentActivity)return value;value=value.baseContext};return value as? ComponentActivity}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun FullPage(title:String,onClose:()->Unit,actions:@Composable RowScope.()->Unit={},immersive:Boolean=false,centerTitle:Boolean=false,content:@Composable ()->Unit){
 if(immersive){ImmersiveChatPage(title,onClose,actions,centerTitle,content);return}
 val host=LocalContext.current.hostActivity()
 val resources=LocalContext.current.resources
 val rootInsets=host?.window?.decorView?.let{androidx.core.view.ViewCompat.getRootWindowInsets(it)}
 val bars=rootInsets?.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.systemBars())
 val screenHeight=if(android.os.Build.VERSION.SDK_INT>=30&&host!=null)host.windowManager.currentWindowMetrics.bounds.height()else resources.displayMetrics.heightPixels
 val safeHeight=with(androidx.compose.ui.platform.LocalDensity.current){(screenHeight-(bars?.top?:0)-(bars?.bottom?:0)).coerceAtLeast(1).toDp()}
 Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=true)){
  val dialogWindow=(androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
  SideEffect{dialogWindow?.apply{
   setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
   // Full-page windows cover the content; dimming the host also darkens its status bar.
   clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
   statusBarColor=android.graphics.Color.rgb(237,237,237)
   if(android.os.Build.VERSION.SDK_INT>=29)isStatusBarContrastEnforced=false
   androidx.core.view.WindowCompat.getInsetsController(this,decorView).apply{show(androidx.core.view.WindowInsetsCompat.Type.statusBars());isAppearanceLightStatusBars=true}
  }}
  Scaffold(modifier=Modifier.fillMaxWidth().heightIn(max=safeHeight),contentWindowInsets=WindowInsets(0),containerColor=OaPalette.PageBg,topBar={if(centerTitle)CenterAlignedTopAppBar(title={Text(title,fontSize=20.sp)},navigationIcon={TextButton(onClose){Text("返回")}},actions=actions,colors=TopAppBarDefaults.topAppBarColors(containerColor=Color(0xFFEDEDED)))else TopAppBar(title={Text(title,fontSize=20.sp)},navigationIcon={TextButton(onClose){Text("返回")}},actions=actions,colors=TopAppBarDefaults.topAppBarColors(containerColor=Color(0xFFEDEDED)))}){p->Box(Modifier.padding(p).fillMaxSize()){content()}}
 }
}
@Composable fun OaHeader(title:String,action:String?=null,actionColor:Color=OaPalette.Primary,onAction:()->Unit={}){
 Box(Modifier.fillMaxWidth().height(56.dp).background(Color(0xFFEDEDED)).padding(horizontal=14.dp)){Text(title,Modifier.align(Alignment.Center),textAlign=androidx.compose.ui.text.style.TextAlign.Center,fontSize=22.sp,fontWeight=FontWeight.SemiBold);if(action!=null)TextButton(onAction,modifier=Modifier.align(Alignment.CenterEnd)){Text(action,fontSize=16.sp,color=actionColor)}}
}
@Composable fun Avatar(name:String,size:Int=52){if(isDoraemonDisplayName(name)){DoraemonAvatarImage(Modifier.size(size.dp).clip(RoundedCornerShape(8.dp)));return};Box(Modifier.size(size.dp).background(OaPalette.Primary,RoundedCornerShape(8.dp)),contentAlignment=Alignment.Center){Text(name.takeLast(2),fontSize=18.sp,color=Color.White)}}
fun demoContacts()=listOf(JSONObject().put("memberId","demo-a").put("name","合成队友甲").put("studentNo","演示01").put("active",true),JSONObject().put("memberId","demo-b").put("name","合成队友乙").put("studentNo","演示02").put("active",true))

@Composable fun DirectoryScreen(api:ArchiveApi,me:Member,demo:Boolean,onOpen:(String,String)->Unit){
 var rows by remember{mutableStateOf<List<JSONObject>>(emptyList())};var error by remember{mutableStateOf("")};var loaded by remember{mutableStateOf(false)};var retry by remember{mutableIntStateOf(0)};var search by rememberSaveable{mutableStateOf("")};var selected by remember{mutableStateOf<JSONObject?>(null)}
 var direct by remember{mutableStateOf<Map<String,JSONObject>>(emptyMap())};var chatLoaded by remember{mutableStateOf(false)};var opening by remember{mutableStateOf("")};val active=foreground();val scope=rememberCoroutineScope()
 LaunchedEffect(active,retry){if(active){error="";try{val people=if(demo)demoContacts()+JSONObject().put("memberId",me.id).put("name",me.name).put("studentNo",me.studentNo).put("active",true)else jsonRows(api.call("/social/directory").getJSONArray("members"));rows=((if(demo)emptyList()else jsonRows(api.call("/social/assistants").getJSONArray("items")))+people).filter{it.getString("memberId")!=me.id};loaded=true}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}
  while(true){try{direct=if(demo)emptyMap()else jsonRows(api.call("/social/conversations").getJSONArray("items")).filter{it.optString("kind")=="direct"&&!it.isNull("peerMemberId")&&it.optString("peerMemberId").isNotBlank()&&it.optLong("lastSeq")>0}.associateBy{it.getString("peerMemberId")};chatLoaded=true;if(loaded)error=""}catch(e:CancellationException){throw e}catch(e:Exception){chatLoaded=false;error="私聊状态读取失败：${friendly(e)}"};delay(5000)}
 }}
 fun openPeer(p:JSONObject){if(opening.isNotBlank()||!p.optBoolean("active"))return;val peer=p.getString("memberId");if(demo){onOpen("demo-direct-$peer",p.getString("name"));return};scope.launch{opening=peer;error="";try{val r=api.call("/social/conversations","POST",requestData().put("memberId",peer));onOpen(r.getString("conversationId"),p.getString("name"))}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{opening=""}}}
 selected?.let{person->ContactDialog(api,me,person,demo,onClose={selected=null;retry++},onOpen={id,name->selected=null;onOpen(id,name)},onSaved={updated->rows=rows.map{if(it.getString("memberId")==updated.getString("memberId"))updated else it}})}
 Column(Modifier.fillMaxSize()){
  OutlinedTextField(search,{search=it},Modifier.fillMaxWidth().padding(12.dp),placeholder={Text("搜索姓名、学号")},singleLine=true,shape=RoundedCornerShape(10.dp))
  Text(if(demo)"合成演示 · 点击姓名进入私聊"else "点击队友姓名私聊 · ${if(loaded)rows.count{!it.optBoolean("isBot")} else "待查询"} 位联系人",Modifier.padding(horizontal=16.dp,vertical=4.dp),fontSize=14.sp,color=OaPalette.TextSub)
  if(error.isNotBlank())Column(Modifier.padding(16.dp)){ErrorLine(error);TextButton({retry++}){Text("重新读取")}}
  if((!loaded&&error.isBlank())||opening.isNotBlank())LinearProgressIndicator(Modifier.fillMaxWidth())
  LazyColumn(Modifier.weight(1f)){
   val filtered=rows.filter{search.isBlank()||it.optString("name").contains(search)||it.optString("studentNo").contains(search)}.sortedWith(compareByDescending<JSONObject>{direct[it.getString("memberId")]?.optBoolean("pinned")?:false}.thenByDescending{it.optBoolean("isBot")}.thenByDescending{direct[it.getString("memberId")]?.optString("updatedAt").orEmpty()})
   if(loaded&&filtered.isEmpty())item{Text("未找到匹配的队友",Modifier.padding(20.dp),fontSize=16.sp)}
   items(filtered,key={it.getString("memberId")}){p->
    val conversation=direct[p.getString("memberId")]
    Row(Modifier.fillMaxWidth().background(Color.White).clickable(enabled=p.optBoolean("active")&&opening.isBlank()){openPeer(p)}.padding(horizontal=16.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
     Box{GroupInfoAvatar(p.getString("name"),if(p.optBoolean("isBot"))"AI"else p.optString("studentNo"));if(conversation!=null&&(conversation.optInt("unreadCount")>0||conversation.optBoolean("markedUnread")))Badge(Modifier.align(Alignment.TopEnd)){Text(if(conversation.optInt("unreadCount")>0)conversation.getInt("unreadCount").coerceAtMost(99).toString()else "·",fontSize=13.sp)}}
     Column(Modifier.weight(1f)){Row{Text(p.getString("name")+if(p.optBoolean("isBot"))" · AI"else "",Modifier.weight(1f),fontSize=17.sp,fontWeight=FontWeight.Medium);if(conversation!=null)Text(Rules.displayTime(conversation.optString("updatedAt")).takeLast(8).take(5),fontSize=13.sp,color=OaPalette.TextSub)};val preview=when{!p.optBoolean("active")->"账号已停用";!chatLoaded->"会话状态待读取";conversation==null->if(p.optBoolean("isBot"))p.optString("description")else "";else->conversation.optString("lastText").ifBlank{"[附件]"}};if(preview.isNotBlank())Text(preview,fontSize=14.sp,color=OaPalette.TextSub,maxLines=1)}
     if(!p.optBoolean("isBot")){TextButton({selected=p},enabled=opening.isBlank()){Text("资料",fontSize=14.sp,color=if(contactIncomplete(p))Color(0xFFC62828)else OaPalette.Primary)};ResetPasswordButton(api,me,p.getString("memberId"),p.getString("name"))}
    };HorizontalDivider(Modifier.padding(start=70.dp),color=OaPalette.Line)
   }
  }
 }
}
@Composable fun DefaultGroupEntry(api:ArchiveApi,demo:Boolean,onOpen:(String,String)->Unit){
 var error by remember{mutableStateOf("")};var retry by remember{mutableIntStateOf(0)}
 LaunchedEffect(demo,retry){
  if(demo){onOpen("demo-all-members","自在队全员群");return@LaunchedEffect}
  try{val id=api.capabilities().assignmentGroupId;if(id.isBlank())throw IllegalStateException("全员群暂不可用，请联系管理员");val group=api.call("/social/groups/$id");onOpen(id,group.getString("name"))}
  catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}
 }
 Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){if(error.isBlank())CircularProgressIndicator()else Column(horizontalAlignment=Alignment.CenterHorizontally){ErrorLine(error);TextButton({error="";retry++}){Text("重试")}}}
}

fun chatAsset(o:JSONObject)=Asset(o.getString("attachmentId"),o.getString("originalName"),o.getString("contentType"),o.getLong("byteSize"),o.getString("sha256"),"chat_attachment",o.getString("status"),o.optString("uploadedAt"),o.optInt("width"),o.optInt("height"),o.optLong("durationMillis"),o.optBoolean("previewAvailable"),sourceDurationLabel=o.optString("sourceDurationLabel"),previewSha256=o.optString("previewSha256"))
suspend fun prepareChatFile(context:Context,uri:Uri):DraftFile=withContext(Dispatchers.IO){
 val resolver = context.contentResolver
 val mime = resolver.getType(uri) ?: "application/octet-stream"
 val displayName = resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
  if (it.moveToFirst()) it.getString(0) else null
 }
 var name = IncomingShareRules.fileName(displayName.orEmpty())
 val extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
 if (extension != null && (!name.contains('.') || name.endsWith(".bin",true))) {
  name = name.substringBeforeLast('.',name).take(179-extension.length) + "." + extension
 }
 val video = localMediaKind(name,mime) == "video"
 val id = UUID.randomUUID().toString()
 val root = File(context.cacheDir,"chat-outgoing").apply { mkdirs() }
 val file = File(root,"$id.bin")
 val hash = java.security.MessageDigest.getInstance("SHA-256")
 var size = 0L
 try {
  resolver.openInputStream(uri)?.use { input ->
   file.outputStream().use { output ->
    val buffer = ByteArray(65536)
    while (true) {
     currentCoroutineContext().ensureActive()
     val count = input.read(buffer)
     if (count < 0) break
     size += count
     require(video || size <= HOMEWORK_MAX_BYTES) { "附件不能超过512 MiB" }
     hash.update(buffer,0,count)
     output.write(buffer,0,count)
    }
   }
  } ?: error("无法读取附件")
  require(size > 0) { "不能发送空文件" }
  DraftFile(id,name,mime,size,hash.digest().hex(),file.absolutePath)
 } catch (e: Exception) {
  file.delete()
  throw e
 }
}
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable fun ConversationDialog(api:ArchiveApi,me:Member,id:String,name:String,demo:Boolean,caps:Capabilities=Capabilities(),notificationTarget:PushTarget?=null,onNotificationConsumed:(String)->Unit={},onSessionExpired:()->Unit={},onOpenAssistant:(String,String)->Unit={_,_->},onHealthSteps:(()->Unit)?=null,onClose:()->Unit){
 val actionsUi=remember(id){ChatActionsState()}
 fun clearRecalledQuote(updates:org.json.JSONArray?){val ids=jsonRows(updates).map{it.optString("messageId")}.toSet();if(actionsUi.quote?.optString("messageId") in ids)actionsUi.quote=null;if(actionsUi.menu?.optString("messageId") in ids)actionsUi.menu=null;}
 val infoState=remember(id){GroupChatInfoState()}
 var privateDirectory by remember(id){mutableStateOf(false)}
 var financeData by remember(id){mutableStateOf<JSONObject?>(null)}
 var contributionForm by remember(id){mutableStateOf(false)}
 var financeRefresh by remember(id){mutableIntStateOf(0)}
 var infoPeer by remember(id){mutableStateOf<Pair<String,String>?>(null)}
 var returnToInfo by remember(id){mutableStateOf(false)}
 var searchOpen by remember(id){mutableStateOf(false)};var searchKind by remember(id){mutableStateOf("all")};var locatedQuery by remember(id){mutableStateOf("")};var searchVisible by remember(id){mutableStateOf(true)}
 var followTail by remember(id){mutableStateOf(true)}
 var initialTailVisible by remember(id){mutableStateOf(demo)}
 val dragThreshold=with(LocalDensity.current){12.dp.toPx()}
 val searchScroll=remember(id,dragThreshold){object:NestedScrollConnection{
  private var dragDistance=0f
  override fun onPreScroll(available:Offset,source:NestedScrollSource):Offset{if(source==NestedScrollSource.UserInput){followTail=false;val dy=available.y;if(dy*dragDistance<0)dragDistance=0f;dragDistance+=dy;searchVisible=chatSearchVisibleAfterDrag(searchVisible,dragDistance,dragThreshold);if(kotlin.math.abs(dragDistance)>=dragThreshold)dragDistance=0f};return Offset.Zero}
 }}
 var messages by remember(id){mutableStateOf<List<JSONObject>>(emptyList())};var error by remember(id){mutableStateOf("")};var composer by rememberSaveable(id,stateSaver=TextFieldValue.Saver){mutableStateOf(TextFieldValue())};val text=composer.text;var retry by remember(id){mutableIntStateOf(0)};var busy by remember(id){mutableStateOf(false)};var settings by remember(id){mutableStateOf(false)};var group by remember(id){mutableStateOf<JSONObject?>(null)};var before by remember(id){mutableStateOf<Int?>(null)};var files by remember(id){mutableStateOf<List<DraftFile>>(emptyList())};val uploadedIds=remember(id){mutableStateMapOf<String,String>()};var galleryMime by remember(id){mutableStateOf<String?>(null)};var transfer by remember(id){mutableStateOf<MediaTransfer?>(null)};var sending by remember(id){mutableStateOf(false)};var sendFailed by remember(id){mutableStateOf(false)};var loadingOld by remember(id){mutableStateOf(false)}
 var mentionStart by rememberSaveable(id){mutableStateOf<Int?>(null)};var restoreInputFocus by remember{mutableStateOf(false)}
 val inputFocus=remember{FocusRequester()};val keyboard=LocalSoftwareKeyboardController.current;val focusManager=LocalFocusManager.current
 fun closeMentions(){mentionStart=null;restoreInputFocus=true}
 LaunchedEffect(mentionStart,restoreInputFocus){if(mentionStart!=null){focusManager.clearFocus();keyboard?.hide()}else if(restoreInputFocus){withFrameNanos{};inputFocus.requestFocus();keyboard?.show();restoreInputFocus=false}}
 var mentionAlerts by remember(id){mutableStateOf<List<JSONObject>>(emptyList())};var mentionCount by remember(id){mutableIntStateOf(0)};var mentionError by remember(id){mutableStateOf("")};var locatingMention by remember(id){mutableStateOf(false)}
 var historyMode by remember(id){mutableStateOf(false)};var after by remember(id){mutableStateOf<Int?>(null)};var locatedMessage by remember(id){mutableStateOf("")}
 LaunchedEffect(locatedMessage){if(locatedMessage.isNotBlank()){delay(3500);locatedMessage=""}}
 var pollEpoch by remember(id){mutableIntStateOf(0)};var acknowledgedSeq by remember(id){mutableIntStateOf(-1)}
 var assistantGeneration by remember(id){mutableStateOf<JSONObject?>(null)};var assistantReceivedAt by remember(id){mutableLongStateOf(0L)};var assistantContext by remember(id){mutableStateOf<JSONObject?>(null)};var openingAssistant by remember(id){mutableStateOf(false)}
 var leaveDeciding by remember(id){mutableStateOf(false)}
 var sourceAssignment by remember(id){mutableStateOf<Assignment?>(null)}
 var homeworkPicker by remember(id){mutableStateOf(false)};var homeworkType by rememberSaveable(id){mutableStateOf<String?>(null)};var homeworkDate by rememberSaveable(id){mutableStateOf(Rules.today().toString())}
 LaunchedEffect(notificationTarget?.noticeId){if(notificationTarget!=null){homeworkType=null;infoPeer=null;returnToInfo=false}}
 var windowFocused by remember(id){mutableStateOf(false)};val active=foreground();val scope=rememberCoroutineScope();val context=LocalContext.current;val list=remember(id){LazyListState(firstVisibleItemIndex=messages.lastIndex.coerceAtLeast(0))};var initialTailPrepared by remember(id,list){mutableStateOf(false)};val outgoingKey=rememberSaveable(id,text,files.map{it.id}.joinToString(),actionsUi.quote?.optString("messageId")){UUID.randomUUID().toString()};val prefs=remember(id){context.getSharedPreferences("chat_requests",0)}
 var openingArticle by remember{mutableStateOf(false)}
 fun openMessageLink(url:String){if(openingArticle)return;scope.launch{openingArticle=true;try{val target=oaArticleTarget(url);val uri=if(target!=null&&!demo){require(api.member?.id==me.id){"登录身份已变化，请重新进入会话"};val r=api.call("/auth/web-handoff","POST",JSONObject().put("returnTo",target));require(api.member?.id==me.id){"登录身份已变化，请重新进入会话"};validatedWebsiteUrl(r.getString("url"))}else Uri.parse(url);androidx.browser.customtabs.CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context,uri)}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{openingArticle=false}}}
 val chatNow by produceState(java.time.Instant.now(),id,active){value=java.time.Instant.now();while(active){delay(60000);value=java.time.Instant.now()}}
 val reminderPrefs=remember(context){context.getSharedPreferences("chat_reminder_visibility",0)}
 val reminderPrefKey=remember(me.id,id){digest((me.id+":"+id).toByteArray())}
 var dismissedMentionKey by rememberSaveable(me.id,id){mutableStateOf(reminderPrefs.getString(reminderPrefKey,"").orEmpty())}
 val mentionKey=mentionCount.toString()+":"+mentionAlerts.joinToString(","){it.optString("messageId")}
 LaunchedEffect(id){if(!demo&&!me.canManagePasswords)try{group=api.call("/social/groups/$id")}catch(e:Exception){if(e is CancellationException)throw e}}
 mentionStart?.let{anchor->MentionPickerSheet(api,id,demo,onLoaded={group=it},onDismiss=::closeMentions,onChoose={people->
  val edit=if(composer.text.getOrNull(anchor)=='@')insertMentions(composer.text,anchor,anchor+1,people)else null
  if(composer.text.getOrNull(anchor)!='@')"输入位置已改变，请关闭后重新输入@。"else if(edit==null)"输入内容将超过4000字，请先减少文字再选择。"else{composer=TextFieldValue(edit.text,TextRange(edit.cursor));closeMentions();null}
 })}
 sourceAssignment?.let{AssignmentDialog(it,api,false){sourceAssignment=null}}
 suspend fun sendChatFiles(){
  if(sending)return
  sending=true;busy=true;sendFailed=false;error="";followTail=true
  val sources=files
  try{
   if(demo)throw IllegalStateException("演示不发送真实消息")
   require(api.member?.id==me.id){"登录身份已变化，请重新进入会话"}
   for(source in sources)if(uploadedIds[source.id].isNullOrBlank())uploadedIds[source.id]=api.uploadChatAttachment(id,source){transfer=it}
   transfer=sources.lastOrNull()?.let{MediaTransfer(it.id,TransferStage.Sending)}
   val data=JSONObject().put("text",composer.text.trim()).put("attachmentIds",JSONArray(sources.mapNotNull{uploadedIds[it.id]}));actionsUi.quote?.let{data.put("replyToMessageId",it.getString("messageId"))}
   val key=digest((me.id+id+data.toString()).toByteArray());val stable=prefs.getString(key,null)?:outgoingKey.also{prefs.edit().putString(key,it).commit()};data.put("clientRequestId",stable)
   require(api.member?.id==me.id){"登录身份已变化，请重新进入会话"}
   api.call("/social/conversations/$id/messages","POST",data)
   try{val fresh=api.call("/social/conversations/$id/messages");messages=mergeBridgeChatRows(messages,jsonRows(fresh.getJSONArray("items")),{it.getString("messageId")},{it.getInt("seq")})}catch(e:CancellationException){throw e}catch(_:Exception){/* The acknowledged message will also be returned by polling. */}
   prefs.edit().remove(key).commit();actionsUi.quote=null;composer=TextFieldValue()
   sources.forEach{removePreparedMedia(context,it);File(it.path).delete()};files=emptyList();uploadedIds.clear();transfer=null;retry++
  }catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e);sendFailed=true;transfer=null}finally{busy=false;sending=false}
 }
 fun stageChatFiles(uris:List<Uri>,recorded:Boolean=false,sendAfter:Boolean=false){scope.launch{
  if(busy)return@launch
  if(files.size+uris.size>9){error="单条消息最多9份附件";return@launch}
  busy=true;error="";sendFailed=false
  val staged=mutableListOf<DraftFile>()
  try{uris.forEach{staged.add(prepareChatFile(context,it))};files=files+staged;followTail=true;busy=false;if(sendAfter)sendChatFiles()}
  catch(e:CancellationException){staged.forEach{File(it.path).delete()};throw e}catch(e:Exception){staged.forEach{File(it.path).delete()};error=friendly(e)}
  finally{if(recorded)uris.forEach{runCatching{context.contentResolver.delete(it,null,null)}};busy=false}
 }}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)stageChatFiles(listOf(uri))}
 galleryMime?.let{mime->MediaGallery(mime,maxSelection=(9-files.size).coerceAtLeast(1),onDismiss={galleryMime=null},onChosen={uris->galleryMime=null;stageChatFiles(uris,sendAfter=true)})}
 // Keep the sending card fully in view when its asynchronous thumbnail changes its height.
 LaunchedEffect(files.map{it.id},messages.size,sending,historyMode){if(files.isNotEmpty()&&!historyMode){
  withFrameNanos{};list.scrollToItem(messages.size+files.lastIndex)
  val pendingKey="pending-"+files.last().id
  snapshotFlow{val layout=list.layoutInfo;val last=layout.visibleItemsInfo.firstOrNull{it.key==pendingKey};if(last==null)0 else (last.offset+last.size-(layout.viewportEndOffset-layout.afterContentPadding)).coerceAtLeast(0)}.collect{overflow->if(overflow>0)list.scrollBy(overflow.toFloat())}
 }}
 // Merge immutable snapshots away from the gesture thread. A concurrent send or page
 // load may replace the list; recompute against that list before publishing the result.
 suspend fun reconcileMessages(transform:(List<JSONObject>)->List<JSONObject>,publish:(List<JSONObject>)->Unit){
  repeat(3){
   val current=messages
   val next=withContext(Dispatchers.Default){transform(current)}
   if(messages===current){publish(next);return}
  }
 }
 LaunchedEffect(id,active,retry,historyMode,locatingMention){if(active&&!demo&&!locatingMention)while(true){
  try{
   val readingHistory=historyMode
   val r=api.call("/social/conversations/$id/${if(readingHistory)"recalls" else "messages"}")
   reconcileMessages({current->reconcileChatRefresh(current,r,readingHistory)}){next->
    if(historyMode==readingHistory&&!locatingMention){
     if(!readingHistory){
      if(!initialTailPrepared&&next.isNotEmpty()){list.requestScrollToItem(next.lastIndex);initialTailPrepared=true}
      if(next.isEmpty()){initialTailPrepared=false;initialTailVisible=true}
      if(next.size<=50&&!loadingOld)before=if(r.isNull("nextCursor"))null else r.getInt("nextCursor")
      // Preserve read retries without invalidating the message list on identical polls.
      pollEpoch++;error=""
     }
     if(next!==messages)messages=next
     clearRecalledQuote(r.optJSONArray("recalledMessages"))
    }
   }
  }
  catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}
  try{val r=api.call("/social/conversations/$id/mentions");mentionAlerts=jsonRows(r.getJSONArray("items"));mentionCount=r.getInt("pendingCount");mentionError=""}
  catch(e:CancellationException){throw e}catch(e:ApiFailure){if(e.status!=404&&e.status!=501)mentionError="@提醒读取失败：${friendly(e)}"}catch(e:Exception){mentionError="@提醒读取失败：${friendly(e)}"}
  try{val r=api.call("/social/conversations/$id/assistant-context");assistantContext=r.optJSONObject("active");assistantGeneration=r.optJSONObject("generation");assistantReceivedAt=android.os.SystemClock.elapsedRealtime()}catch(e:CancellationException){throw e}catch(_:Exception){assistantContext=null}
  delay(4000)
 }}
 fun locateTarget(mid:String,noticeId:String?=null,ackMention:Boolean=true){
  if(locatingMention)return
  scope.launch{locatingMention=true;settings=false;sourceAssignment=null;mentionStart=null;mentionError="";focusManager.clearFocus();keyboard?.hide();try{
   val r=api.call("/social/conversations/$id/messages/$mid/context")
   val rows=jsonRows(r.getJSONArray("items"));val index=rows.indexOfFirst{it.getString("messageId")==mid};require(index>=0){"未找到对应消息"}
   list.requestScrollToItem(index);historyMode=true;messages=rows;before=if(r.isNull("nextCursor"))null else r.getInt("nextCursor");after=if(r.isNull("afterCursor"))null else r.getInt("afterCursor")
   repeat(2){withFrameNanos{};list.scrollToItem(index)};initialTailVisible=true
   withTimeout(7000){snapshotFlow{active&&windowFocused&&!settings&&sourceAssignment==null&&homeworkType==null&&list.layoutInfo.visibleItemsInfo.any{it.key==mid}}.first{it}}
   locatedMessage=mid
   if(ackMention)api.call("/social/conversations/$id/mentions/$mid/read","POST",requestData().put("visibleSeq",r.getInt("targetSeq")))
   val alerts=api.call("/social/conversations/$id/mentions");mentionAlerts=jsonRows(alerts.getJSONArray("items"));mentionCount=alerts.getInt("pendingCount");noticeId?.let(onNotificationConsumed)
  }catch(e:TimeoutCancellationException){mentionError="定位未完成，请点击提醒重试"}catch(e:CancellationException){throw e}catch(e:Exception){if((e as? ApiFailure)?.status==401&&noticeId!=null)onSessionExpired()else mentionError="定位未完成：${friendly(e)}，请重试"}finally{locatingMention=false}}
 }
 fun locateMention(){mentionAlerts.firstOrNull()?.let{locateTarget(it.getString("messageId"))}}
 var attemptedNotice by remember(id){mutableStateOf("")}
 LaunchedEffect(notificationTarget?.noticeId,active,windowFocused,locatingMention){if(active&&windowFocused&&!demo&&!locatingMention)notificationTarget?.takeIf{it.memberId==me.id&&it.conversationId==id&&it.noticeId!=attemptedNotice}?.let{attemptedNotice=it.noticeId;locateTarget(it.messageId,it.noticeId)}}
 // Observe visibility in the effect, so passing each bubble does not recompose the whole screen.
 LaunchedEffect(id,list,active,demo){if(active&&!demo){
  snapshotFlow{
   if(initialTailVisible&&windowFocused&&!settings&&!searchOpen&&sourceAssignment==null&&homeworkType==null){
    val visible=list.layoutInfo.visibleItemsInfo.lastOrNull()
    visible?.let{item->messages.getOrNull(item.index)?.takeIf{it.optString("messageId")==item.key}}
     ?.let{it.getInt("seq") to pollEpoch}
   }else null
  }.collectLatest{request->
   val seq=request?.first ?: return@collectLatest
   if(seq>acknowledgedSeq)try{
    api.call("/social/conversations/$id/read","POST",requestData().put("lastReadSeq",seq))
    acknowledgedSeq=seq
   }catch(e:Exception){if(e is CancellationException)throw e}
  }
 }}
 // The newest row may be taller than the viewport. Anchor its bottom, including later size changes.
 LaunchedEffect(id,list,messages.size,messages.lastOrNull()?.optString("messageId"),files.size,historyMode,locatingMention,followTail){
  if(followTail&&!historyMode&&!locatingMention&&messages.isNotEmpty()){
   val tailIndex=messages.lastIndex+files.size
   list.scrollToItem(tailIndex)
   snapshotFlow{val layout=list.layoutInfo;val tail=layout.visibleItemsInfo.firstOrNull{it.index==tailIndex};Triple(tail!=null,if(tail==null)0 else (tail.offset+tail.size-(layout.viewportEndOffset-layout.afterContentPadding)).coerceAtLeast(0),list.canScrollForward)}.collect{(visible,overflow,canForward)->
    if(!visible)list.scrollToItem(tailIndex)else if(overflow>0)list.scrollBy(overflow.toFloat())else if(!canForward)initialTailVisible=true
   }
  }
 }
 LaunchedEffect(list,historyMode){snapshotFlow{list.isScrollInProgress}.collect{scrolling->if(!scrolling&&!list.canScrollForward&&!historyMode)followTail=true}}
 val isGroup=group!=null||id==caps.assignmentGroupId||(demo&&id=="demo-all-members")
 fun openSearch(kind:String){searchKind=kind;searchOpen=true;focusManager.clearFocus();keyboard?.hide()}
 // Keep the parent conversation and cached info/scroll state while viewing a member's DM.
 infoPeer?.let{peer->
  ConversationDialog(api,me,peer.first,peer.second,demo,caps,onSessionExpired=onSessionExpired,onOpenAssistant={cid,cname->infoPeer=cid to cname},onClose={infoPeer=null})
  return
 }
 LaunchedEffect(active,id,retry,financeRefresh){if(active&&!demo&&id==caps.assignmentGroupId)while(true){try{financeData=api.call("/social/conversations/$id/finance")}catch(e:CancellationException){throw e}catch(_:Exception){};delay(10000)}}
 LaunchedEffect(id,list,active,historyMode,locatingMention){if(active&&!demo&&!locatingMention){
  snapshotFlow{if(initialTailVisible&&!followTail&&list.isScrollInProgress&&list.firstVisibleItemIndex<=3)before else null}.collect{cursor->
   if(cursor!=null&&cursor==before){
    loadingOld=true
    try{
     val r=api.call("/social/conversations/$id/messages?before=$cursor")
     reconcileMessages({current->mergeBridgeChatRows(jsonRows(r.getJSONArray("items")),current,{it.getString("messageId")},{it.getInt("seq")})}){next->
      if(cursor==before&&!locatingMention){
       // Existing item keys keep the visible row and offset; forcing an index cancels the fling.
       messages=next
       before=if(r.isNull("nextCursor"))null else r.getInt("nextCursor").takeUnless{it==cursor}
      }
     }
    }catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{loadingOld=false}
   }
  }
 }}
 if(privateDirectory){FullPage("私聊",{privateDirectory=false},actions={PasswordPolicyControl(api,me)}){DirectoryScreen(api,me,demo,{cid,cname->infoPeer=cid to cname})};return}
 if(contributionForm){FinanceForm(api,me,id,"contribution",financeData){contributionForm=false;financeRefresh++};return}
 if(settings)GroupChatInfoPage(api,me,id,demo,infoState,onClose={settings=false;retry++},onSearch={openSearch(it)},onFavorites={actionsUi.favorites=true},onCode={actionsUi.searching=true},onPeer={cid,cname->infoPeer=cid to cname}){if(id==caps.assignmentGroupId)ChatHomeworkInbox(api,me,id,alwaysVisible=true,label="我的群聊作业")}
 if(searchOpen)ChatSearchPage(api,id,demo,searchKind,onClose={searchOpen=false},onLocate={mid,query->searchOpen=false;if(settings)returnToInfo=true;locatedQuery=query;locateTarget(mid,ackMention=false)})
 ChatMessageActionsHost(api,me,id,demo,actionsUi,onChanged={hidden->messages=messages.filter{it.getString("messageId") !in hidden};retry++},onLocate={if(settings)returnToInfo=true;locateTarget(it,ackMention=false)})
 FullPage(name,{if(returnToInfo){returnToInfo=false;settings=true}else onClose()},actions={if(isGroup)IconButton({settings=true}){androidx.compose.foundation.Canvas(Modifier.size(24.dp).semantics{contentDescription="群聊信息"}){for(x in listOf(.2f,.5f,.8f))drawCircle(Color(0xFF1A2230),radius=2.dp.toPx(),center=Offset(size.width*x,size.height/2))}}},immersive=true,centerTitle=isGroup){val focused=chatWindowFocused();SideEffect{windowFocused=focused};Column(Modifier.fillMaxSize().imePadding()){
  if(isGroup)AnimatedVisibility(searchVisible){ChatSearchEntry{openSearch("all")}}
  if(error.isNotBlank())Column(Modifier.padding(horizontal=14.dp)){ErrorLine(error);TextButton({retry++}){Text("刷新会话")}}
  if(assistantContext!=null || (assistantGeneration?.optJSONArray("items")?.length()?:0)>0)AssistantContextBar(assistantContext?.optString("name"),assistantGeneration,assistantReceivedAt){scope.launch{try{api.call("/social/conversations/$id/assistant-context","DELETE",requestData());assistantContext=null}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}}
  if(mentionCount>0&&mentionKey!=dismissedMentionKey)MentionReminderBanner(mentionCount,locatingMention,::locateMention){dismissedMentionKey=mentionKey;reminderPrefs.edit().putString(reminderPrefKey,mentionKey).apply()}
  if(mentionError.isNotBlank())Column(Modifier.padding(horizontal=14.dp)){ErrorLine(mentionError);TextButton({val target=notificationTarget;if(target!=null)locateTarget(target.messageId,target.noticeId)else retry++}){Text("重新读取提醒")}}
  // One compact action row; the return-latest control overlays the message pane.
  AnimatedVisibility(searchVisible&&(group?.optBoolean("assignmentSubmissionEnabled")==true||(!demo&&id==caps.assignmentGroupId))){Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically){
   Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically){
    if((financeData?.optLong("ownOutstandingCents")?:0)>0)TextButton({contributionForm=true}){Text("乐捐",color=Color.Red,fontWeight=FontWeight.Bold,fontSize=14.sp)}
    ChatHomeworkProgress(api,me,demo,retry,!busy&&caps.upload){type,date->
     if(type=="steps"&&huaweiHealthPhone&&onHealthSteps!=null)onHealthSteps()
     else{homeworkDate=date;homeworkType=type}
    }
   }
   TextButton({privateDirectory=true}){Text("私聊",fontSize=14.sp)}
  }}
  if(!demo&&id==caps.assignmentGroupId){HomeworkLeavePending(api,id,demo,retry){mid->locateTarget(mid)};TravelPending(api,id,demo,retry){mid->locateTarget(mid)}}
  if(homeworkPicker)ChatHomeworkTypePicker(homeworkDate,onDate={homeworkDate=it},onType={homeworkPicker=false;homeworkType=it},onClose={homeworkPicker=false})
  homeworkType?.let{type->key(id,homeworkDate,type){QuickHomeworkSubmit(api,me,homeworkDate,type,demo,caps,onCaptureActive={},onClose={homeworkType=null;retry++},onSubmitted={
   homeworkType=null;historyMode=false;followTail=true
   scope.launch{try{val fresh=api.call("/social/conversations/$id/messages");val latest=mergeBridgeChatRows(messages,jsonRows(fresh.getJSONArray("items")),{it.getString("messageId")},{it.getInt("seq")});if(latest.isNotEmpty())list.requestScrollToItem(latest.lastIndex);messages=latest;before=if(fresh.isNull("nextCursor"))null else fresh.getInt("nextCursor");after=null;error=""}catch(e:CancellationException){throw e}catch(e:Exception){error="作业已提交，群消息刷新失败：${friendly(e)}"}finally{retry++}}
  })}}
  Box(Modifier.weight(1f).fillMaxWidth()){
  LazyColumn(Modifier.fillMaxSize().nestedScroll(searchScroll).graphicsLayer{alpha=if(initialTailVisible)1f else 0f}.then(if(initialTailVisible)Modifier else Modifier.clearAndSetSemantics{}),userScrollEnabled=initialTailVisible,state=list,contentPadding=PaddingValues(horizontal=10.dp,vertical=14.dp),verticalArrangement=Arrangement.spacedBy(18.dp)){
   itemsIndexed(messages,key={_,m->m.getString("messageId")}){index,m->
    val origin=m.optJSONObject("sourceOrigin");val imported=origin?.optString("kind")=="wechat"
    chatTimelineLabel(bridgeChatStamp(m),messages.getOrNull(index-1)?.let(::bridgeChatStamp),chatNow)?.let{label->Text(label,Modifier.fillMaxWidth(),fontSize=13.sp,color=OaPalette.TextSub,textAlign=androidx.compose.ui.text.style.TextAlign.Center)}
    val mine=m.getString("senderId")==me.id
    val assets=jsonRows(m.optJSONArray("attachments"));val body=bridgeCaption(imported,m.optString("text"),assets.map{it.optString("originalName")});val mediaOnly=assets.isNotEmpty()&&assets.all{it.optString("contentType").startsWith("image/")||it.optString("contentType").startsWith("video/")}
    if(actionsUi.selecting)Row(verticalAlignment=Alignment.CenterVertically){Checkbox(m.getString("messageId") in actionsUi.selected,{actionsUi.choose(m)});Text(if(m.getString("messageId") in actionsUi.selected)"已选"else "选择消息",fontSize=13.sp)}
    val systemNotice=if(imported)bridgeSystemNotice(origin?.optString("sourceEventKind"),m.optString("text"),origin?.optString("sourceSenderName"),m.optString("senderName"))else null
    if(systemNotice!=null)ChatSourceSystemNotice(systemNotice)else if(!m.optString("recalledAt").isNullOrBlank()&&!m.isNull("recalledAt")){Text(m.optString("text"),Modifier.fillMaxWidth().combinedClickable(onClick={},onLongClick={actionsUi.choose(m)}),fontSize=13.sp,color=OaPalette.TextSub,textAlign=androidx.compose.ui.text.style.TextAlign.Center)}else ChatMessageFrame(mine, m.optString("senderName")+if(m.optBoolean("senderIsBot"))" · AI"else "",m.optBoolean("senderIsBot"),m.getString("messageId")==locatedMessage||m.getString("messageId") in actionsUi.selected,{if(!mine&&!openingAssistant&&!actionsUi.selecting&&!demo){openingAssistant=true;scope.launch{try{val r=api.call("/social/conversations","POST",requestData().put("memberId",m.getString("senderId")));if(r.getString("conversationId")!=id)infoPeer=r.getString("conversationId") to m.optString("senderName")}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{openingAssistant=false}}}},chrome=if(mediaOnly)ChatBubbleChrome.Media else if(assets.isNotEmpty()||standaloneChatLink(m.optString("text")))ChatBubbleChrome.File else ChatBubbleChrome.Text,readCount=if(m.isNull("readCount"))null else m.optInt("readCount"),group=group!=null,avatarLabel=chatMemberAvatarNumber(m,jsonRows(group?.optJSONArray("members")),me.id,me.studentNo),onLongPress={actionsUi.choose(m)},onClick={if(actionsUi.selecting)actionsUi.choose(m)}){
      if(!imported)m.optJSONObject("reply")?.let{reply->ChatQuotedMessage(reply,api,false){locateTarget(reply.optString("messageId"),ackMention=false)}}
      if(m.optJSONObject("assignmentSubmission")==null||assets.isEmpty())if(body.isNotBlank()&&!standaloneChatLink(body)){
       val markdown=m.optJSONObject("markdown")?.takeIf{it.optString("format")=="markdown"}
       val keyword=if(m.getString("messageId")==locatedMessage)locatedQuery else ""
       if(markdown!=null)AssistantMarkdownText(markdown,me.id,keyword,onOpenLink=::openMessageLink)else MentionMessageText(body,m.optJSONArray("mentions"),me.id,keyword,if(imported)m.optJSONObject("sourceVisualBody")else null)
      }
      ChatLinkCards(api,id,m.getString("messageId"),m.optString("text"),demo,::openMessageLink,{actionsUi.choose(m)},if(actionsUi.selecting)({actionsUi.choose(m)})else null)
      (m.optJSONObject("homeworkLeave")?:m.optJSONObject("travelRequest"))?.let{leave->val decisionPath=if(m.optJSONObject("travelRequest")!=null)"travel-requests"else "homework-leaves";HomeworkLeaveCard(leave,{decision->scope.launch{leaveDeciding=true;try{api.call("/social/conversations/$id/$decisionPath/${leave.getString("requestId")}/decision","POST",requestData().put("decision",decision));val r=api.call("/social/conversations/$id/messages/${m.getString("messageId")}/context");messages=mergeBridgeChatRows(messages,jsonRows(r.getJSONArray("items")),{it.getString("messageId")},{it.getInt("seq")});retry++;error=""}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{leaveDeciding=false}}},leaveDeciding)}
      CompositionLocalProvider(LocalChatSearchKeyword provides if(m.getString("messageId")==locatedMessage)locatedQuery else ""){
       assets.forEach {
        ChatAttachmentCard(chatAsset(it), api, mine, onLongPress = { actionsUi.choose(m) },
         onSelect = if (actionsUi.selecting) ({ actionsUi.choose(m) }) else null,
         openDocumentsInApp = group != null || id == caps.assignmentGroupId)
       }
      }
      if(imported)m.optJSONObject("reply")?.let{reply->ChatQuotedMessage(reply,api,true){locateTarget(reply.optString("messageId"),ackMention=false)}}
      m.optJSONObject("financeExpense")?.let{r->FinanceExpenseCard(api,id,r){fresh->messages=messages.map{row->if(row.optString("messageId")==m.optString("messageId")&&row.optJSONObject("financeExpense")!=null)JSONObject(row.toString()).put("financeExpense",fresh)else row};retry++}}
      ChatReleaseNotice(m)
      jsonRows(m.optJSONArray("sources")).forEach{source->if(source.optString("assignmentId").isBlank())Text("[${source.optInt("number")}] ${source.optString("date")} · ${source.optString("name")} · 个人记忆",fontSize=14.sp,color=OaPalette.TextSub)else TextButton({scope.launch{try{sourceAssignment=api.detail(source.getString("assignmentId"))}catch(e:Exception){error=friendly(e)}}}){Text("[${source.optInt("number")}] 查看原作业 · ${source.optString("date")} ${source.optString("name")}",fontSize=14.sp)}}
    }

   }
   items(files,key={"pending-"+it.id}){f->ChatMessageFrame(true,me.name,false,false,{},chrome=if(localMediaKind(f)=="file")ChatBubbleChrome.File else ChatBubbleChrome.Media){PendingMediaCard(f,if(sending)transfer?.takeIf{it.fileId==f.id}?:MediaTransfer(f.id,TransferStage.Preparing)else null,sendFailed,onRemove=if(busy)null else ({removePreparedMedia(context,f);File(f.path).delete();files=files.filter{it.id!=f.id};uploadedIds.remove(f.id)}))}}
  }
   if(!initialTailVisible&&error.isBlank())CircularProgressIndicator(Modifier.align(Alignment.Center))
   if(historyMode)Surface(modifier=Modifier.align(Alignment.BottomEnd).padding(10.dp),shape=RoundedCornerShape(20.dp),color=Color.White,shadowElevation=3.dp){TextButton({scope.launch{try{val r=api.call("/social/conversations/$id/messages");val latest=jsonRows(r.getJSONArray("items"));if(latest.isNotEmpty())list.requestScrollToItem(latest.lastIndex);followTail=true;messages=latest;before=if(r.isNull("nextCursor"))null else r.getInt("nextCursor");after=null;historyMode=false}catch(e:Exception){error=friendly(e)}}}){Text("回到最新消息")}}
  }
  if(after!=null)TextButton({scope.launch{try{val r=api.call("/social/conversations/$id/messages?after=$after");messages=mergeBridgeChatRows(messages,jsonRows(r.getJSONArray("items")),{it.getString("messageId")},{it.getInt("seq")});after=if(r.isNull("afterCursor"))null else r.getInt("afterCursor")}catch(e:Exception){error=friendly(e)}}}){Text("加载后续消息")}
  if(busy&&files.isEmpty())Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){MediaProgressRing(MediaTransfer("",TransferStage.Preparing))}
  if(actionsUi.selecting)ChatSelectionBar(actionsUi)
  actionsUi.quote?.let{q->Row(Modifier.fillMaxWidth().background(Color(0xFFEDEFF2)).padding(start=12.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("引用 ${q.optString("senderName")}",fontSize=13.sp,color=OaPalette.TextSub);Text(readableChatMessage(q),fontSize=14.sp,maxLines=2)};TextButton({actionsUi.quote=null}){Text("取消引用")}}}
  if(!actionsUi.selecting)ChatComposer(composer,{next->if(next.text.length<=4000){val previous=composer.text;composer=next;if(next.selection.collapsed&&(group!=null||id==caps.assignmentGroupId||(demo&&id=="demo-all-members")))newlyTypedMention(previous,next.text,next.selection.start)?.let{mentionStart=it}}else error="单条消息最多4000字"},inputFocus,busy,files.isNotEmpty(),active,mentionStart!=null||settings||searchOpen||homeworkPicker||homeworkType!=null||actionsUi.menu!=null||actionsUi.forwarding!=null||actionsUi.deleting!=null,
   onPick={mime->if(mime=="image/*"||mime=="video/*"){if(files.size>=9)error="单条消息最多9份附件"else galleryMime=mime}else picker.launch(arrayOf(mime))},onRecorded={stageChatFiles(listOf(it),true)},onError={error=it},onSend={scope.launch{sendChatFiles()}})

 }}
}

@Composable fun GroupSettingsDialog(api:ArchiveApi,id:String,onClose:()->Unit,onGone:()->Unit){
 var data by remember{mutableStateOf<JSONObject?>(null)};var directory by remember{mutableStateOf<List<JSONObject>>(emptyList())};var name by remember{mutableStateOf("")};var announcement by remember{mutableStateOf("")};var error by remember{mutableStateOf("")};var retry by remember{mutableIntStateOf(0)};var busy by remember{mutableStateOf(false)};var adding by remember{mutableStateOf(false)};var selected by remember{mutableStateOf(setOf<String>())};var confirm by remember{mutableStateOf<JSONObject?>(null)};val scope=rememberCoroutineScope()
 LaunchedEffect(retry){try{val r=api.call("/social/groups/$id");data=r;name=r.getString("name");announcement=r.optString("announcement");directory=jsonRows(api.call("/social/directory").getJSONArray("members"))}catch(e:Exception){error=friendly(e)}}
 fun change(payload:JSONObject,gone:Boolean=false){scope.launch{busy=true;try{payload.put("revision",data!!.getInt("revision")).put("clientRequestId",UUID.randomUUID().toString());api.call("/social/groups/$id","PATCH",payload);if(gone)onGone()else{adding=false;selected=emptySet();retry++};confirm=null}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e);retry++}finally{busy=false}}}
 confirm?.let{payload->AlertDialog(onDismissRequest={confirm=null},title={Text("确认群操作")},text={Text("${payload.optString("description")}；群与消息历史保留。")},confirmButton={TextButton({val op=payload.getString("operation");payload.remove("description");change(payload,op=="leave"||op=="disband")},enabled=!busy){Text("确认")}},dismissButton={TextButton({confirm=null}){Text("取消")}})}
 FullPage("群资料",onClose){LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
  item{ErrorLine(error);if(data==null)TextButton({retry++}){Text("重新读取")}}
  data?.let{d->val owner=d.optString("role")=="owner";val admin=owner||d.optString("role")=="admin";val members=jsonRows(d.getJSONArray("members"));val stopped=d.optBoolean("disbanded");val fixed=d.optBoolean("fixedAllMemberGroup")
   item{PageCard("群名称与公告"){OutlinedTextField(name,{name=it.take(40)},Modifier.fillMaxWidth(),label={Text("群名称")},enabled=admin&&!busy&&!stopped);OutlinedTextField(announcement,{announcement=it.take(4000)},Modifier.fillMaxWidth(),label={Text("群公告")},enabled=admin&&!busy&&!stopped);if(admin&&!stopped)Button({change(JSONObject().put("operation","update").put("name",name).put("announcement",announcement))},enabled=!busy&&name.isNotBlank()){Text("保存群资料")};Text(if(stopped)"群已解散"else "队友 ${members.count{!it.optBoolean("isBot")}} 人 · AI ${members.count{it.optBoolean("isBot")}} 位 · ${when(d.optString("role")){"owner"->"你是群主";"admin"->"你是管理员";else->"普通成员"}}",fontSize=14.sp)}}
   if(admin&&!stopped&&!fixed)item{OutlinedButton({adding=!adding},enabled=!busy){Text(if(adding)"收起添加成员"else "添加成员")}}
   if(adding)items(directory.filter{p->p.optBoolean("active")&&members.none{it.getString("memberId")==p.getString("memberId")}}){p->val mid=p.getString("memberId");Row(verticalAlignment=Alignment.CenterVertically){Checkbox(mid in selected,{selected=if(it)selected+mid else selected-mid});Text(p.getString("name"))}}
   if(adding)item{Button({change(JSONObject().put("operation","add").put("memberIds",JSONArray(selected.toList())))},enabled=!busy&&selected.isNotEmpty()){Text("确认添加 ${selected.size} 人")}}
   items(members,key={it.getString("memberId")}){m->val mid=m.getString("memberId");val role=m.getString("role");PageCard(m.getString("name")){Text(if(m.optBoolean("isBot"))"AI 助手 · ${m.optString("description")}"else "学号 ${m.optString("studentNo")} · ${when(role){"owner"->"群主";"admin"->"管理员";else->"成员"}}",fontSize=14.sp)
    if(!stopped&&mid!=api.member?.id){if(owner&&role!="owner"&&!m.optBoolean("isBot"))Row{TextButton({change(JSONObject().put("operation","setAdmin").put("memberId",mid).put("isAdmin",role!="admin"))},enabled=!busy){Text(if(role=="admin")"取消管理员"else "设管理员")};TextButton({confirm=JSONObject().put("operation","transfer").put("memberId",mid).put("description","将群主转让给${m.getString("name")}")},enabled=!busy){Text("转让群主")}}
     if(!fixed&&admin&&role!="owner"&&!m.optBoolean("isBot")&&(owner||role!="admin"))TextButton({confirm=JSONObject().put("operation","remove").put("memberId",mid).put("description","移除${m.getString("name")}")},enabled=!busy){Text("移出群聊",color=MaterialTheme.colorScheme.error)}
    }
   }}
   if(!stopped&&!fixed)item{OutlinedButton({confirm=JSONObject().put("operation",if(owner)"disband"else "leave").put("description",if(owner)"解散本群，所有成员不能再发消息"else "退出群聊，退出后不能读取群消息")},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(if(owner)"解散群聊"else "退出群聊",color=MaterialTheme.colorScheme.error)}}
  }
 }}
}
