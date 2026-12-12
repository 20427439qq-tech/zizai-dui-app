package cn.goodsilk.zzdoa

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.security.MessageDigest

private fun promptDraftKey(api:ArchiveApi,fields:JSONObject)=MessageDigest.getInstance("SHA-256").digest(((api.member?.id.orEmpty())+"\u0000"+fields.toString()).toByteArray()).joinToString(""){"%02x".format(it)}
fun hasPendingActivityPrompt(api:ArchiveApi,fields:JSONObject)=api.context.getSharedPreferences("activity-prompt-pending",android.content.Context.MODE_PRIVATE).contains(promptDraftKey(api,fields))
/** Pending text is private to this login and exact activity fields; never a generation request. */
@Composable fun ActivityPrompt(api:ArchiveApi,fields:JSONObject,coverId:String?,onClose:()->Unit){
 val owner=api.member?.id.orEmpty()
 val key=remember(owner,fields.toString()){promptDraftKey(api,fields)}
 val prefs=remember{api.context.getSharedPreferences("activity-prompt-pending",android.content.Context.MODE_PRIVATE)}
 var draft by remember(key){mutableStateOf("")};var saved by remember(key){mutableStateOf("")};var revision by remember(key){mutableIntStateOf(0)}
 var original by remember(key,coverId){mutableStateOf<String?>(null)};var loaded by remember(key){mutableStateOf(false)};var error by remember(key){mutableStateOf("")};var saving by remember(key){mutableStateOf(false)};var closing by remember(key){mutableStateOf(false)};var retry by remember(key){mutableIntStateOf(0)};var conflict by remember(key){mutableStateOf(false)};var remote by remember(key){mutableStateOf("")};var originalLoaded by remember(key,coverId){mutableStateOf(coverId==null)}
 var originalError by remember(key,coverId){mutableStateOf("")};var originalRetry by remember(key,coverId){mutableIntStateOf(0)}
 val valid=draft.isNotBlank()&&draft.length<=1000
 fun retain(value:String,base:Int=revision){prefs.edit().putString(key,JSONObject().put("prompt",value).put("revision",base).toString()).apply()}
 fun close(){if(loaded&&draft!=saved&&valid&&!conflict&&error.isBlank()){closing=true}else onClose()}
 LaunchedEffect(key,coverId,originalRetry){
  original=null;originalError="";originalLoaded=coverId==null
  if(coverId!=null)try{val result=api.call("/activities/covers/$coverId/prompt");original=if(result.optBoolean("available"))result.getString("prompt")else null;originalLoaded=true}catch(e:CancellationException){throw e}catch(e:Exception){originalError=friendly(e)}
 }
 LaunchedEffect(key,retry){
  if(!loaded){
   try{
    val result=api.call("/activities/cover-prompts/read","POST",fields)
    if(api.member?.id!=owner)throw CancellationException("登录身份已变化")
    revision=result.getInt("revision");remote=result.getString("prompt");saved=remote
    // This editable draft is exactly what the next generation request reads.
    val pending=runCatching{JSONObject(prefs.getString(key,null)?:"")}.getOrNull()
    when{
     pending!=null&&pending.getString("prompt")==remote->{draft=remote;prefs.edit().remove(key).apply()}
     pending!=null->{draft=pending.getString("prompt");conflict=pending.getInt("revision")!=revision;if(conflict)error="云端内容已有变化，请核对本机草稿。"}
     else->{draft=remote;saved=remote}
    }
    loaded=true
   }catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e);val pending=runCatching{JSONObject(prefs.getString(key,null)?:"")}.getOrNull();if(pending!=null)draft=pending.optString("prompt")}
  }
 }
 // One serial writer: typing never cancels an in-flight request or reorders saves.
 LaunchedEffect(key,loaded){
  if(loaded)while(true){
   delay(if(closing)50 else 650)
   if(draft!=saved&&draft.isNotBlank()&&draft.length<=1000&&!conflict&&error.isBlank()){
    val sent=draft;retain(sent);saving=true
    try{
     val result=api.call("/activities/cover-prompts","PUT",JSONObject(fields.toString()).put("prompt",sent).put("revision",revision))
     if(api.member?.id!=owner)throw CancellationException("登录身份已变化")
     revision=result.getInt("revision");saved=sent
     if(draft==sent)prefs.edit().remove(key).apply()else retain(draft)
    }catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e);closing=false}
    finally{saving=false}
   }
   if(closing&&draft==saved){onClose();break}
  }
 }
 FullPage("封面提示词",onClose={close()}){
  MaterialTheme(colorScheme=MaterialTheme.colorScheme.copy(primary=Color(0xFF215448))){
   Column(Modifier.fillMaxSize().background(Color(0xFFFAF7F0)).imePadding().verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
    Text("生成提示词",fontSize=26.sp,fontFamily=FontFamily.Serif,fontWeight=FontWeight.SemiBold,color=Color(0xFF215448))
    if(!loaded)LinearProgressIndicator(Modifier.fillMaxWidth())
    if(coverId!=null&&!originalLoaded){Text(if(originalError.isBlank())"正在读取原图提示词"else "原图提示词读取失败：$originalError",fontSize=14.sp);if(originalError.isNotBlank())TextButton({originalRetry++}){Text("重读原图提示词")}}
    if(coverId!=null&&originalLoaded){
     Text("当前图片的原提示词",fontSize=17.sp,fontWeight=FontWeight.SemiBold)
     Text(original?:"这张历史图片的原提示词未留存。下方为可编辑的下次生成提示词。",fontSize=14.sp,color=OaPalette.TextSub,modifier=Modifier.semantics{contentDescription="当前图片原提示词："+(original?:"未留存")})
     HorizontalDivider()
    }
    OutlinedTextField(draft,{draft=it;if(it==saved)prefs.edit().remove(key).apply()else retain(it);if(!conflict)error=""},Modifier.fillMaxWidth().semantics{contentDescription="可编辑的生图提示词"},label={Text("下次生成使用的提示词")},minLines=10,enabled=loaded&&!closing,isError=draft.length>1000||loaded&&draft.isBlank(),supportingText={Text("${draft.length}/1000 · 修改自动存盘")})
    Text(when{!loaded->"正在读取提示词";saving->"正在同步到云端";draft==saved->if(revision==0)"使用系统默认提示词"else "已存盘";!valid->"已保留本机草稿，请填写1—1000字后同步";else->"本机草稿已保留，等待同步"},fontSize=14.sp,color=OaPalette.TextSub)
    if(loaded&&(draft!=saved||conflict||!valid))TextButton({draft=saved;conflict=false;error="";prefs.edit().remove(key).apply()}){Text("恢复已存版本")}
    Text("编辑只保存文字；返回活动页后，点击“重新生成”才会出图。当前图片及其原提示词保持留存。",fontSize=14.sp)
    if(error.isNotBlank()){
     ErrorLine(error)
     if(conflict){
      TextButton({draft=remote;saved=remote;conflict=false;error="";prefs.edit().remove(key).apply()}){Text("使用云端内容")}
      TextButton({conflict=false;error="";retain(draft)}){Text("以本机草稿覆盖")}
     }else TextButton({error="";loaded=false;retry++}){Text("重新同步")}
     TextButton({onClose()}){Text("关闭，保留本机草稿")}
    }
   }
  }
 }
}
