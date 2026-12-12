package cn.goodsilk.zzdoa

import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

fun activityStatus(o:JSONObject)=when(o.optString("status")){"cancelled"->"已取消";"ended"->"已结束";"ongoing"->"进行中";else->"未开始"}
@Composable fun ActivitiesScreen(api:ArchiveApi,me:Member,demo:Boolean){
 var signup by rememberSaveable{mutableStateOf("")};var attendees by rememberSaveable{mutableStateOf("")};
 var rows by remember{mutableStateOf<List<JSONObject>>(emptyList())};var error by remember{mutableStateOf("")};var loaded by remember{mutableStateOf(false)};var revision by remember{mutableIntStateOf(0)};var selected by rememberSaveable{mutableStateOf("")};var editing by remember{mutableStateOf<JSONObject?>(null)};var create by rememberSaveable{mutableStateOf(false)};var search by rememberSaveable{mutableStateOf("")};var searchOpen by rememberSaveable{mutableStateOf(false)};var cursor by remember{mutableStateOf<String?>(null)};var loadingMore by remember{mutableStateOf(false)};val scope=rememberCoroutineScope()
 LaunchedEffect(revision){loaded=false;error="";try{if(demo){rows=emptyList()}else{val r=api.call("/activities");rows=jsonRows(r.getJSONArray("items"));cursor=if(r.isNull("nextCursor"))null else r.getString("nextCursor")};loaded=true}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}
 if(signup.isNotBlank())key(signup){ActivityRegistration(api,me,signup,onClose={signup=""},onSaved={revision++})}
 if(attendees.isNotBlank())key(attendees){ActivityRegistration(api,me,attendees,listOnly=true,onClose={attendees="";revision++})}
 if(create||editing!=null)key(editing?.optString("activityId")){ActivityEditor(api,editing,onClose={create=false;editing=null},onSaved={create=false;editing=null;revision++})}
 if(selected.isNotBlank())key(selected,revision){ActivityDetails(api,me,selected,onClose={selected="";revision++},onEdit={editing=it})}
 Column(Modifier.fillMaxSize()){
  ActivityListHeader(demo,onSearch={searchOpen=true},onAction={if(!demo)create=true else revision++})
  if(searchOpen)ActivityListSearch(search,{search=it},onClose={search="";searchOpen=false},active=!create&&editing==null&&selected.isBlank()&&signup.isBlank()&&attendees.isBlank())
  if(error.isNotBlank())Column(Modifier.padding(horizontal=16.dp)){ErrorLine(error);TextButton({revision++}){Text("重新读取")}}
  if(!loaded&&error.isBlank())LinearProgressIndicator(Modifier.fillMaxWidth())
  LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
   if(loaded&&rows.isEmpty())item{PageCard("暂无活动"){Text(if(demo)"合成演示不发布真实活动。"else "一起记录相聚的时光。每位队友都可以发起活动、上传和查看活动照片。",fontSize=14.sp)}}
   items(rows.filter{it.optString("title").contains(search)},key={it.getString("activityId")}){a->
    Card(onClick={selected=a.getString("activityId")},modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=androidx.compose.ui.graphics.Color.White),shape=RoundedCornerShape(14.dp)){
     a.optJSONObject("cover")?.let{cover->ActivityCoverImage(api,cover)}
     Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
      Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.Top){
       Text(a.getString("title"),Modifier.weight(1f),fontSize=22.sp,fontWeight=FontWeight.SemiBold)
       if(a.optBoolean("cancelled"))Text("已取消",fontSize=13.sp,color=OaPalette.TextSub)
       else Button({signup=a.getString("activityId")},enabled=a.optBoolean("canRegister")||a.optBoolean("canTakeLeave"),shape=RoundedCornerShape(8.dp),contentPadding=PaddingValues(horizontal=18.dp,vertical=6.dp)){
        Text(when{a.optBoolean("onLeave")->"已请假";a.optBoolean("registered")->"已报名";else->"报名"})
       }
      }
      Text(activityDateRange(a.getString("startDate"),a.getString("endDate")),fontSize=17.sp,fontWeight=FontWeight.Bold)
      ActivityArrival(a)
      ActivityCardStats(a){attendees=a.getString("activityId")}
      HorizontalDivider()
      Row(
       Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(role=Role.Button,onClickLabel="打开活动相册"){selected=a.getString("activityId")},
       verticalAlignment=Alignment.CenterVertically
      ){
       Text("${a.getInt("photoCount")} 张照片 · ${a.optInt("videoCount")} 个视频 · ${a.getInt("photoUploaderCount")} 人上传",Modifier.weight(1f),fontSize=14.sp,color=OaPalette.TextSub)
       Text("›",fontSize=25.sp,color=OaPalette.Primary)
      }
     }
    }
   }
   if(cursor!=null)item{TextButton({if(!loadingMore)scope.launch{loadingMore=true;try{val r=api.call("/activities?before=${java.net.URLEncoder.encode(cursor,"UTF-8")}");rows=(rows+jsonRows(r.getJSONArray("items"))).distinctBy{it.getString("activityId")};cursor=if(r.isNull("nextCursor"))null else r.getString("nextCursor")}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{loadingMore=false}}},enabled=!loadingMore,modifier=Modifier.fillMaxWidth()){Text(if(loadingMore)"正在读取"else "加载更多活动")}}
  }
 }
}
@Composable private fun ActivityArrival(a:JSONObject){
 val time=localDate(a.optString("arrivalAt"))
 val address=a.optString("arrivalAddress","").takeUnless{a.isNull("arrivalAddress")}.orEmpty().trim()
 if(time.isBlank()&&address.isBlank())return
 var chooseMap by rememberSaveable(address){mutableStateOf(false)}
 Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
  if(time.isNotBlank())Text("报到时间  $time",fontSize=14.sp,color=OaPalette.TextSub)
  if(address.isNotBlank())Row(
   Modifier.clickable(role=Role.Button,onClickLabel="选择导航 App"){chooseMap=true},
   horizontalArrangement=Arrangement.spacedBy(6.dp)
  ){
   Text("报到地址  $address",Modifier.weight(1f,fill=false),fontSize=14.sp,color=OaPalette.TextSub)
   Icon(Icons.Default.LocationOn,contentDescription=null,modifier=Modifier.size(18.dp),tint=OaPalette.Primary)
  }
 }
 if(chooseMap&&address.isNotBlank())ActivityNavigationDialog(address){chooseMap=false}
}

