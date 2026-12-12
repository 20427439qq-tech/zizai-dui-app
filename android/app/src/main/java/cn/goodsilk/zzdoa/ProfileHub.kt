package cn.goodsilk.zzdoa

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable private fun HubRow(label:String,icon:ImageVector,status:String="",statusColor:Color=OaPalette.TextSub,enabled:Boolean=true,onClick:()->Unit){
 Row(Modifier.fillMaxWidth().heightIn(min=58.dp).clickable(enabled=enabled,onClick=onClick).padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
  Icon(icon,null,tint=OaPalette.Primary,modifier=Modifier.size(25.dp));Text(label,Modifier.weight(1f),fontSize=17.sp);if(status.isNotBlank())Text(status,fontSize=14.sp,color=statusColor);Text("›",fontSize=24.sp,color=OaPalette.TextSub)
 }
}
@Composable private fun HubGroup(content:@Composable ColumnScope.()->Unit){Surface(color=Color.White,shape=RoundedCornerShape(16.dp)){Column(content=content)}}
@Composable fun ProfileScreen(me:Member,demo:Boolean,caps:Capabilities,capError:String,pushControl:@Composable ()->Unit={},updateState:UpdateStatus,onCheckUpdate:()->Unit,onVersionNotes:()->Unit,onLedger:()->Unit,onArchive:()->Unit,onLogout:()->Unit,api:ArchiveApi?=null){
 val context=LocalContext.current;val client=api?:remember{ArchiveApi(context)};val active=foreground()
 var contactOpen by remember{mutableStateOf(false)};var memoryOpen by remember{mutableStateOf(false)};var notifications by remember{mutableStateOf(false)};var about by remember{mutableStateOf(false)};var diagnostics by remember{mutableStateOf(false)}
 var person by remember(me.id){mutableStateOf<JSONObject?>(null)};var profileError by remember{mutableStateOf("")};var reload by remember{mutableIntStateOf(0)}
 LaunchedEffect(me.id,active,contactOpen,reload){if(active&&!contactOpen){if(demo)person=JSONObject().put("memberId",me.id).put("name",me.name).put("studentNo",me.studentNo)else try{person=client.call("/social/directory/${me.id}").getJSONObject("member");profileError=""}catch(e:CancellationException){throw e}catch(e:Exception){profileError="个人资料读取失败"}}}
 if(contactOpen)ContactDialog(client,me,person?:JSONObject().put("memberId",me.id).put("name",me.name).put("studentNo",me.studentNo).put("active",true),demo,{contactOpen=false},{_,_->contactOpen=false},onSaved={person=it})
 if(memoryOpen)AiMemoryScreen(client,me){memoryOpen=false}
 if(notifications)FullPage("通知设置",{notifications=false}){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)){if(demo)Notice("演示不登记系统通知")else pushControl()}}
 if(about)FullPage("关于与更新",{about=false}){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
  PageCard("自在队OA"){Text("当前版本 v${BuildConfig.VERSION_NAME}",fontSize=16.sp);OutlinedButton(onCheckUpdate,enabled=updateState.phase !in listOf("checking","downloading"),modifier=Modifier.fillMaxWidth()){Text(when(updateState.phase){"checking"->"正在检查更新…";"downloading"->"正在下载 ${updateState.progress}%";else->"检查更新"})};ErrorLine(updateState.error);OutlinedButton(onVersionNotes,Modifier.fillMaxWidth()){Text("版本说明")}}
  HubGroup{HubRow("诊断信息",Icons.Default.Info){diagnostics=true}}
 }}
 if(diagnostics)FullPage("诊断信息",{diagnostics=false}){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)){
  PageCard("接入状态"){Text(if(demo)"当前资料来源：合成演示"else "档案与成员：作业网站");Text("作业上传 / OSS："+if(caps.upload)"已接通"else "待读取");Text("会话 / 通讯录："+if(caps.messages)"已接通"else "待读取");Text("活动："+if(caps.activities)"已接通"else "待读取");Text("乐捐账本："+if(caps.ledger)"已接通"else "待读取");ErrorLine(capError);Text("文件保存在本机不代表已正式提交。",fontSize=13.sp,color=OaPalette.TextSub)}
 }}
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=14.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
  Surface(onClick={contactOpen=true},color=Color.White,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
   Row(Modifier.padding(18.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)){
    GroupInfoAvatar(me.name,me.studentNo)
    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){Text(me.name,fontSize=22.sp,fontWeight=FontWeight.SemiBold);Text(when{profileError.isNotBlank()->profileError;person==null->"个人资料读取中…";contactIncomplete(person!!)->"个人资料待完善";else->"个人资料"},fontSize=14.sp,color=if(person?.let(::contactIncomplete)==true)Color(0xFFC62828)else OaPalette.TextSub)}
    Text("›",fontSize=24.sp,color=OaPalette.TextSub)
   }
  }
  if(profileError.isNotBlank())TextButton({reload++}){Text("重新读取资料")}
  HubGroup{
   HubRow("作业档案",Icons.Default.List,onClick=onArchive);HorizontalDivider(Modifier.padding(start=55.dp),color=OaPalette.Line)
   HubRow("我的乐捐",Icons.Default.Favorite,onClick=onLedger);HorizontalDivider(Modifier.padding(start=55.dp),color=OaPalette.Line)
   HubRow("AI 记忆",Icons.Default.AccountCircle,enabled=!demo){memoryOpen=true}
  }
  HubGroup{
   val registrationRevision by PushStore.registrationChanged.collectAsState()
   val enabled=!demo&&notificationAllowed(context)&&PushStore(context).wantsNotifications()
   val registered=remember(registrationRevision,me.id){PushStore(context).registeredFor(me.id)}
   HubRow("通知设置",Icons.Default.Notifications,if(demo)"演示"else if(enabled&&registered)"已登记"else if(enabled)"待登记"else "未开启",if(enabled&&registered)OaPalette.TextSub else Color(0xFFB56816)){notifications=true}
   HorizontalDivider(Modifier.padding(start=55.dp),color=OaPalette.Line)
   HubRow("关于与更新",Icons.Default.Info,"v${BuildConfig.VERSION_NAME}"){about=true}
  }
  Surface(onClick=onLogout,color=Color.White,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){Box(Modifier.heightIn(min=52.dp),contentAlignment=Alignment.Center){Text(if(demo)"退出演示"else "退出登录",fontSize=17.sp,color=OaPalette.Primary)}}
 }
}
