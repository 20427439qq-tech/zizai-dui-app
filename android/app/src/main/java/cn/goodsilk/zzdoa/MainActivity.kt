package cn.goodsilk.zzdoa

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.io.File
import androidx.lifecycle.ViewModelProvider

class MainActivity:ComponentActivity() {
 private var notificationTarget by mutableStateOf<PushTarget?>(null)
 private fun receiveNotification(value:android.content.Intent?){val store=PushStore(this);pushTarget(value)?.let{store.saveTarget(it)};notificationTarget=store.target()}
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window,false);createMentionChannel(this);receiveNotification(intent);setContent{ZzdTheme{ZzdApp(notificationTarget){notice->PushStore(this).clearTarget(notice);notificationTarget=PushStore(this).target()}}}}
 override fun onNewIntent(intent:android.content.Intent){super.onNewIntent(intent);setIntent(intent);receiveNotification(intent)}
}
fun friendly(e:Throwable):String = when(e){is ApiFailure->e.message;is java.net.UnknownHostException->"网络连接失败，请检查网络后重试";is java.net.SocketTimeoutException->"请求超时，请查询状态后重试";else->e.message?.takeIf{it.isNotBlank()&&!it.contains("https://")}?:"操作未完成，请重试"}
@Composable fun ZzdApp(notificationTarget:PushTarget?=null,sharedContent:(@Composable (ArchiveApi,Member)->Unit)?=null,onNotificationConsumed:(String)->Unit={}){
 val context=LocalContext.current
 val api=remember{ArchiveApi(context.applicationContext)}
 var identity by remember{mutableStateOf<Member?>(null)}
 var catalog by remember{mutableStateOf<Catalog?>(null)}
 var demo by rememberSaveable{mutableStateOf(false)}
 var busy by remember{mutableStateOf(false)}
 var generation by remember{mutableIntStateOf(0)}
 var passwordSaved by remember{mutableStateOf(false)}
 var error by remember{mutableStateOf("")};var restoreRetry by remember{mutableIntStateOf(0)}
 val scope=rememberCoroutineScope();var authJob by remember{mutableStateOf<Job?>(null)}
 val passwordGate by api.passwordChangeRequired.collectAsState()
 fun enterDemo(){generation++;authJob?.cancel();demo=true;identity=Demo.member;catalog=Demo.catalog();busy=false;error=""}
 suspend fun loadSession(me:Member,attempt:Int){
  if(attempt!=generation)return
  identity=me;demo=false
  if(!me.passwordChangeRequired)passwordSaved=false
  if(!me.passwordChangeRequired&&!api.passwordChangeRequired.value&&!me.canManagePasswords){val list=api.catalog();if(attempt==generation)catalog=list}
 }
 fun logout(){
  generation++;authJob?.cancel();busy=true
  authJob=scope.launch{var message="";if(!demo)try{try{revokePush(api)}catch(_:Exception){};api.logout()}catch(e:Exception){message="本机已退出，服务器退出状态未确认：${friendly(e)}"};identity=null;catalog=null;demo=false;passwordSaved=false;busy=false;error=message;api.clearSession()}
 }
 LaunchedEffect(restoreRetry){val attempt=generation;if(demo){identity=Demo.member;catalog=Demo.catalog()}else{busy=true;try{loadSession(api.me(),attempt)}catch(e:CancellationException){throw e}catch(e:Exception){if(attempt==generation&&(e as? ApiFailure)?.status!=401)error=friendly(e)}finally{if(attempt==generation)busy=false}}}
 LaunchedEffect(passwordGate){if(passwordGate){error="";catalog=null}}
 val me=identity
 if(me!=null&&!demo&&(passwordGate||me.passwordChangeRequired)){
  RequiredPasswordChangeScreen(me,busy,error,passwordSaved,onSubmit={password,confirmation->
   if(!busy){busy=true;error="";val attempt=generation;authJob=scope.launch{try{if(!passwordSaved){api.changePassword(password,confirmation);passwordSaved=true};val fresh=api.me();loadSession(fresh,attempt)}catch(e:CancellationException){throw e}catch(e:Exception){if(attempt==generation)error=friendly(e)}finally{if(attempt==generation)busy=false}}}
  },onRefresh={if(!busy){busy=true;error="";val attempt=generation;authJob=scope.launch{try{loadSession(api.me(),attempt)}catch(e:CancellationException){throw e}catch(e:Exception){if(attempt==generation)error=friendly(e)}finally{if(attempt==generation)busy=false}}}},onLogout=::logout)
 }else if(me!=null&&!demo&&me.canManagePasswords){
  key(me.id){if(sharedContent!=null)sharedContent(api,me)else PasswordAdminHome(api,me,::logout)}
 }else if((identity==null||catalog==null)&&api.hasStoredSession()&&error.isNotBlank()){
  Column(Modifier.fillMaxSize().background(OaPalette.PageBg).statusBarsPadding().navigationBarsPadding().padding(28.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){Text("登录状态已保留",fontSize=22.sp);Text(error,Modifier.padding(vertical=18.dp));Button({error="";restoreRetry++}){Text("重新连接")};TextButton(::logout){Text("退出登录")}}
 }else if(me==null){LoginScreen(busy,error,allowDemo=sharedContent==null,onDemo={enterDemo()},onLogin={no,pw->generation++;val attempt=generation;authJob=scope.launch{busy=true;error="";try{loadSession(api.login(no,pw),attempt)}catch(e:CancellationException){throw e}catch(e:Exception){if(attempt==generation)error=friendly(e)}finally{if(attempt==generation)busy=false}}})}
 else if(catalog==null){Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator()}}
 else key(me.id,demo){if(sharedContent!=null)sharedContent(api,me)else SessionScreen(api,me,catalog!!,demo,notificationTarget,onNotificationConsumed,onSessionExpired={generation++;authJob?.cancel();api.clearSession();identity=null;catalog=null;busy=false;error="请重新登录，登录后将定位到提醒消息。"},onLogout=::logout)}
}

