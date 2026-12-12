package cn.goodsilk.zzdoa

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

@Composable internal fun TeamCheckinReviewDialog(api:ArchiveApi,target:JSONObject,queue:List<JSONObject> = emptyList(),onClose:()->Unit){
 var activeTarget by remember(target){mutableStateOf(target)}
 val index=queue.indexOfFirst{it.optString("memberId")==activeTarget.optString("memberId")&&it.optString("date")==activeTarget.optString("date")&&it.optString("type")==activeTarget.optString("type")}
 var detail by remember(activeTarget){mutableStateOf<JSONObject?>(null)}
 var assignment by remember(activeTarget){mutableStateOf<Assignment?>(null)}
 var error by remember(activeTarget){mutableStateOf("")};var retry by remember{mutableIntStateOf(0)}
 LaunchedEffect(activeTarget,retry){detail=null;assignment=null;error="";try{
  val path=okhttp3.HttpUrl.Builder().scheme("https").host("zzd.goodsilk.cn").addPathSegment("api").addPathSegment("v1").addPathSegment("checkins").addPathSegment("team").addPathSegment("item")
   .addQueryParameter("memberId",activeTarget.getString("memberId")).addQueryParameter("date",activeTarget.getString("date")).addQueryParameter("type",activeTarget.getString("type")).build()
  val value=api.call("/checkins/team/item?"+path.encodedQuery);detail=value
  if(!value.isNull("submissionId")&&value.optString("submissionId").isNotBlank())assignment=api.detail(value.getString("submissionId"))
 }catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}
 val source=assignment;val meta=detail
 if(source!=null&&meta!=null){
  AssignmentDialog(source,api,false,initialTab=1,navigation={if(index>=0&&queue.size>1)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){TextButton({activeTarget=queue[index-1]},enabled=index>0){Text("上一份作业")};Text("${index+1} / ${queue.size}",fontSize=14.sp);TextButton({activeTarget=queue[index+1]},enabled=index<queue.lastIndex){Text("下一份作业")}}},reviewFooter={id->
   jsonRows(meta.optJSONArray("sources")).firstOrNull{it.optString("attachmentId")==id}?.let{item->CheckinReviewPanel(api,item,onClose)}
  },onClose=onClose)
 }else FullPage("原作业与核验",onClose){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  when{error.isNotBlank()->{ErrorLine(error);TextButton({retry++}){Text("重新读取")}};meta!=null->Text("当前没有可查看的作业，可能已被撤回，请返回列表刷新。",fontSize=16.sp);else->CircularProgressIndicator()}
 }}
}
@Composable internal fun CheckinReviewPanel(api:ArchiveApi,source:JSONObject,onReviewed:()->Unit){
 val id=source.getString("attachmentId");val scope=rememberCoroutineScope()
 var reason by remember(id){mutableStateOf("")};var decision by remember(id){mutableStateOf<String?>(null)}
 var rejecting by remember(id){mutableStateOf(false)}
 var error by remember(id){mutableStateOf("")};var busy by remember(id){mutableStateOf(false)}
 var savedRequest by remember(id){mutableStateOf<Pair<String,JSONObject>?>(null)}
 fun submit(value:String){
  if(busy)return
  val input=JSONObject().put("attachmentId",id).put("sourceSha",source.getString("sourceSha"))
   .put("expectedUpdatedAt",source.getString("expectedUpdatedAt")).put("decision",value)
   .put("reason",if(value=="failed")reason.trim() else "")
  val key=input.toString()
  val request=savedRequest?.takeIf{it.first==key}?.second?:input.put("clientRequestId",UUID.randomUUID().toString()).also{savedRequest=key to it}
  busy=true;error="";decision=null
  scope.launch{try{val result=api.call("/checkins/review","POST",request);check(result.optBoolean("ok")){"复核结果未确认，请刷新后查看"};onReviewed()}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}
 }
 Column(Modifier.fillMaxWidth().background(CheckinPalette.Paper).imePadding().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
  Text(if(source.optString("code")=="MANUAL_INVALID")"✕ 作业无效" else when(source.optString("status")){"passed"->"✓ 核验通过";"failed"->"✕ 核验未通过";"pending"->"? 待人工确认";else->"正在核验"},fontSize=16.sp,color=CheckinPalette.Ink)
  Text(source.optString("reason").takeUnless{it.isBlank()||it=="null"}?:"等待核验",fontSize=14.sp,color=if(source.optString("status")=="failed")MaterialTheme.colorScheme.error else CheckinPalette.Ink,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
  if(!source.isNull("reviewerName")&&source.optString("reviewerName").isNotBlank())Text("复核人：${source.optString("reviewerName")} · ${Rules.displayTime(source.optString("reviewedAt"))}",fontSize=13.sp,color=CheckinPalette.Muted)
  if(source.optBoolean("canReview")){
   Text("纪委审核 · 当前附件",fontSize=13.sp,color=CheckinPalette.Muted)
   ErrorLine(error)
   Text("判为无效后显示红叉，截止时仍无有效作业按规则乐捐 1,000 元。",fontSize=13.sp,color=CheckinPalette.Muted)
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
    OutlinedButton({rejecting=true},enabled=!busy,modifier=Modifier.weight(1f).heightIn(min=48.dp),contentPadding=PaddingValues(horizontal=4.dp)){Text("退回更正",fontSize=16.sp)}
    Button({decision="passed"},enabled=!busy,modifier=Modifier.weight(1f).heightIn(min=48.dp),contentPadding=PaddingValues(horizontal=4.dp),colors=ButtonDefaults.buttonColors(containerColor=CheckinPalette.Ink)){Text("确认通过",fontSize=16.sp)}
    OutlinedButton({submit("invalid")},enabled=!busy,modifier=Modifier.weight(1f).heightIn(min=48.dp),contentPadding=PaddingValues(horizontal=4.dp)){Text("无效",fontSize=16.sp,color=MaterialTheme.colorScheme.error)}
   }
   if(busy)Text("正在保存复核结果…",fontSize=14.sp)
  }else if(source.optString("status")=="pending")Text("待纪委核验；普通队员可查看原作业",fontSize=13.sp,color=Color(0xFFB27A00))
  else if(source.optString("status")=="processing")Text("正在解析，结果出来后可继续核验",fontSize=13.sp,color=CheckinPalette.Muted)
 }
 if(rejecting)AlertDialog(onDismissRequest={rejecting=false},title={Text("退回更正")},text={Column{Text("请填写当前附件的具体问题，仍无法判断可取消并保留问号。",fontSize=14.sp);OutlinedTextField(reason,{reason=it.take(1000)},Modifier.fillMaxWidth(),label={Text("更正原因（必填）")},maxLines=5)}},dismissButton={TextButton({rejecting=false}){Text("取消")}},confirmButton={TextButton({rejecting=false;decision="failed"},enabled=reason.isNotBlank()){Text("下一步")}})
 decision?.let{value->AlertDialog(onDismissRequest={if(!busy)decision=null},title={Text(if(value=="passed")"确认这份作业合格？"else "确认退回这份作业？")},
  text={Text(if(value=="passed")"请先核对原作业。确认后，打卡页和全员列表将同步为绿色勾。"else "退回后显示红叉，并私信本人、在全员群提醒更正。原因：$reason")},
  dismissButton={TextButton({decision=null},enabled=!busy){Text("取消")}},confirmButton={TextButton({submit(value)},enabled=!busy){Text(if(value=="passed")"确认通过"else "确认退回")}})}
}