private fun navigationTargets(context:Context,address:String):List<Pair<String,Intent>>{
 val manager=context.packageManager
 fun destination(base:String,vararg parameters:Pair<String,String>):Uri{
  val uri=Uri.parse(base).buildUpon()
  for((key,value) in parameters)uri.appendQueryParameter(key,value)
  return uri.build()
 }
 val known=listOf(
  "高德地图" to Intent(Intent.ACTION_VIEW,destination("androidamap://keywordNavi",
   "sourceApplication" to "自在队","keyword" to address,"style" to "0")).setPackage("com.autonavi.minimap"),
  "百度地图" to Intent(Intent.ACTION_VIEW,destination("baidumap://map/direction",
   "origin" to "我的位置","destination" to address,"mode" to "driving","src" to "andr.goodsilk.zizai")).setPackage("com.baidu.BaiduMap"),
  "Google 地图" to Intent(Intent.ACTION_VIEW,destination("https://www.google.com/maps/dir/",
   "api" to "1","destination" to address)).setPackage("com.google.android.apps.maps")
 ).filter{(_,intent)->intent.resolveActivity(manager)!=null}
 val geo=Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0?q="+Uri.encode(address)))
 val other=manager.queryIntentActivities(geo,PackageManager.MATCH_DEFAULT_ONLY)
  .filter{it.activityInfo.exported}
  .distinctBy{it.activityInfo.packageName}
  .map{it.loadLabel(manager).toString() to Intent(geo).setPackage(it.activityInfo.packageName)}
  .sortedBy{it.first}
 return (known+other).distinctBy{it.second.`package`}
  .sortedBy{it.second.`package`!="com.autonavi.minimap"}
}

