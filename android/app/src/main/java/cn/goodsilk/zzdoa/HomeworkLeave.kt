package cn.goodsilk.zzdoa

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import android.os.SystemClock
import java.time.temporal.ChronoUnit
import java.util.UUID

internal fun leaveTypesForRange(from:String,to:String):List<String>{
 val a=runCatching{LocalDate.parse(from)}.getOrNull()?:return emptyList();val b=runCatching{LocalDate.parse(to)}.getOrNull()?:return emptyList()
 if(b<a||ChronoUnit.DAYS.between(a,b)>365)return emptyList()
 val types=mutableSetOf<String>();for(offset in 0..ChronoUnit.DAYS.between(a,b)){val day=a.plusDays(offset);types.addAll(Rules.scheduled(day));if(day.dayOfWeek==java.time.DayOfWeek.SUNDAY)types.add("weekly_sharing")}
 return leaveTypeNames.keys.filter{it in types}
}
internal fun leaveStatus(s:String)=when(s){"approved"->"已通过";"rejected"->"已驳回";else->"待审批"}
private fun leavePath(id:String)="/social/conversations/$id/homework-leaves"
@Composable internal fun LeaveTypeGrid(options:List<LeaveOption>,selected:List<String>,busy:Boolean,onSelection:(List<String>)->Unit){
 Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
  options.chunked(2).forEach{pair->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
   pair.forEach{option->val enabled=option.enabled&&!busy;val checked=option.type in selected
    Row(Modifier.weight(1f).heightIn(min=48.dp).clickable(enabled=enabled){onSelection(if(checked)selected-option.type else selected+option.type)},verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
     Checkbox(checked,{v->onSelection(if(v)selected+option.type else selected-option.type)},enabled=enabled,modifier=Modifier.semantics{contentDescription="请假项目：${option.type}"})
     Text(leaveTypeNames[option.type].orEmpty(),fontSize=15.sp,color=if(enabled)CheckinPalette.Ink else OaPalette.TextSub)
    }
   }
   if(pair.size==1)Spacer(Modifier.weight(1f))
  }}
 }
}
@Composable internal fun HomeworkLeavePage(api:ArchiveApi,me:Member,groupId:String,demo:Boolean,onChanged:()->Unit={},onClose:()->Unit){
 val scope=rememberCoroutineScope();val active=foreground();var form by rememberSaveable{mutableStateOf(true)}
 var serverAnchor by remember{mutableStateOf(Instant.now() to SystemClock.elapsedRealtime())};var time by remember{mutableStateOf(serverAnchor.first)}
 var zoneOffset by remember{mutableIntStateOf(480)};var clockLabel by remember{mutableStateOf("北京时间")};var policy by remember{mutableStateOf<JSONObject?>(null)};var policyRange by remember{mutableStateOf("")}
 val local=time.atOffset(java.time.ZoneOffset.ofTotalSeconds(zoneOffset*60));val minimum=local.toLocalDate().plusDays(if(local.hour>=22)1 else 0).toString()
 var from by rememberSaveable{mutableStateOf(minimum)};var to by rememberSaveable{mutableStateOf(minimum)};var reason by rememberSaveable{mutableStateOf("")};var selected by rememberSaveable{mutableStateOf(listOf<String>())}
 var items by remember{mutableStateOf<List<JSONObject>>(emptyList())};var approver by remember{mutableStateOf<String?>(null)};var loaded by remember{mutableStateOf(false)};var error by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)};var refresh by remember{mutableIntStateOf(0)};var notice by remember{mutableStateOf("")}
 val options=if(demo)leaveOptions(from,to,time)else if(policyRange=="$from/$to")jsonRows(policy?.optJSONArray("options")).map{LeaveOption(it.getString("type"),time<Instant.parse(it.getString("deadlineAt")))}else emptyList();val chosen=selected.filter{type->options.any{it.type==type&&it.enabled}};val key=rememberSaveable(me.id,from,to,reason,chosen.joinToString()){UUID.randomUUID().toString()}
 LaunchedEffect(active,serverAnchor){if(active)while(true){time=serverAnchor.first.plusMillis(SystemClock.elapsedRealtime()-serverAnchor.second);delay(1000)}}
 LaunchedEffect(minimum){if(from<minimum){from=minimum;if(to<from)to=from}}
 LaunchedEffect(chosen){if(selected!=chosen)selected=chosen}
 LaunchedEffect(active,refresh,form,from,to){if(active&&!demo)while(true){try{val data=api.call(leavePath(groupId));val stamp=Instant.parse(data.getString("serverTime"));serverAnchor=stamp to SystemClock.elapsedRealtime();time=stamp;data.optJSONObject("clock")?.let{clock->zoneOffset=clock.getInt("offsetMinutes");clockLabel=if(clock.getString("zoneId")=="Asia/Shanghai")"北京时间"else clock.getString("countryName")+"·"+clock.getString("zoneName")+"当地时间"};if(form){policy=api.call(leavePath(groupId)+"/preview","POST",JSONObject().put("startsOn",from).put("endsOn",to));policyRange="$from/$to"};items=jsonRows(data.getJSONArray("items"));approver=data.optJSONObject("approver")?.optString("name");loaded=true;error=""}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)};delay(8000)}}
 fun submit(){scope.launch{busy=true;error="";try{api.call(leavePath(groupId),"POST",JSONObject().put("clientRequestId",key).put("startsOn",from).put("endsOn",to).put("types",JSONArray(chosen)).put("reason",reason));notice="待审批 · 申请已发送到全员群";form=false;refresh++;onChanged()}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}}
 FullPage("请假",onClose,actions={TextButton({form=!form;notice=""},enabled=!busy){Text(if(form)"申请记录"else "申请请假")}}){
  Column(Modifier.fillMaxSize().background(CheckinPalette.Cream).imePadding()){
   Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
    if(error.isNotBlank()){ErrorLine(error);TextButton({refresh++}){Text("重新读取请假")}}
    if(notice.isNotBlank())Text(notice,color=CheckinPalette.Ink,fontSize=17.sp)
    if(form){
     Text("请假人：${me.name}",fontSize=18.sp)
     Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){Box(Modifier.weight(1f)){DateButton("起始日期",from,minimum){from=maxOf(it,minimum);if(to<from)to=from}};Box(Modifier.weight(1f)){DateButton("截止日期",to,from){to=maxOf(it,from)}}}
     if(options.isEmpty())Text("请选择正确的日期，一次最多366天",color=MaterialTheme.colorScheme.error)
     else Text("共${ChronoUnit.DAYS.between(LocalDate.parse(from),LocalDate.parse(to))+1}天 · $clockLabel",fontSize=14.sp,color=OaPalette.TextSub)
     Text("作业：当日22:00前；分享会：前一天22:00前申请。",fontSize=14.sp,color=CheckinPalette.Muted)
     Text("请假项目",fontSize=18.sp)
     LeaveTypeGrid(options,chosen,busy){selected=it}
     if(options.any{it.type=="weekly_sharing"&&!it.enabled})Text("所选日期含已过申请期限的分享会，暂不可选。",fontSize=14.sp,color=CheckinPalette.Amber)
     OutlinedTextField(reason,{reason=it.take(1000)},label={Text("请假原因（必填）")},modifier=Modifier.fillMaxWidth(),minLines=2,maxLines=4,enabled=!busy)
     Text(if(approver!=null)"由${approver}审批，通过后所选日期和项目免算乐捐。"else if(loaded)"审批人不可用，请联系管理员"else "正在读取审批人…",fontSize=14.sp,color=OaPalette.TextSub)
    }else{
     if(loaded&&items.isEmpty())Text("暂无请假记录")
     items.forEach{r->Surface(shape=RoundedCornerShape(12.dp),color=Color.White){Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
      Text("${r.optString("name")} · ${leaveStatus(r.optString("status"))}",fontSize=17.sp,color=CheckinPalette.Ink)
      Text("${r.optString("startsOn")}—${r.optString("endsOn")} · ${r.optInt("days")}天",fontSize=14.sp)
      val types=r.optJSONArray("types");Text((0 until (types?.length()?:0)).joinToString("、"){leaveTypeNames[types!!.getString(it)].orEmpty()},fontSize=14.sp)
      Text(r.optString("reason"),fontSize=14.sp)
     }}}
    }
    if(demo)Text("演示模式，不提交真实请假。",color=CheckinPalette.Amber)
   }
   if(form)Button({submit()},enabled=!demo&&!busy&&loaded&&policyRange=="$from/$to"&&approver!=null&&chosen.isNotEmpty()&&reason.isNotBlank()&&options.isNotEmpty()&&from>=minimum,modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp).heightIn(min=48.dp)){Text(if(busy)"正在提交…"else "提交请假")}
  }
 }
}
@Composable internal fun HomeworkLeaveCard(r:JSONObject,onDecision:(String)->Unit,busy:Boolean){
 val pending=r.optString("status")=="pending";val can=r.optBoolean("canDecide")
 Column(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
  Text(leaveStatus(r.optString("status")),fontSize=15.sp,color=if(pending)Color(0xFF8A5A00)else OaPalette.TextSub,modifier=Modifier.semantics{contentDescription="请假状态：${r.optString("status")}"})
  if(pending){Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){TextButton({onDecision("approved")},enabled=can&&!busy){Text("通过")};TextButton({onDecision("rejected")},enabled=can&&!busy){Text("驳回")}};if(!can)Text("待${r.optString("approverName")}审批",fontSize=13.sp,color=OaPalette.TextSub)}
 }
}
@Composable internal fun HomeworkLeavePending(api:ArchiveApi,groupId:String,demo:Boolean,refresh:Int,onLocate:(String)->Unit){
 val active=foreground();var pending by remember(groupId){mutableStateOf<List<JSONObject>>(emptyList())};var failed by remember(groupId){mutableStateOf(false)};var retry by remember{mutableIntStateOf(0)}
 LaunchedEffect(groupId,active,refresh,retry){if(active&&!demo)while(true){try{val r=api.call(leavePath(groupId));pending=jsonRows(r.getJSONArray("items")).filter{it.optBoolean("canDecide")};failed=false}catch(e:CancellationException){throw e}catch(_:Exception){failed=true};delay(8000)}}
 pending.forEach{r->Text("${r.optString("name")}申请，待审批",modifier=Modifier.fillMaxWidth().background(Color(0xFFFFF1BA)).clickable{onLocate(r.getString("messageId"))}.padding(horizontal=14.dp,vertical=10.dp),fontSize=14.sp,color=Color(0xFF6B4C00))}
 if(failed)TextButton({retry++}){Text("请假待办读取失败，点击重试",fontSize=13.sp)}
}
