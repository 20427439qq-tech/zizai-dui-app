package cn.goodsilk.zzdoa

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import org.json.JSONObject

data class WeRunState(val available:Boolean,val bound:Boolean,val today:WeRunDay,val items:List<WeRunDay>)
private fun weRunState(value:JSONObject):WeRunState {
 fun day(row:JSONObject)=WeRunDay(row.getString("date"),if(row.isNull("steps"))null else row.getLong("steps"),if(row.isNull("syncedAt"))null else row.getString("syncedAt"))
 return WeRunState(value.getBoolean("available"),value.getBoolean("bound"),day(value.getJSONObject("today")),jsonRows(value.optJSONArray("items")).map(::day))
}

@Composable fun WeRunScreen(api:ArchiveApi,me:Member,demo:Boolean,onBack:()->Unit,onScreenshot:()->Unit) {
 val scope=rememberCoroutineScope()
 var state by remember { mutableStateOf<WeRunState?>(null) }
 var busy by remember { mutableStateOf(false) }
 var error by remember { mutableStateOf("") }
 var ticket by remember { mutableStateOf("") }
 var expires by remember { mutableStateOf("") }
 var message by remember { mutableStateOf("") }
 var revision by remember { mutableIntStateOf(0) }
 var confirmUnbind by remember { mutableStateOf(false) }
 val lifecycle=LocalLifecycleOwner.current
 DisposableEffect(lifecycle){
  val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_RESUME)revision++}
  lifecycle.lifecycle.addObserver(observer);onDispose{lifecycle.lifecycle.removeObserver(observer)}
 }
 LaunchedEffect(revision,me.id,demo){
  if(demo){error="界面演示不读取微信运动，请使用已指定的验证帐号。";return@LaunchedEffect}
  busy=true;error=""
  try{state=weRunState(api.call("/werun/me"))}
  catch(e:CancellationException){throw e}
  catch(e:Exception){state=null;error=if(e is ApiFailure && (e.status==404||e.status==503))"微信运动验证服务尚未接通，请继续截图打卡。" else friendly(e)}
  finally{busy=false}
 }
 fun change(block:suspend ()->Unit){if(!busy)scope.launch{busy=true;error="";message="";try{block()}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}}
 if(confirmUnbind)AlertDialog(onDismissRequest={confirmUnbind=false},title={Text("解除微信绑定？")},text={Text("旧微信会话将失效，历史同步记录保留。截图作业不受影响。")},confirmButton={TextButton({confirmUnbind=false;change{api.call("/werun/binding","DELETE");ticket="";state=weRunState(api.call("/werun/me"));message="已解除绑定。"}}){Text("解除绑定")}},dismissButton={TextButton({confirmUnbind=false}){Text("取消")}})
 WeRunContent(state=state,busy=busy,error=error,message=message,hasTicket=ticket.isNotEmpty(),expiresAt=expires,
  onBack=onBack,onScreenshot=onScreenshot,onRefresh={revision++},
  onTicket={change{val result=api.call("/werun/binding-ticket","POST",JSONObject());ticket=result.getString("ticket");expires=result.getString("expiresAt");message="已生成绑定码，请复制后粘贴到你可管理的验证小程序。"}},
  onCopy={val clipboard=api.context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager;clipboard.setPrimaryClip(ClipData.newPlainText("自在队短期绑定码",ticket));message="绑定码已复制；只粘贴到本次验证小程序，不要转发。"},
  onUnbind={confirmUnbind=true})
}

@Composable fun WeRunContent(state:WeRunState?,busy:Boolean,error:String,message:String,hasTicket:Boolean,expiresAt:String,
 onBack:()->Unit,onScreenshot:()->Unit,onRefresh:()->Unit,onTicket:()->Unit,onCopy:()->Unit,onUnbind:()->Unit) {
 BackHandler(onBack=onBack)
 LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
  item{TextButton(onBack){Text("返回打卡")}}
  item{PageCard("微信运动 · 验证版"){
   Text("本人微信运动 → 共用 OA 记录",fontSize=20.sp,color=OaPalette.Primary)
   Text("北京时间 · 来源：微信运动 · 只展示本人记录",fontSize=14.sp,color=OaPalette.TextSub)
   Text("同步步数不自动提交作业或生成乐捐，截图入口保留。",fontSize=14.sp)
  }}
  if(busy)item{Text("正在读取，请稍候…",fontSize=14.sp)}
  if(error.isNotBlank())item{ErrorLine(error)}
  if(message.isNotBlank())item{Notice(message,true)}
  state?.let { value ->
   item{PageCard("今日微信步数"){
    Text(value.today.date,fontSize=14.sp,color=OaPalette.TextSub)
    Text(value.today.stepsLabel,fontSize=28.sp,color=OaPalette.Primary)
    Text(when(value.today.reachedTarget){true->"已达到 10,000 步";false->"尚未达到 10,000 步";null->"目标 10,000 步 · 等待同步"},fontSize=15.sp)
    Text("成功同步时间：${value.today.syncedLabel}",fontSize=14.sp,color=OaPalette.TextSub)
    TextButton(onRefresh,enabled=!busy){Text("刷新微信步数")}
   }}
   item{PageCard("绑定与同步"){
    Text(if(!value.available)"当前帐号未开放或小程序服务待配置。" else if(value.bound)"已绑定。请在验证小程序点击“授权并同步”，返回后刷新。" else "未绑定。生成绑定码后，在验证小程序核对本人姓名和学号并确认。",fontSize=15.sp)
    if(value.available&&!value.bound)Button(onTicket,Modifier.fillMaxWidth().heightIn(min=48.dp),enabled=!busy){Text("生成5分钟绑定码")}
    if(hasTicket){
     Text("有效至 ${WeRunDay("",null,expiresAt).syncedLabel}（北京时间）",fontSize=14.sp)
     OutlinedButton(onCopy,Modifier.fillMaxWidth().heightIn(min=48.dp),enabled=!busy){Text("复制绑定码")}
    }
    if(value.bound)OutlinedButton(onUnbind,Modifier.fillMaxWidth().heightIn(min=48.dp),enabled=!busy){Text("解除微信绑定")}
   }}
   items(value.items.filter{it.date!=value.today.date},key={it.date}){day->PageCard(day.date){Text(day.stepsLabel,fontSize=20.sp);Text("同步于 ${day.syncedLabel}",fontSize=14.sp,color=OaPalette.TextSub)}}
  }
  item{OutlinedButton(onScreenshot,Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("继续截图打卡")}}
  item{Text("请在自在队验证小程序中主动同步。读取失败或未授权时，可继续使用截图打卡。",fontSize=14.sp,color=OaPalette.TextSub)}
 }
}
