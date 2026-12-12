package cn.goodsilk.zzdoa

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.time.LocalDate

internal val chatHomeworkLabels=mapOf("work_plan" to "计划","steps" to "万步","scripture_copy" to "练字","video_diary" to "视频","chant_audio" to "诵读","written_assignment" to "作业","company_philosophy" to "哲学")
internal fun chatHomeworkComplete(status:String?,id:String?)=status in setOf("on_time","late")&&!id.isNullOrBlank()&&id!="null"
internal val ChatHomeworkDoneColor=Color(0xFF9CA3AF)
@Composable internal fun ChatHomeworkProgressContent(day:LocalDate,rows:Map<String,Pair<String?,String?>>,known:Boolean,enabled:Boolean,onSubmit:(String)->Unit){
 val types=Rules.scheduled(day)
 Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,modifier=Modifier.semantics{contentDescription="今日作业进度"}){
  types.forEach{type->val done=known&&rows[type]?.let{(it.first in setOf("excused","health_qualified")||chatHomeworkComplete(it.first,it.second))}==true
   TextButton({onSubmit(type)},enabled=enabled&&known&&!done,contentPadding=PaddingValues(horizontal=6.dp),colors=ButtonDefaults.textButtonColors(contentColor=OaPalette.Primary,disabledContentColor=if(done)ChatHomeworkDoneColor else OaPalette.Primary.copy(alpha=.55f)),modifier=Modifier.defaultMinSize(minWidth=36.dp).semantics{contentDescription="作业进度：$type";stateDescription=if(known&&rows[type]?.first=="excused")"已请假"else if(done)"已交"else if(known)"未交"else "待读取"}){Text(chatHomeworkLabels.getValue(type),fontSize=14.sp,maxLines=1,softWrap=false)}
  }
 }
}
@Composable internal fun ChatHomeworkProgress(api:ArchiveApi,me:Member,demo:Boolean,refresh:Int,enabled:Boolean,onSubmit:(String,String)->Unit){
 val active=foreground();var day by remember(me.id){mutableStateOf(Rules.today())};var rows by remember(me.id){mutableStateOf<Map<String,Pair<String?,String?>>>(emptyMap())};var known by remember(me.id){mutableStateOf(false)};var failed by remember(me.id){mutableStateOf(false)};var retry by remember{mutableIntStateOf(0)}
 LaunchedEffect(active,me.id,demo,refresh,retry){if(active)while(true){try{
  if(demo){known=false;failed=false}else{
   val data=api.call("/checkins");val today=LocalDate.parse(data.getString("date"));day=today
   val fresh=jsonRows(data.getJSONArray("items")).associate{
    val state=when{
     it.optJSONObject("healthSteps")?.optString("state")=="qualified"->"health_qualified"
     !it.isNull("homeworkLeave")&&!chatHomeworkComplete(it.optString("status"),it.optString("submissionId"))->"excused"
     else->it.optString("status")
    }
    it.getString("type") to (state to it.optString("submissionId"))
   }
   require(Rules.scheduled(today).all{fresh.containsKey(it)});rows=fresh;known=true;failed=false
  }
 }catch(e:CancellationException){throw e}catch(_:Exception){known=false;failed=true};delay(10000)}}
 ChatHomeworkProgressContent(day,rows,known,enabled){type->onSubmit(type,day.toString())}
 if(failed)TextButton({retry++},contentPadding=PaddingValues(horizontal=4.dp)){Text("重试",fontSize=13.sp,color=Color(0xFF8A5A2B))}
}