@Composable private fun ActivityNavigationDialog(address:String,onClose:()->Unit){
 val context=LocalContext.current
 val targets=remember(context,address){navigationTargets(context,address)}
 AlertDialog(onDismissRequest=onClose,title={Text("选择导航 App")},text={
  Column(Modifier.verticalScroll(rememberScrollState())){
   Text(address,color=OaPalette.TextSub)
   if(targets.isEmpty())Text("未找到可用的地图 App",Modifier.padding(top=12.dp))
   for((name,intent) in targets){
    TextButton(onClick={
     try{
      context.startActivity(intent)
      onClose()
     }catch(_:ActivityNotFoundException){
      Toast.makeText(context,"无法打开 $name",Toast.LENGTH_SHORT).show()
     }catch(_:SecurityException){
      Toast.makeText(context,"无法打开 $name",Toast.LENGTH_SHORT).show()
     }
    },modifier=Modifier.fillMaxWidth()) {Text(name)}
   }
   TextButton(onClick={
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("报到地址",address))
    onClose()
   },modifier=Modifier.fillMaxWidth()) {Text("复制报到地址")}
   }
 },confirmButton={TextButton(onClose){Text("取消")}})
}

@Composable private fun ActivityCardStats(a:JSONObject,onRoster:()->Unit){
 fun count(label:String,source:JSONObject?,key:String)=
  label+(source?.takeUnless{it.isNull(key)}?.optInt(key)?.toString()?:"待确认")
 val people=a.optJSONObject("registrationTotals")
 val rooms=a.optJSONObject("roomTotals")
 val leaveColor=MaterialTheme.colorScheme.error
 val stats=buildAnnotatedString{
  append(count("大人",people,"adultCount")+" "+count("小孩",people,"childCount")+" ")
  withStyle(SpanStyle(color=leaveColor,fontWeight=FontWeight.Bold)){append(count("请假",a,"leaveCount"))}
  append(" "+count("大床",rooms,"kingCount")+" "+count("独立标间",rooms,"twinCount")+" "+count("拼房标间",rooms,"sharedCount"))
 }
 Text(
  stats,
  Modifier.fillMaxWidth().clickable(role=Role.Button,onClickLabel="查看报名名单",onClick=onRoster)
   .heightIn(min=48.dp).wrapContentHeight(Alignment.CenterVertically).horizontalScroll(rememberScrollState()),
  fontSize=13.sp,color=OaPalette.TextSub,maxLines=1,softWrap=false
 )
}

