package cn.goodsilk.zzdoa

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.util.UUID

@Composable fun RequiredPasswordChangeScreen(me:Member,busy:Boolean,error:String,passwordSaved:Boolean=false,onSubmit:(String,String)->Unit,onRefresh:()->Unit,onLogout:()->Unit){
 // Credentials deliberately remain in non-saveable memory only.
 var password by remember(me.id){mutableStateOf("")};var confirmation by remember(me.id){mutableStateOf("")}
 BackHandler { }
 Column(Modifier.fillMaxSize().background(OaPalette.PageBg).statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
  Text("请修改初始密码",fontSize=26.sp)
  Text("${me.name}，请先设置个人密码，再进入自在队。",fontSize=16.sp)
  Text("新密码需为6至128位，不能使用初始密码2026。",fontSize=14.sp,color=OaPalette.TextSub)
  if(!passwordSaved){
  OutlinedTextField(password,{password=it},Modifier.fillMaxWidth(),label={Text("新密码")},singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation())
  OutlinedTextField(confirmation,{confirmation=it},Modifier.fillMaxWidth(),label={Text("确认新密码")},singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation())
  }else Text("新密码已保存，正在重新连接。",fontSize=16.sp)
  ErrorLine(error)
  val validation=PasswordSecurity.validation(password,confirmation)
  if(!passwordSaved&&password.isNotEmpty()&&confirmation.isNotEmpty()&&validation!=null)Text(validation,fontSize=14.sp,color=MaterialTheme.colorScheme.error)
  Button({val p=password;val c=confirmation;password="";confirmation="";onSubmit(p,c)},enabled=!busy&&(passwordSaved||validation==null),modifier=Modifier.fillMaxWidth()){Text(if(busy)"提交中"else if(passwordSaved)"重新连接并继续"else "保存新密码并继续")}
  TextButton(onRefresh,enabled=!busy){Text("重新检查登录状态")}
  TextButton(onLogout,enabled=!busy){Text("退出登录")}
 }
}

@Composable fun PasswordPolicyControl(api:ArchiveApi,me:Member){
 if(!me.canManagePasswords)return
 var policy by remember(me.id){mutableStateOf<PasswordPolicy?>(null)};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf("")};var retry by remember{mutableIntStateOf(0)}
 val scope=rememberCoroutineScope()
 LaunchedEffect(me.id,retry){try{policy=api.passwordPolicy();error=""}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}
 Column {
  Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
   Text(if(busy)"提交中"else if(policy==null&&error.isBlank())"二次改密 · 读取中"else "二次改密",fontSize=14.sp,color=if(busy)Color.Gray else OaPalette.TextMain)
   Switch(checked=policy?.requirePasswordChange?:false,enabled=policy!=null&&!busy,onCheckedChange={enabled->
    val current=policy
    if(current!=null&&!busy){busy=true;scope.launch{try{policy=api.updatePasswordPolicy(enabled,current.revision);error=""}catch(e:CancellationException){throw e}catch(e:ApiFailure){if(e.status==409){policy=null;error="设置已被更新，正在重新读取";retry++}else error=friendly(e)}catch(e:Exception){error=friendly(e)}finally{busy=false}}}
   })
  }
  if(error.isNotBlank())TextButton({error="";retry++},enabled=!busy){Text(error+" · 重试",fontSize=13.sp,modifier=Modifier.widthIn(max=220.dp))}
 }
}

@Composable fun ResetPasswordButton(api:ArchiveApi,me:Member,memberId:String,name:String){
 if(!me.canManagePasswords)return
 var confirm by remember(memberId){mutableStateOf(false)};var busy by remember(memberId){mutableStateOf(false)};var requestId by rememberSaveable(memberId){mutableStateOf("")};var message by remember(memberId){mutableStateOf("")}
 val scope=rememberCoroutineScope()
 TextButton({if(!busy){if(requestId.isBlank())requestId=UUID.randomUUID().toString();confirm=true;message=""}},enabled=!busy){Text(if(busy)"提交中"else "重置",fontSize=14.sp,color=if(busy)Color.Gray else OaPalette.Primary)}
 if(confirm)AlertDialog(onDismissRequest={if(!busy)confirm=false},title={Text("重置密码")},text={Column{Text("确认将$name 的密码重置为2026？");Text("对方当前登录会退出；开启二次改密后，需在登录时设置新密码。",fontSize=14.sp);ErrorLine(message)}},confirmButton={TextButton({if(!busy){busy=true;scope.launch{try{api.resetPassword(memberId,requestId);confirm=false;requestId="";message="已将$name 的密码重置为2026"}catch(e:CancellationException){throw e}catch(e:Exception){message=friendly(e)}finally{busy=false}}}},enabled=!busy){Text(if(busy)"提交中"else "确认重置",color=if(busy)Color.Gray else OaPalette.Primary)}},dismissButton={TextButton({confirm=false},enabled=!busy){Text("取消")}})
 if(!confirm&&message.isNotBlank())AlertDialog(onDismissRequest={message=""},title={Text("重置结果")},text={Text(message)},confirmButton={TextButton({message=""}){Text("知道了")}})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun PasswordAdminHome(api:ArchiveApi,me:Member,onLogout:()->Unit){
 var conversation by rememberSaveable(me.id){mutableStateOf("")};var conversationName by rememberSaveable(me.id){mutableStateOf("")}
 if(conversation.isNotBlank()){
  ConversationDialog(api,me,conversation,conversationName,false,onOpenAssistant={id,name->conversation=id;conversationName=name}){conversation="";conversationName=""}
  return
 }
 Scaffold(modifier=Modifier.statusBarsPadding().navigationBarsPadding(),containerColor=OaPalette.PageBg,topBar={TopAppBar(title={Text("私聊",fontSize=20.sp)},actions={PasswordPolicyControl(api,me);TextButton(onLogout){Text("退出")}},colors=TopAppBarDefaults.topAppBarColors(containerColor=Color(0xFFEDEDED)))}){padding->
  androidx.compose.foundation.layout.Box(Modifier.padding(padding)){DirectoryScreen(api,me,false){id,name->conversation=id;conversationName=name}}
 }
}
