package cn.goodsilk.zzdoa

import android.app.DatePickerDialog
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import java.io.File
import java.time.LocalDate

@Composable fun FilterMenu(label:String,value:String,options:List<Pair<String,String>>,onChange:(String)->Unit){
 var expanded by remember{mutableStateOf(false)}
 Box {OutlinedButton({expanded=true},Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(10.dp)){Column(Modifier.fillMaxWidth()){Text(label,fontSize=13.sp,color=OaPalette.TextSub);Text(options.find{it.first==value}?.second?:"待确认",fontSize=14.sp)}};DropdownMenu(expanded,{expanded=false},Modifier.heightIn(max=360.dp)){options.forEach{(id,name)->DropdownMenuItem(text={Text(name,fontSize=14.sp)},onClick={expanded=false;onChange(id)})}}}
}
@Composable fun DateButton(label:String,value:String,onChange:(String)->Unit)=DateButton(label,value,null,onChange)
@Composable fun DateButton(label:String,value:String,minimum:String?,onChange:(String)->Unit){
 val context=LocalContext.current
 OutlinedButton({val d=runCatching{LocalDate.parse(value)}.getOrDefault(Rules.today());DatePickerDialog(context,{_,y,m,day->onChange(LocalDate.of(y,m+1,day).toString())},d.year,d.monthValue-1,d.dayOfMonth).apply{datePicker.minDate=(minimum?.let{LocalDate.parse(it)}?:LocalDate.of(1,1,1)).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()}.show()},Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(10.dp)){Column(Modifier.fillMaxWidth()){Text(label,fontSize=13.sp,color=OaPalette.TextSub);Text(value,fontSize=14.sp)}}
}
@Composable private fun ArchiveChoice(value:String,options:List<Pair<String,String>>,onChange:(String)->Unit){
 var open by remember{mutableStateOf(false)}
 Box{OutlinedButton({open=true},shape=RoundedCornerShape(10.dp),contentPadding=PaddingValues(horizontal=12.dp,vertical=8.dp)){Text(options.find{it.first==value}?.second?:"全部",fontSize=14.sp,maxLines=1);Text("⌄",Modifier.padding(start=8.dp))};DropdownMenu(open,{open=false},Modifier.heightIn(max=360.dp)){options.forEach{(id,label)->DropdownMenuItem(text={Text(label,fontSize=15.sp)},onClick={open=false;onChange(id)})}}}
}
internal fun archivePreview(a:Assignment):String{
 val items=a.processing
 val text=items.firstOrNull{it.status=="done"&&!it.text.isNullOrBlank()&&it.engine!="filename-parser-v1"}?.let{it.editedText?:it.text}
 if(!text.isNullOrBlank())return text.replace(Regex("\\s+")," ").take(120)
 return when{items.any{it.status in setOf("queued","running","retry")}->"文字识别中…";items.any{it.status in setOf("failed","blocked")}->"文字暂未识别成功，可查看原作业";a.type=="chant_audio"->"暂无转写文字，可播放原录音";else->"暂无识别文字，可查看原作业"}
}
@Composable fun ArchiveScreen(api:ArchiveApi,me:Member,catalog:Catalog,demo:Boolean){
 val defaults=remember(catalog.today){Rules.range("30",catalog.today)}
 val ranges=listOf("today" to "当日","yesterday" to "昨日","7" to "近7天","30" to "近30天","90" to "近90天","year" to "今年","all" to "全部历史","custom" to "自定义")
 var start by rememberSaveable{mutableStateOf(defaults.first.toString())};var end by rememberSaveable{mutableStateOf(defaults.second.toString())};var preset by rememberSaveable{mutableStateOf("30")};var member by rememberSaveable{mutableStateOf(me.id)};var type by rememberSaveable{mutableStateOf("")};var query by rememberSaveable{mutableStateOf("")};var page by remember{mutableIntStateOf(1)};var retry by remember{mutableIntStateOf(0)}
 var rows by remember{mutableStateOf<List<Assignment>>(emptyList())};var total by remember{mutableStateOf<Int?>(null)};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf("")};var detail by remember{mutableStateOf<Assignment?>(null)};var filters by remember{mutableStateOf(false)}
 var draftStart by remember{mutableStateOf(start)};var draftEnd by remember{mutableStateOf(end)};var draftMember by remember{mutableStateOf(member)}
 val manager=androidx.compose.ui.platform.LocalFocusManager.current;val keyboard=androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
 val state=rememberLazyListState()
 fun openFilters(){manager.clearFocus();keyboard?.hide();draftStart=start;draftEnd=end;draftMember=member;filters=true}
 LaunchedEffect(start,end,member,type,query){page=1;rows=emptyList();total=null;state.scrollToItem(0)}
 LaunchedEffect(start,end,member,type,query,page,retry){busy=true;error="";try{delay(300);require(Rules.validRange(start,end)){"请选择有效的日期范围"};val result=if(demo)Demo.query(ArchiveFilter(start,end,member,type,page,20,query.trim()))else api.query(ArchiveFilter(start,end,member,type,page,20,query.trim()));rows=if(page==1)result.items else (rows+result.items).distinctBy{it.id};total=result.total}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}
 detail?.let{AssignmentDialog(it,api,demo){detail=null}}
 if(filters)FullPage("筛选作业",{filters=false}){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
  Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){Box(Modifier.weight(1f)){DateButton("开始日期",draftStart){draftStart=it}};Box(Modifier.weight(1f)){DateButton("结束日期",draftEnd){draftEnd=it}}}
  FilterMenu("成员",draftMember,listOf(me.id to "仅看本人","" to "全队成员")+catalog.members.filter{it.id!=me.id}.map{it.id to "${it.name} · ${it.studentNo}"}){draftMember=it}
  Button({start=draftStart;end=draftEnd;member=draftMember;preset="custom";filters=false},enabled=Rules.validRange(draftStart,draftEnd),modifier=Modifier.fillMaxWidth()){Text("应用筛选")}
 }}
 Column(Modifier.fillMaxSize()){
  Column(Modifier.padding(horizontal=16.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
   Row(Modifier.fillMaxWidth()){Text(when(member){me.id->"${me.name}的作业";""->"全队作业";else->"${catalog.members.find{it.id==member}?.name?:"所选成员"}的作业"},Modifier.weight(1f),fontSize=14.sp,color=OaPalette.TextSub);if(demo)Text("示例数据",fontSize=13.sp,color=OaPalette.TextSub)}
   OutlinedTextField(query,{query=it.take(200)},Modifier.fillMaxWidth(),placeholder={Text("搜索文字、文件名",fontSize=15.sp)},singleLine=true,shape=RoundedCornerShape(12.dp),leadingIcon={Text("⌕",fontSize=28.sp,color=OaPalette.TextSub)})
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
    ArchiveChoice(preset,ranges){v->if(v=="custom")openFilters()else{preset=v;val d=Rules.range(v,catalog.today);start=d.first.toString();end=d.second.toString()}}
    Box(Modifier.weight(1f)){ArchiveChoice(type,listOf("" to "全部作业")+catalog.types.toList()){type=it}}
    TextButton({openFilters()}){Text("筛选",fontSize=14.sp)}
   }
   if(preset=="custom")Text("$start — $end",fontSize=13.sp,color=OaPalette.TextSub)
  }
  LazyColumn(Modifier.weight(1f),state=state,contentPadding=PaddingValues(start=16.dp,end=16.dp,bottom=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
   if(error.isNotBlank())item{ErrorLine(error);TextButton({retry++}){Text("重新读取")}}
   if(rows.isEmpty()&&!busy&&error.isBlank()&&total!=null)item{PageCard("暂无作业"){Text(if(query.isNotBlank())"未找到匹配的文字或文件名，试试其他关键词。"else "可调整日期或作业类型。",fontSize=15.sp,color=OaPalette.TextSub)}}
   rows.forEachIndexed{index,a->
    if(index==0||rows[index-1].date!=a.date)item(key="date-${a.date}"){Text(runCatching{LocalDate.parse(a.date).format(java.time.format.DateTimeFormatter.ofPattern("M月d日  EEEE",java.util.Locale.CHINESE))}.getOrDefault(a.date),Modifier.padding(top=8.dp),fontSize=19.sp,fontWeight=FontWeight.SemiBold)}
    item(key=a.id){Card(onClick={detail=a},shape=RoundedCornerShape(14.dp),colors=CardDefaults.cardColors(containerColor=Color.White),modifier=Modifier.fillMaxWidth()){
     Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
      Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){Text(catalog.types[a.type]?:a.title,fontSize=18.sp,fontWeight=FontWeight.SemiBold);val time=Rules.displayTime(a.submittedAt);Text((if(member!=me.id)"${a.name} · "else "")+if(time.contains(' '))time.substringAfter(' ').take(5)else "提交时间待确认",fontSize=13.sp,color=OaPalette.TextSub)}}
      Text(archivePreview(a),fontSize=15.sp,color=OaPalette.TextSub,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
      Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("${a.attachmentCount}份附件",Modifier.weight(1f),fontSize=14.sp,color=OaPalette.TextSub);Text("查看文字 ›",fontSize=15.sp,color=OaPalette.Primary)}
     }
    }}
   }
   if(busy)item{Box(Modifier.fillMaxWidth().padding(10.dp),contentAlignment=Alignment.Center){CircularProgressIndicator(Modifier.size(24.dp))}}
   if(total!=null&&rows.isNotEmpty())item{Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){if(rows.size<total!!)TextButton({if(!busy)page++},enabled=!busy&&error.isBlank()){Text("加载更多")};Text("已显示 ${rows.size} / $total 项",fontSize=13.sp,color=OaPalette.TextSub)}}
  }
 }
}