private fun activityDaysMatch(f:JSONObject,start:String,end:String):Boolean=runCatching{val zone=Rules.zone;java.time.Instant.parse(f.getString("startsAt")).atZone(zone).toLocalDate().toString()==start&&java.time.Instant.parse(f.getString("endsAt")).minusMillis(1).atZone(zone).toLocalDate().toString()==end}.getOrDefault(false)
private val dateFormat=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private fun localDate(iso:String?)=runCatching{java.time.Instant.parse(iso).atZone(Rules.zone).format(dateFormat)}.getOrDefault("")
fun apiDate(value:String)=LocalDateTime.parse(value.trim(),dateFormat).atZone(Rules.zone).toInstant().toString()
@Composable fun ActivityEditor(api:ArchiveApi,existing:JSONObject?,onClose:()->Unit,onSaved:()->Unit){
 val context=LocalContext.current
 var arrivalAt by rememberSaveable{mutableStateOf(existing?.optString("arrivalAt","")?.takeUnless{existing.isNull("arrivalAt")}.orEmpty())}
 var arrivalAddress by rememberSaveable{mutableStateOf(existing?.optString("arrivalAddress","")?.takeUnless{existing.isNull("arrivalAddress")}.orEmpty())}
 var title by rememberSaveable{mutableStateOf(existing?.optString("title")?:"")};var description by rememberSaveable{mutableStateOf(existing?.optString("description")?:"")};var location by rememberSaveable{mutableStateOf(existing?.optString("location")?:"")};var start by rememberSaveable{mutableStateOf(existing?.optString("startDate")?:LocalDate.now(Rules.zone).toString())};var end by rememberSaveable{mutableStateOf(existing?.optString("endDate")?:LocalDate.now(Rules.zone).toString())};var deadline by rememberSaveable{mutableStateOf(if(existing==null)""else localDate(existing.optString("signupDeadline")))};var capacity by rememberSaveable{mutableStateOf(if(existing==null||existing.isNull("capacity"))""else existing.getInt("capacity").toString())};var advanced by rememberSaveable{mutableStateOf(false)};var picker by remember{mutableStateOf("")};var error by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)};val scope=rememberCoroutineScope();val request=rememberSaveable(title,description,location,start,end,deadline,capacity,arrivalAt,arrivalAddress){UUID.randomUUID().toString()}
 var coverJob by rememberSaveable(title,description,location,start,end){mutableStateOf("")};var generating by remember{mutableStateOf(false)};var pollRetry by remember{mutableIntStateOf(0)};var recentJobs by remember{mutableStateOf<List<JSONObject>>(emptyList())}
 var generated by rememberSaveable(title,description,location,start,end){mutableStateOf("")}
 val original=existing!=null&&title==existing.optString("title")&&description==existing.optString("description")&&location==existing.optString("location")&&start==existing.optString("startDate")&&end==existing.optString("endDate")
 var chosen by rememberSaveable(title,description,location,start,end){mutableStateOf(if(original)existing?.optJSONObject("cover")?.toString().orEmpty()else "")}
 var promptOpen by remember{mutableStateOf(false)};
 var variant by rememberSaveable{mutableIntStateOf(0)};var coverRequest by rememberSaveable(title,description,location,start,end,variant){mutableStateOf("")};var requestedPrompt by rememberSaveable(title,description,location,start,end,variant){mutableStateOf("")}
 LaunchedEffect(Unit){try{recentJobs=jsonRows(api.call("/activities/cover-jobs").getJSONArray("items"))}catch(e:CancellationException){throw e}catch(_:Exception){}}
 LaunchedEffect(title,description,location,start,end,recentJobs){if(title.isNotBlank()&&location.isNotBlank()&&coverJob.isBlank()&&generated.isBlank()){val recent=recentJobs.firstOrNull{j->val f=j.getJSONObject("fields");f.optString("title")==title.trim()&&f.optString("description")==description.trim()&&f.optString("location")==location.trim()&&activityDaysMatch(f,start,end)&&j.optString("status")!="failed"};recent?.let{j->if(j.optString("status")=="succeeded"){val recentCover=j.getJSONObject("cover");val selectedId=runCatching{JSONObject(chosen).optString("coverId")}.getOrDefault("");if(recentCover.getString("coverId")!=selectedId){generated=recentCover.toString();variant=j.optInt("variant")+1}}else{coverJob=j.getString("jobId");variant=j.optInt("variant")+1}}}}
 LaunchedEffect(coverJob,pollRetry){if(coverJob.isNotBlank()){generating=true;try{var attempts=0;while(true){if(++attempts>180)throw java.io.IOException("生成仍在后台进行，可暂停等待或稍后重读结果");val job=api.call("/activities/cover-jobs/$coverJob");when(job.getString("status")){"succeeded"->{generated=job.getJSONObject("cover").toString();coverJob="";break};"failed"->{error=job.optString("message","封面生成失败，请重试");coverJob="";break}};delay(2000)}}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{generating=false}}}
 val validDates=runCatching{!LocalDate.parse(end).isBefore(LocalDate.parse(start))}.getOrDefault(false)
 val requiredReady=title.isNotBlank()&&location.isNotBlank()&&validDates
 fun fields():JSONObject{require(location.isNotBlank()){ "请填写活动地点" };require(validDates){"请选择有效的活动起止日期"};return JSONObject().put("title",title.trim()).put("description",description.trim()).put("location",location.trim()).put("startDate",start).put("endDate",end)}
 if(promptOpen)ActivityPrompt(api,fields(),runCatching{JSONObject(generated.ifBlank{chosen}).getString("coverId")}.getOrNull(),onClose={promptOpen=false})
 if(picker=="arrival"){
  val current=runCatching{java.time.Instant.parse(arrivalAt).atZone(Rules.zone).toLocalDateTime()}.getOrNull()
  ActivityDatePicker(current?.toLocalDate()?.toString()?:start,onDismiss={picker=""},onSelected={day->
   picker=""
   val time=current?.toLocalTime()?:LocalTime.NOON
   TimePickerDialog(context,{_,hour,minute->
    arrivalAt=LocalDate.parse(day).atTime(hour,minute).atZone(Rules.zone).toInstant().toString()
   },time.hour,time.minute,true).apply{setTitle("报到时间（北京时间）")}.show()
  })
 }else if(picker.isNotBlank())ActivityDatePicker(if(picker=="start")start else end,onDismiss={picker=""},onSelected={if(picker=="start"){start=it;if(end<it)end=it}else{end=it;if(start>it)start=it};picker=""})
 FullPage(if(existing==null)"发布活动"else "编辑活动",onClose){Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
  OutlinedTextField(title,{title=it.take(100)},Modifier.fillMaxWidth(),label={Text("活动名称")},enabled=!busy)
  Text("活动日期（必填）",fontSize=16.sp)
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){OutlinedButton({picker="start"},Modifier.weight(1f).semantics{contentDescription="选择活动起始日"},enabled=!busy){Text(start.replace('-','.'))};Text("—",Modifier.padding(horizontal=6.dp));OutlinedButton({picker="end"},Modifier.weight(1f).semantics{contentDescription="选择活动截止日"},enabled=!busy){Text(end.replace('-','.'))}}
  OutlinedTextField(description,{description=it.take(10000)},Modifier.fillMaxWidth(),label={Text("活动介绍")},minLines=4,enabled=!busy)
  OutlinedTextField(location,{location=it.take(1000)},Modifier.fillMaxWidth().semantics{contentDescription="活动地点（必填）"},label={Text("活动地点（必填）")},supportingText={Text("填写城市或具体景区，封面将结合日期与当地季节生成")},isError=location.isNotEmpty()&&location.isBlank(),enabled=!busy)
  Column{
   Text("报到时间（选填 · 北京时间）",fontSize=14.sp,color=OaPalette.TextSub)
   Row(verticalAlignment=Alignment.CenterVertically){
    OutlinedButton({picker="arrival"},Modifier.weight(1f),enabled=!busy){Text(localDate(arrivalAt).ifBlank{"选择报到时间"})}
    if(arrivalAt.isNotBlank())TextButton({arrivalAt=""},enabled=!busy){Text("清除")}
   }
  }
  OutlinedTextField(arrivalAddress,{arrivalAddress=it.take(1000)},Modifier.fillMaxWidth(),label={Text("报到地址（选填）")},singleLine=true,enabled=!busy)
  TextButton({advanced=!advanced},enabled=!busy){Text(if(advanced)"收起报名设置"else "报名设置")}
  if(advanced){OutlinedTextField(deadline,{deadline=it},Modifier.fillMaxWidth(),label={Text("报名截止（选填）")},placeholder={Text("yyyy-MM-dd HH:mm")},supportingText={Text("北京时间，留空则在活动首日零点截止")},singleLine=true,enabled=!busy);OutlinedTextField(capacity,{capacity=it.filter(Char::isDigit).take(6)},Modifier.fillMaxWidth(),label={Text("队友名额上限（留空不限）")},singleLine=true,enabled=!busy)}
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("活动封面",Modifier.weight(1f),fontSize=18.sp,fontWeight=FontWeight.SemiBold);TextButton({promptOpen=true},enabled=requiredReady&&!busy){Text("提示词")}}
  val shown=generated.ifBlank{chosen}
  val shownCover=remember(shown){runCatching{JSONObject(shown)}.getOrNull()?.takeIf{it.optString("coverId").isNotBlank()}}
  if(shownCover!=null){ActivityCoverImage(api,shownCover);Text("方案 ${shownCover.optInt("variant")+1} · "+if(shownCover.optString("generatedBy")=="ai")"AI生成 · 主题示意"else "历史图文封面",fontSize=13.sp,color=OaPalette.TextSub)}
  if(shown.isBlank())Text("根据必填地点、起止日期及当地季节生成地标或风景。修改资料后需重新生成。",fontSize=14.sp,color=OaPalette.TextSub)
  Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
   OutlinedButton({scope.launch{busy=true;error="";try{require(!hasPendingActivityPrompt(api,fields())){"提示词尚未同步，请打开提示词完成同步后再生成"};val draft=api.call("/activities/cover-prompts/read","POST",fields());val prompt=draft.getString("prompt");if(coverRequest.isBlank()||requestedPrompt!=prompt){coverRequest=UUID.randomUUID().toString();requestedPrompt=prompt};val b=fields().put("clientRequestId",coverRequest).put("variant",variant%8).put("prompt",prompt);val r=api.call("/activities/cover-jobs","POST",b);coverJob=r.getString("jobId");variant++}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}},enabled=!busy&&!generating&&coverJob.isBlank()&&requiredReady){Text(if(generating||coverJob.isNotBlank())"正在生成"else if(busy)"正在提交"else if(shown.isBlank())"生成封面"else "重新生成")}
   if(generated.isNotBlank()&&chosen!=generated)Button({chosen=generated},enabled=!busy){Text("使用封面")}
   if(chosen.isNotBlank())Text(if(generated.isBlank()||chosen==generated)"已选用"else "保留原封面",Modifier.padding(top=14.dp),fontSize=14.sp,color=OaPalette.Primary)
  }
  if(generating||coverJob.isNotBlank()){LinearProgressIndicator(Modifier.fillMaxWidth());Text("写实封面正在生成，任务在后台继续，重新打开相同活动资料可继续查看。",fontSize=14.sp)}
  ErrorLine(error)
  if(coverJob.isNotBlank())Row{if(!generating)TextButton({pollRetry++}){Text("重读生成结果")};TextButton({coverJob="";error="后台继续生成，稍后可查看结果"}){Text("暂不等待")}}
  if(coverJob.isBlank())TextButton({scope.launch{try{recentJobs=jsonRows(api.call("/activities/cover-jobs").getJSONArray("items"))}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}}){Text("查看后台生成结果")}
  Button({scope.launch{busy=true;error="";try{val b=fields().put("clientRequestId",request).put("capacity",if(capacity.isBlank())JSONObject.NULL else capacity.toInt())
    .put("arrivalAt",arrivalAt.takeIf{it.isNotBlank()}?:JSONObject.NULL)
    .put("arrivalAddress",arrivalAddress.trim().takeIf{it.isNotBlank()}?:JSONObject.NULL);if(deadline.isNotBlank())b.put("signupDeadline",apiDate(deadline));b.put("coverId",JSONObject(chosen).getString("coverId"));if(existing!=null)b.put("revision",existing.getInt("revision"));api.call("/activities"+(existing?.let{"/${it.getString("activityId")}"}?:""),if(existing==null)"POST"else "PATCH",b);onSaved()}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}},enabled=!busy&&!generating&&coverJob.isBlank()&&requiredReady&&chosen.isNotBlank(),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).semantics{contentDescription="提交活动资料"}){Text(if(busy)"正在保存"else if(existing==null)"发布活动"else "保存修改")}
 }}
}
@Composable fun ActivityInformation(api:ArchiveApi,me:Member,id:String,onClose:()->Unit,onEdit:(JSONObject)->Unit){
 var registration by rememberSaveable{mutableStateOf(false)};var roster by rememberSaveable{mutableStateOf(false)};
 var data by remember{mutableStateOf<JSONObject?>(null)};var revision by remember{mutableIntStateOf(0)};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf("")};var confirmCancel by remember{mutableStateOf(false)};val scope=rememberCoroutineScope();val signupKey=rememberSaveable(revision){UUID.randomUUID().toString()};val cancelKey=rememberSaveable{UUID.randomUUID().toString()}
 LaunchedEffect(id,revision){try{data=api.call("/activities/$id");error=""}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}
 if(registration)ActivityRegistration(api,me,id,onClose={registration=false},onSaved={revision++})
 if(roster)ActivityRegistration(api,me,id,listOnly=true,onClose={roster=false;revision++})
 if(confirmCancel)AlertDialog(onDismissRequest={confirmCancel=false},title={Text("取消活动")},text={Text("取消后所有成员不能继续报名，原报名记录保留。")},confirmButton={TextButton({scope.launch{busy=true;try{api.call("/activities/$id","PATCH",JSONObject().put("clientRequestId",cancelKey).put("revision",data!!.getInt("revision")).put("cancelled",true));confirmCancel=false;revision++}catch(e:Exception){error=friendly(e)}finally{busy=false}}},enabled=!busy){Text("确认取消")}},dismissButton={TextButton({confirmCancel=false}){Text("返回")}})
 FullPage("活动详情",onClose){LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
  item{ErrorLine(error);if(data==null||error.isNotBlank())TextButton({revision++}){Text("重新读取活动")}}
  data?.let{a->
   item{PageCard(a.getString("title")){Text(activityStatus(a),color=OaPalette.Primary);Text(activityDateRange(a.getString("startDate"),a.getString("endDate")));Text("地点 / 线上方式：${a.getString("location")}");Text(a.optString("description").ifBlank{"暂无补充说明"});Text("更新时间 ${Rules.displayTime(a.optString("updatedAt"))}",fontSize=13.sp,color=OaPalette.TextSub)}}
   item{PageCard("活动报名"){Text("${a.getInt("registrationCount")} 人已报名",fontSize=24.sp);Text(if(a.isNull("capacity"))"不限人数"else "队友名额上限 ${a.getInt("capacity")} 人");Text("报名截止 ${Rules.displayTime(a.optString("signupDeadline"))}");Text(when{a.optBoolean("onLeave")->"你已请假";a.optBoolean("registered")->"你已报名";else->"你尚未报名"},color=OaPalette.Primary)
    Button({registration=true},enabled=!busy&&(a.optBoolean("canRegister")||a.optBoolean("canTakeLeave")),modifier=Modifier.fillMaxWidth()){Text(when{a.optBoolean("onLeave")->"查看请假";a.optBoolean("registered")->"修改报名";else->"报名"})}
    TextButton({roster=true}){Text("查看报名名单与人数合计")}
    Text("截止和剩余名额以服务器校验为准 · 北京时间",fontSize=13.sp,color=OaPalette.TextSub)
   }}
   if(a.optBoolean("canManage")&&!a.optBoolean("cancelled"))item{PageCard("活动管理"){OutlinedButton({onEdit(a)},enabled=!busy){Text("编辑活动")};TextButton({confirmCancel=true},enabled=!busy){Text("取消活动",color=MaterialTheme.colorScheme.error)}}}
   item{Text("报名队友",fontSize=20.sp)}
   items(jsonRows(a.optJSONArray("attendees")),key={it.getString("memberId")}){m->PageCard(""){Text(m.getString("name"),fontSize=17.sp);Text("大人 ${m.optInt("adultCount",1)} 人 · 小孩 ${m.optInt("childCount",0)} 人",fontSize=13.sp,color=OaPalette.TextSub)}}
  }
 }}
}
