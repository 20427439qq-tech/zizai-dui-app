package cn.goodsilk.zzdoa

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject

internal fun contactMissing(phone:String?,address:String?)=phone.isNullOrBlank()||address.isNullOrBlank()
internal fun contactIncomplete(p:JSONObject)=contactMissing(if(p.isNull("phone"))null else p.optString("phone"),if(p.isNull("address"))null else p.optString("address"))
@Composable internal fun ContactExport(api:ArchiveApi,me:Member,demo:Boolean,onError:(String)->Unit){
 val context=LocalContext.current;val scope=rememberCoroutineScope();var busy by remember{mutableStateOf(false)};var bytes by remember{mutableStateOf<ByteArray?>(null)}
 val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")){uri->
  val data=bytes;bytes=null
  if(uri==null||data==null)busy=false else scope.launch{try{require(api.member?.id==me.id){"登录状态已变化，请重新导出"};withContext(Dispatchers.IO){requireNotNull(context.contentResolver.openOutputStream(uri,"wt")){"无法写入所选文件"}.use{it.write(data)}};onError("已导出全部队友的最新姓名、电话和地址")}catch(e:CancellationException){throw e}catch(e:Exception){onError(friendly(e))}finally{busy=false}}
 }
 TextButton({if(demo)onError("演示不导出真实通讯录")else scope.launch{busy=true;onError("");try{val r=api.call("/social/directory/export");require(r.getString("contentType")=="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");val data=android.util.Base64.decode(r.getString("base64"),android.util.Base64.DEFAULT);require(data.size in 100..5242880&&data[0]==80.toByte()&&data[1]==75.toByte()){ "导出文件无效" };bytes=data;save.launch(r.getString("fileName").substringAfterLast('/').substringAfterLast('\\'))}catch(e:CancellationException){throw e}catch(e:Exception){bytes=null;busy=false;onError(friendly(e))}}},enabled=!busy){Text(if(busy)"导出中…"else "全部导出",fontSize=14.sp)}
}
@Composable fun ContactDialog(api:ArchiveApi,me:Member,p:JSONObject,demo:Boolean,onClose:()->Unit,onOpen:(String,String)->Unit,onSaved:(JSONObject)->Unit={}){
 val context=LocalContext.current;val scope=rememberCoroutineScope();val id=p.getString("memberId")
 var person by remember(id){mutableStateOf(p)};var canEdit by remember(id){mutableStateOf(false)};var loaded by remember(id){mutableStateOf(demo)};var editing by remember(id){mutableStateOf(false)};var busy by remember(id){mutableStateOf(false)};var message by remember(id){mutableStateOf("")};var phone by remember(id){mutableStateOf("")};var address by remember(id){mutableStateOf("")};var retry by remember(id){mutableIntStateOf(0)}
 LaunchedEffect(id,retry){if(!demo){loaded=false;try{val r=api.call("/social/directory/$id");person=r.getJSONObject("member");canEdit=r.getBoolean("canEdit");loaded=true;message=""}catch(e:CancellationException){throw e}catch(e:Exception){message=friendly(e)}}}
 FullPage(if(id==me.id)"个人资料"else "队友资料",onClose,actions={ContactExport(api,me,demo){message=it}}){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
  PageCard(""){GroupInfoAvatar(person.getString("name"),person.optString("studentNo"));Text(person.getString("name"),fontSize=24.sp);Text("职务：${jsonText(person,"title")}");Text(if(person.optBoolean("active"))"账号已启用"else "账号已停用",color=OaPalette.TextSub)}
  if(!loaded&&message.isBlank())LinearProgressIndicator(Modifier.fillMaxWidth())
  if(loaded)PageCard("联系方式"){
   if(editing){OutlinedTextField(phone,{phone=it.take(40)},Modifier.fillMaxWidth(),label={Text("电话")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone),enabled=!busy);OutlinedTextField(address,{address=it.take(1500)},Modifier.fillMaxWidth(),label={Text("地址")},minLines=2,enabled=!busy)
    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){Button({scope.launch{busy=true;message="";try{val r=api.call("/social/directory/$id","PATCH",requestData().put("phone",phone).put("address",address).put("expectedUpdatedAt",person.opt("updatedAt")?:JSONObject.NULL));person=r.getJSONObject("member");onSaved(person);editing=false;message="联系方式已保存"}catch(e:CancellationException){throw e}catch(e:Exception){message=friendly(e)}finally{busy=false}}},enabled=!busy){Text(if(busy)"保存中…"else "保存")};TextButton({editing=false},enabled=!busy){Text("取消")}}
   }else{Text("电话：${jsonText(person,"phone")}");Text("地址：${jsonText(person,"address")}");if(contactIncomplete(person))Text("电话或地址尚未填写完整",fontSize=14.sp,color=MaterialTheme.colorScheme.error);if(canEdit)OutlinedButton({phone=if(person.isNull("phone"))""else person.optString("phone");address=if(person.isNull("address"))""else person.optString("address");editing=true;message=""}){Text("编辑联系方式")};if(!person.isNull("phone")&&person.optString("phone").isNotBlank())OutlinedButton({context.startActivity(Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",person.getString("phone"),null)))}){Text("拨打电话")}}
  }
  if(message.isNotBlank())Text(message,fontSize=14.sp,color=OaPalette.TextSub)
  if(!loaded&&message.isNotBlank())TextButton({retry++}){Text("重新读取")}
  if(id!=me.id)Button({if(demo)message="演示不发送消息"else scope.launch{busy=true;message="";try{val r=api.call("/social/conversations","POST",requestData().put("memberId",id));onOpen(r.getString("conversationId"),person.getString("name"))}catch(e:CancellationException){throw e}catch(e:Exception){message=friendly(e)}finally{busy=false}}},enabled=!busy&&person.optBoolean("active"),modifier=Modifier.fillMaxWidth()){Text("发消息")}
 }}
}
