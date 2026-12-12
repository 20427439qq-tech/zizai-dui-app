package cn.goodsilk.zzdoa

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

internal data class TravelLegRule(val startsOn:String,val endsOn:String,val country:String,val timeZone:String)
internal fun validTravelRules(legs:List<TravelLegRule>,minimum:String):Boolean=runCatching{
 if(legs.isEmpty()||legs.size>20)return false
 var previous="";var count=0L
 legs.all{r->count+=ChronoUnit.DAYS.between(LocalDate.parse(r.startsOn),LocalDate.parse(r.endsOn))+1;val valid=Rules.validRange(r.startsOn,r.endsOn)&&r.startsOn>=minimum&&r.startsOn>previous&&r.country.isNotBlank()&&r.timeZone.isNotBlank();previous=r.endsOn;valid}&&count<=366
}.getOrDefault(false)
internal fun travelLegsValid(legs:List<JSONObject>,minimum:String)=runCatching{validTravelRules(legs.map{TravelLegRule(it.getString("startsOn"),it.getString("endsOn"),it.optString("countryCode"),it.optString("timeZone"))},minimum)}.getOrDefault(false)
private fun newLeg(day:String)=JSONObject().put("startsOn",day).put("endsOn",day).put("countryCode","").put("timeZone","")
@Composable private fun TravelSelector(title:String,items:List<Pair<String,String>>,onPick:(String)->Unit,onClose:()->Unit){
 var query by rememberSaveable{mutableStateOf("")}
 FullPage(title,onClose){Column(Modifier.fillMaxSize().background(CheckinPalette.Cream).padding(16.dp)){
  OutlinedTextField(query,{query=it},label={Text("搜索")},singleLine=true,modifier=Modifier.fillMaxWidth())
  LazyColumn(Modifier.fillMaxSize().padding(top=8.dp)){items.filter{(id,label)->query.isBlank()||label.contains(query,true)||id.contains(query,true)}.forEach{(id,label)->item(key=id){TextButton({onPick(id)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(label,fontSize=16.sp,modifier=Modifier.fillMaxWidth())};HorizontalDivider(color=CheckinPalette.Line)}}}
 }}
}
@Composable internal fun TravelPage(api:ArchiveApi,me:Member,groupId:String,demo:Boolean,onClose:()->Unit){
 val scope=rememberCoroutineScope();val active=foreground();val path="/social/conversations/$groupId/travel-requests"
 var minimum by remember{mutableStateOf(Rules.today().toString())};var form by rememberSaveable{mutableStateOf(true)}
 var encoded by rememberSaveable{mutableStateOf(JSONArray(listOf(newLeg(Rules.today().toString()))).toString())};val legs=remember(encoded){jsonRows(JSONArray(encoded))}
 var countries by remember{mutableStateOf<List<JSONObject>>(emptyList())};var rows by remember{mutableStateOf<List<JSONObject>>(emptyList())};var approver by remember{mutableStateOf<String?>(null)}
 var error by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)};var loaded by remember{mutableStateOf(false)};var notice by remember{mutableStateOf("")};var revision by remember{mutableIntStateOf(0)};var picker by rememberSaveable{mutableStateOf<String?>(null)};var legIndex by rememberSaveable{mutableIntStateOf(0)}
 val requestKey=rememberSaveable(encoded){UUID.randomUUID().toString()}
 fun change(index:Int,key:String,value:String){val copy=legs.map{JSONObject(it.toString())};copy[index].put(key,value);encoded=JSONArray(copy).toString()}
 LaunchedEffect(active,revision,form){if(active&&!demo)while(true){try{if(countries.isEmpty())countries=jsonRows(api.call("/social/travel-countries").getJSONArray("items"));val r=api.call(path);rows=jsonRows(r.getJSONArray("items"));approver=r.optJSONObject("approver")?.optString("name");minimum=r.getJSONObject("clock").getString("minimumStartsOn");loaded=true;error=""}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)};delay(8000)}}
 LaunchedEffect(minimum){if(legs.first().getString("startsOn")<minimum){val copy=legs.map{JSONObject(it.toString())};copy[0].put("startsOn",minimum);if(copy[0].getString("endsOn")<minimum)copy[0].put("endsOn",minimum);encoded=JSONArray(copy).toString()}}
 if(picker!=null){val country=countries.find{it.getString("code")==legs[legIndex].optString("countryCode")};val isCountry=picker=="country"
  val options=if(isCountry)countries.map{it.getString("code") to it.getString("name")}else jsonRows(country?.optJSONArray("timeZones")).map{it.getString("id") to (it.getString("name")+" · "+it.getString("id"))}
  TravelSelector(if(isCountry)"选择国家/地区"else "选择城市/时区",options,{id->if(isCountry){val zones=countries.first{it.getString("code")==id}.getJSONArray("timeZones");val copy=legs.map{JSONObject(it.toString())};copy[legIndex].put("countryCode",id).put("timeZone",if(zones.length()==1)zones.getJSONObject(0).getString("id")else "");encoded=JSONArray(copy).toString()}else change(legIndex,"timeZone",id);picker=null},{picker=null});return
 }
 FullPage("出国",onClose,actions={TextButton({form=!form;notice=""},enabled=!busy){Text(if(form)"申请记录"else "出国申请")}}){Column(Modifier.fillMaxSize().background(CheckinPalette.Cream).imePadding()){
  Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
   Text("申请人：${me.name}",fontSize=18.sp)
   if(error.isNotBlank()){ErrorLine(error);TextButton({revision++}){Text("重新读取")}}
   if(notice.isNotBlank())Text(notice,color=CheckinPalette.Ink,fontSize=17.sp)
   if(form){
    Text("按当地日期填写，每一天选择当晚所在地。行程结束后自动恢复北京时间。",fontSize=14.sp,color=CheckinPalette.Muted)
    legs.forEachIndexed{i,r->Surface(color=CheckinPalette.Paper,shape=RoundedCornerShape(12.dp),border=BorderStroke(1.dp,CheckinPalette.Line)){
     Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
      Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("第${i+1}段",fontSize=16.sp);if(legs.size>1)TextButton({encoded=JSONArray(legs.filterIndexed{n,_->n!=i}).toString()},enabled=!busy){Text("移除")}}
      val min=if(i==0)minimum else runCatching{LocalDate.parse(legs[i-1].getString("endsOn")).plusDays(1).toString()}.getOrDefault(minimum)
      Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Box(Modifier.weight(1f)){DateButton("起始日期",r.getString("startsOn"),min){value->val copy=legs.map{JSONObject(it.toString())};copy[i].put("startsOn",maxOf(value,min));if(copy[i].getString("endsOn")<value)copy[i].put("endsOn",value);encoded=JSONArray(copy).toString()}};Box(Modifier.weight(1f)){DateButton("截止日期",r.getString("endsOn"),r.getString("startsOn")){change(i,"endsOn",it)}}}
      val country=countries.find{it.getString("code")==r.optString("countryCode")};OutlinedButton({legIndex=i;picker="country"},enabled=!busy&&countries.isNotEmpty(),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).semantics{contentDescription="第${i+1}段国家"}){Text(country?.getString("name")?:"选择国家/地区",fontSize=16.sp)}
      if(country!=null){val zones=jsonRows(country.getJSONArray("timeZones"));OutlinedButton({legIndex=i;picker="zone"},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).semantics{contentDescription="第${i+1}段时区"}){Text(zones.find{it.getString("id")==r.optString("timeZone")}?.let{it.getString("name")+" · "+it.getString("id")}?:"选择城市/时区（必填）",fontSize=14.sp)}}
     }
    }}
    if(legs.size<20)OutlinedButton({val next=runCatching{LocalDate.parse(legs.last().getString("endsOn")).plusDays(1).toString()}.getOrDefault(minimum);encoded=JSONArray(legs+newLeg(next)).toString()},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("＋ 添加行程",fontSize=16.sp)}
    Text(if(approver!=null)"提交后在全员群@${approver}审批；通过后自在账房确认，并按当地22:00判断打卡。"else "正在读取审批人…",fontSize=14.sp,color=CheckinPalette.Muted)
    Text("须在当前适用时区的起始日22:00前申请。已有乐捐保留，不能追溯修改。",fontSize=14.sp,color=CheckinPalette.Muted)
   }else{
    if(loaded&&rows.isEmpty())Text("暂无出国申请")
    rows.forEach{r->Surface(color=CheckinPalette.Paper,shape=RoundedCornerShape(12.dp)){Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){Text("${r.getString("name")} · ${leaveStatus(r.getString("status"))}",fontSize=17.sp);jsonRows(r.getJSONArray("segments")).forEach{leg->Text("${leg.getString("startsOn")}—${leg.getString("endsOn")}\n${leg.getString("countryName")}·${leg.getString("zoneName")}\n${leg.getString("difference")}",fontSize=14.sp)}}}}
   }
  }
  if(form)Button({scope.launch{busy=true;error="";try{api.call(path,"POST",JSONObject().put("clientRequestId",requestKey).put("segments",JSONArray(encoded)));notice="待审批 · 出国申请已发送到全员群";form=false;revision++}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}},enabled=!demo&&loaded&&!busy&&approver!=null&&travelLegsValid(legs,minimum),modifier=Modifier.fillMaxWidth().padding(16.dp).heightIn(min=48.dp)){Text(if(busy)"正在提交…"else "提交出国申请")}
 }}
}
@Composable internal fun TravelPending(api:ArchiveApi,groupId:String,demo:Boolean,refresh:Int,onLocate:(String)->Unit){
 val active=foreground();var rows by remember(groupId){mutableStateOf<List<JSONObject>>(emptyList())};var error by remember{mutableStateOf(false)};var retry by remember{mutableIntStateOf(0)}
 LaunchedEffect(groupId,active,refresh,retry){if(active&&!demo)while(true){try{rows=jsonRows(api.call("/social/conversations/$groupId/travel-requests").getJSONArray("items")).filter{it.optBoolean("canDecide")};error=false}catch(e:CancellationException){throw e}catch(_:Exception){error=true};delay(8000)}}
 rows.forEach{r->TextButton({onLocate(r.getString("messageId"))},modifier=Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Color(0xFFFFF1BA))){Text("${r.getString("name")}申请出国，待审批",fontSize=14.sp)}}
 if(error)TextButton({retry++}){Text("出国待办读取失败，点击重试",fontSize=13.sp)}
}