@Composable private fun LoginScreen(busy:Boolean,error:String,allowDemo:Boolean=true,onDemo:()->Unit,onLogin:(String,String)->Unit){
 var student by rememberSaveable{mutableStateOf("")};var password by remember{mutableStateOf("")};var visible by rememberSaveable{mutableStateOf(false)}
 Column(Modifier.fillMaxSize().background(OaPalette.PageBg).statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal=32.dp,vertical=44.dp),horizontalAlignment=Alignment.CenterHorizontally){
  Spacer(Modifier.height(24.dp));Box(Modifier.size(84.dp).background(OaPalette.Primary,RoundedCornerShape(22.dp)),contentAlignment=Alignment.Center){Text("自在",color=Color.White,fontSize=26.sp,fontWeight=FontWeight.Bold)}
  Spacer(Modifier.height(18.dp));Text("自在队OA",fontSize=26.sp,fontWeight=FontWeight.SemiBold);Text("每日积累 · 有迹可循",color=OaPalette.TextSub,modifier=Modifier.padding(top=8.dp,bottom=28.dp))
  OutlinedTextField(student,{student=it},Modifier.fillMaxWidth(),label={Text("姓名")},placeholder={Text("通讯录中的完整姓名")},singleLine=true,enabled=!busy)
  Spacer(Modifier.height(14.dp));OutlinedTextField(password,{password=it},Modifier.fillMaxWidth(),label={Text("密码")},singleLine=true,enabled=!busy,visualTransformation=if(visible)VisualTransformation.None else PasswordVisualTransformation(),trailingIcon={TextButton({visible=!visible}){Text(if(visible)"隐藏" else "显示")}})
  if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error,modifier=Modifier.padding(top=12.dp))
  Button(onClick={val p=password;password="";onLogin(student.trim(),p)},enabled=!busy&&student.isNotBlank()&&password.isNotBlank(),modifier=Modifier.fillMaxWidth().padding(top=24.dp).height(50.dp),shape=RoundedCornerShape(14.dp)){if(busy)CircularProgressIndicator(Modifier.size(22.dp),strokeWidth=2.dp,color=Color.White)else Text("登录自在队",fontSize=16.sp)}
  Text("使用通讯录中的姓名登录\n网站与 OA 使用同一姓名和密码",color=OaPalette.TextSub,fontSize=14.sp,modifier=Modifier.padding(top=18.dp))
  if(allowDemo){OutlinedButton(onClick=onDemo,modifier=Modifier.fillMaxWidth().padding(top=22.dp).heightIn(min=48.dp)){Text("查看界面演示")}
  Text("演示不读取真实作业，不生成正式打卡或乐捐",fontSize=13.sp,color=OaPalette.TextSub,modifier=Modifier.padding(top=10.dp))}
  else Text("分享内容已保存在本机，登录后继续选择聊天发送。",fontSize=14.sp,color=OaPalette.TextSub,modifier=Modifier.padding(top=18.dp))
 }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun SessionScreen(api:ArchiveApi,me:Member,catalog:Catalog,demo:Boolean,notificationTarget:PushTarget?,onNotificationConsumed:(String)->Unit,onSessionExpired:()->Unit,onLogout:()->Unit){
 val context=LocalContext.current
 val updater=remember{ViewModelProvider(requireNotNull(context.hostActivity()))[AppUpdateModel::class.java]}
 val updateState by updater.status.collectAsState();val active=foreground();var versionNotes by rememberSaveable{mutableStateOf(false)}
 LaunchedEffect(me.id,demo,active){if(active&&!demo){delay(300);HomeworkUploads.resume(api.context,me.id)}}
 var tab by rememberSaveable{mutableIntStateOf(0)};var ledger by rememberSaveable{mutableStateOf(false)};var archive by rememberSaveable{mutableStateOf(false)}
 var checkinRules by rememberSaveable{mutableStateOf(false)}
 var checkinList by rememberSaveable{mutableStateOf(false)}
 var checkinListRevision by remember{mutableIntStateOf(0)}
 val sessionEntry=remember{ViewModelProvider(requireNotNull(context.hostActivity()))[SessionEntryModel::class.java]}
 var entryReady by remember{mutableStateOf(false)}
 var groupReturnTab by rememberSaveable{mutableIntStateOf(4)}
 var conversation by rememberSaveable{mutableStateOf("")};var conversationName by rememberSaveable{mutableStateOf("")}
 LaunchedEffect(me.id,demo){
  if(sessionEntry.enter("${me.id}:$demo")){tab=0;conversation="";conversationName="";ledger=false;archive=false;versionNotes=false;checkinRules=false;checkinList=false;groupReturnTab=4}
  entryReady=true
 }
 val pushModel=remember{ViewModelProvider(requireNotNull(context.hostActivity()))[PushModel::class.java]}
 val refreshedToken by PushStore.tokenChanged.collectAsState()
 var pushError by remember{mutableStateOf("")}
 val holder=rememberSaveableStateHolder()
 var mediaLocked by remember{mutableStateOf(false)}
 var unreadMentionCount by remember{mutableIntStateOf(0)}
 LaunchedEffect(active,demo){if(active&&!demo)while(true){try{val rows=jsonRows(api.call("/social/conversations").getJSONArray("items"));unreadMentionCount=rows.sumOf{it.optInt("mentionCount")}}catch(e:CancellationException){throw e}catch(_:Exception){};delay(4000)}}
 var caps by remember{mutableStateOf(Capabilities())};var capError by remember{mutableStateOf("")}
 LaunchedEffect(Unit){if(!demo)try{caps=api.capabilities()}catch(e:CancellationException){throw e}catch(e:Exception){if((e as? ApiFailure)?.status==401&&notificationTarget!=null)onSessionExpired()else capError=friendly(e)}}
 LaunchedEffect(active,tab){if(active&&tab==0&&!demo)updater.check()}
 LaunchedEffect(active,demo,me.id,refreshedToken){if(active&&!demo){createMentionChannel(context);pushModel.refresh(api,me.id,notificationAllowed(context))}}
 LaunchedEffect(notificationTarget,caps.assignmentGroupId,demo,active){
  val target=notificationTarget
  if(active&&!demo&&target!=null){
   if(target.memberId!=me.id){pushError="这条通知属于其他账号，请切换到被提醒的账号。"}
   else if(caps.assignmentGroupId.isNotBlank())try{
    require(target.conversationId==caps.assignmentGroupId){"通知不是当前全员群的消息"}
    val group=api.call("/social/groups/${target.conversationId}")
    conversation=target.conversationId;conversationName=group.getString("name");tab=0;pushError=""
   }catch(e:CancellationException){throw e}catch(e:Exception){if((e as? ApiFailure)?.status==401)onSessionExpired()else pushError="无法打开这条通知：${friendly(e)}"}
  }
 }
 if(checkinList)TeamCheckinDialog(api,demo){checkinList=false;checkinListRevision++}
 if(checkinRules)CheckinRulesDialog({checkinRules=false},{checkinRules=false;ledger=true})
 if(!demo)UpdateDialogs(updater)
 if(!demo)PushPermissionPrompt(api,me,pushModel)
 if(versionNotes)VersionNotesScreen{versionNotes=false}
 if(pushError.isNotBlank())AlertDialog(onDismissRequest={pushError=""},title={Text("消息提醒")},text={Text(pushError)},confirmButton={TextButton({notificationTarget?.let{onNotificationConsumed(it.noticeId)};pushError=""}){Text("关闭提醒")}})
 val labels=listOf("群聊","财务","学习","活动","我的");val icons=listOf(Icons.Default.Email,Icons.Default.Person,Icons.Default.List,Icons.Default.DateRange,Icons.Default.AccountCircle)
 if(!entryReady){Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator()};return}
 if(conversation.isNotBlank()){ConversationDialog(api,me,conversation,conversationName,demo,caps,notificationTarget?.takeIf{!demo&&it.memberId==me.id&&it.conversationId==conversation},onNotificationConsumed,onSessionExpired,onOpenAssistant={cid,cname->conversation=cid;conversationName=cname;tab=1},onHealthSteps={conversation="";tab=2}){conversation="";if(tab==0)tab=groupReturnTab};return}
 fun openChat(id:String,name:String){conversation=id;conversationName=name}
 val statusColor=if(tab==1||tab==3)Color(0xFFEDEDED)else OaPalette.PageBg
 LightPageStatusBar(statusColor)
 Scaffold(modifier=Modifier.pageStatusBarBackdrop(statusColor),containerColor=OaPalette.PageBg,topBar={if(ledger||archive||tab==2||tab==4)TopAppBar(title={Column{Text(if(ledger)"我的乐捐" else if(archive)"作业档案" else labels[tab]);if((tab!=2&&tab!=4&&!archive)||ledger)Text(if(demo)"合成演示 · 不计正式打卡" else "${me.name} · ${me.studentNo}",fontSize=13.sp,color=OaPalette.TextSub)}},actions={if(archive)WebsiteEntry(api,me,demo,compact=true);if(ledger)TextButton({checkinRules=true}){Text("规则")};if(tab==2&&!ledger&&!archive){TextButton({archive=true}){Text("历史")};TextButton({checkinList=true}){Text("列表")}}},colors=TopAppBarDefaults.topAppBarColors(containerColor=OaPalette.PageBg),navigationIcon={if(ledger||archive)TextButton({ledger=false;archive=false}){Text("返回")}})},bottomBar={if(!ledger&&!archive)NavigationBar(containerColor=Color(0xFFEDEDED)){labels.forEachIndexed{i,label->NavigationBarItem(selected=tab==i,onClick={if(i==0&&tab!=0)groupReturnTab=tab;tab=i},enabled=!mediaLocked,icon={BadgedBox(badge={if(i==0&&unreadMentionCount>0)Badge{Text(unreadMentionCount.coerceAtMost(99).toString())}}){Icon(icons[i],label)}},label={Text(label,fontSize=13.sp)},colors=NavigationBarItemDefaults.colors(selectedIconColor=OaPalette.Primary,selectedTextColor=OaPalette.Primary,indicatorColor=Color.Transparent))}}}){padding->
  Box(Modifier.padding(padding).fillMaxSize()){
   if(ledger){BackHandler{ledger=false};LedgerScreen(api,me,demo)}else if(archive){BackHandler{archive=false};holder.SaveableStateProvider("archive"){ArchiveScreen(api,me,catalog,demo)}}else holder.SaveableStateProvider("tab$tab"){when(tab){
    0->DefaultGroupEntry(api,demo,::openChat)
    1->FinanceScreen(api,me,demo,caps.assignmentGroupId)
    2->CheckinHome(api,me,catalog,demo,caps,onLedger={ledger=true},onCaptureActive={mediaLocked=it},externalRevision=checkinListRevision)
    3->ActivitiesScreen(api,me,demo)
    4->ProfileScreen(me,demo,caps,capError,pushControl={if(!demo)PushPermissionControl(api,me,pushModel)},updateState=updateState,onCheckUpdate={if(demo)versionNotes=true else updater.check(true)},onVersionNotes={versionNotes=true},onLedger={ledger=true},onArchive={archive=true},onLogout={sessionEntry.reset();onLogout()},api=api)
   }}
  }
 }
}
@Composable fun Notice(text:String,warning:Boolean=false){Surface(color=if(warning)Color(0xFFFFF3DD)else OaPalette.PrimarySoft,shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth()){Text(text,Modifier.padding(14.dp),fontSize=14.sp,color=if(warning)Color(0xFF775019)else OaPalette.Primary)}}
@Composable fun PageCard(title:String,content:@Composable ColumnScope.()->Unit){Card(colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){if(title.isNotBlank())Text(title,fontSize=18.sp,fontWeight=FontWeight.SemiBold);content()}}}
@Composable fun ErrorLine(error:String){if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error,fontSize=14.sp)}
@Composable fun LedgerScreen(api:ArchiveApi,me:Member,demo:Boolean){
 var books by remember{mutableStateOf<List<org.json.JSONObject>>(emptyList())};var loaded by remember{mutableStateOf(false)};var error by remember{mutableStateOf("")};var retry by remember{mutableIntStateOf(0)}
 val ledgerScroll=rememberScrollState()
 var financeProof by remember{mutableStateOf<org.json.JSONObject?>(null)}
 financeProof?.let{b->FinanceForm(api,me,b.getString("conversationId"),"contribution",b,openAlbum=true){financeProof=null;retry++};return}
 LaunchedEffect(retry){if(!demo)try{books=jsonRows(api.call("/ledger/me").getJSONArray("books"));loaded=true;error=""}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}
 fun amount(cents:Long)="%,.2f 元".format(cents/100.0)
 Column(Modifier.fillMaxSize().verticalScroll(ledgerScroll).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
  if(demo)Notice("合成演示 · 不读取或修改正式账本。",true)
  if(!demo)OutlinedButton({retry++}){Text("刷新账本")}
  if(!demo&&!loaded&&error.isBlank())LinearProgressIndicator(Modifier.fillMaxWidth())
  if(error.isNotBlank()){ErrorLine(error);TextButton({retry++}){Text("重新查询账本")}}
  if(demo)PageCard("当前账本"){Text("待查询",fontSize=28.sp);Text("演示不将未读取的余额显示为0。")}
  if(loaded&&books.isEmpty())Notice("当前所在群尚未启用自在账房。",true)
  books.forEach{b->PageCard(b.getString("name")){Text("余额 ${amount(b.getLong("balanceCents"))}",fontSize=24.sp);Text("已收 ${amount(b.getLong("receivedCents"))} · 待乐捐 ${amount(b.getLong("outstandingCents"))}");Text("收款二维码：待配置，请向管理员确认付款方式。",fontSize=14.sp);val automation=b.optJSONObject("automation");Text(if(automation?.optInt("enabled")==1)"自动查漏已启用：${automation.optString("startDate")}起，22:00查漏，次日12:00催缴。"else "自动查漏尚未在本群启用。",fontSize=14.sp);Text("本人记录",fontSize=18.sp);jsonRows(b.optJSONArray("leaveAdjustments")).forEach{a->Text("${a.optString("date")} ${Rules.types[a.optString("type")].orEmpty()} · ${if(a.optString("kind")=="waived")"请假免算"else "请假涉及已缴款，保留流水待核"}",fontSize=14.sp)};val own=jsonRows(b.getJSONArray("ownCharges"));if(own.isEmpty())Text("本人暂无乐捐记录");own.forEach{c->Text("${c.getString("date")} ${c.getString("typeName")} · ${amount(c.getLong("amountCents"))} · ${if(c.getBoolean("paid"))"已乐捐"else if(c.optString("status")=="pending")"待财务确认"else "待乐捐"}",fontSize=14.sp)}
   own.filter{it.optString("status")=="unpaid"}.groupBy{it.getString("date")}.forEach{(date,charges)->
    Text("$date 乐捐截止 ${Rules.displayTime(charges.first().optString("paymentDeadline"))}",fontSize=14.sp)
    Button({financeProof=org.json.JSONObject().put("conversationId",b.getString("conversationId")).put("ownCharges",org.json.JSONArray(charges))}){Text("上传付款截图 · ${amount(charges.sumOf{it.getLong("amountCents")})}")}
   }
   Text("来源：${b.getString("source")}\n截至 ${Rules.displayTime(b.getString("checkedAt"))}",fontSize=13.sp,color=OaPalette.TextSub)}}
  PageCard("已确认规则"){Text("每人、每个违规项目1,000元；同一天三项共3,000元。");Text("作业当日22:00截止，乐捐次日12:00截止；请假通过后所选日期和项目免算乐捐，待审批或驳回不免算。");Text("群内 @自在账房 乐捐 日期 作业名称，附付款截图后由财务核实到账并确认；不能替其他队友记账。");Text("初始余额0元；仅登记应收不增加余额。自动逾期以本群启用日期为起点，不追溯更早历史；补交不取消乐捐。",fontSize=14.sp)}
 }
}
@Composable fun GroupScreen(demo:Boolean){
 var text by rememberSaveable{mutableStateOf("")};val messages=remember{mutableStateListOf("欢迎来到自在队。" to false,"作业通过打卡入口提交，档案可按日期查询。" to false)}
 Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
  Notice(if(demo)"会话界面演示 · 消息只存在于本次演示，不会发送给任何人。" else "自在队群会话待对接。打卡与档案可先使用下方入口。")
  Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){if(demo)messages.forEach{(value,mine)->Row(Modifier.fillMaxWidth(),horizontalArrangement=if(mine)Arrangement.End else Arrangement.Start){Surface(color=if(mine)OaPalette.Primary else Color.White,shape=RoundedCornerShape(14.dp),modifier=Modifier.widthIn(max=300.dp)){Text(value,Modifier.padding(14.dp),color=if(mine)Color.White else OaPalette.TextMain)}}}else PageCard("自在队群"){Text("暂未读取消息，不显示虚构未读数。",color=OaPalette.TextSub)}}
  Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){OutlinedTextField(text,{text=it.take(2000)},Modifier.weight(1f),placeholder={Text(if(demo)"输入演示消息" else "会话待接入")},enabled=demo,maxLines=4);Button({messages.add(text.trim() to true);text=""},enabled=demo&&text.isNotBlank()){Text("演示发送")}}
 }
}
