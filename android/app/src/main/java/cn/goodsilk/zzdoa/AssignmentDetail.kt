package cn.goodsilk.zzdoa
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject
@Composable fun AssignmentDialog(selected:Assignment,api:ArchiveApi,demo:Boolean,initialTab:Int=0,navigation:(@Composable ()->Unit)?=null,reviewFooter:(@Composable (String?)->Unit)?=null,onClose:()->Unit){
 var detail by remember(selected.id){mutableStateOf<Assignment?>(if(demo)selected else null)}
 var meta by remember(selected.id){mutableStateOf<JSONObject?>(null)}
 var error by remember(selected.id){mutableStateOf("")};var retry by remember(selected.id){mutableIntStateOf(0)};var source by rememberSaveable(selected.id){mutableIntStateOf(0)};var retrying by remember(selected.id){mutableStateOf(false)}
 val active=foreground();val scope=rememberCoroutineScope();val clipboard=LocalClipboardManager.current
 LaunchedEffect(selected.id,retry,active){if(!demo&&active)try{while(true){val d=api.detail(selected.id);detail=d;error="";meta=runCatching{val q=okhttp3.HttpUrl.Builder().scheme("https").host("zzd.goodsilk.cn").addPathSegment("api").addQueryParameter("memberId",d.memberId).addQueryParameter("date",d.date).addQueryParameter("type",d.type).build().encodedQuery;api.call("/checkins/team/item?$q").takeIf{it.optString("submissionId")==d.id}}.getOrNull();if(d.processing.none{it.status in listOf("queued","running","retry")||it.editionStatus in listOf("queued","running")})break;delay(5000)}}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}}
 val d=detail?:selected;val originals=d.assets.filter{it.kind !in setOf("extracted_text","compressed_video")};val count=originals.size;val current=source.coerceIn(0,(count-1).coerceAtLeast(0));val asset=originals.getOrNull(current)
 var stepPhotos by remember(selected.id){mutableStateOf(false)}
 api.member?.takeIf{stepPhotos && it.id==d.memberId}?.let{StepsPhotoPage(api,it,d.date,demo){stepPhotos=false}}
 val p=if(asset==null)d.processing.getOrNull(current)else HomeworkDetailPresentation.processing(asset,originals,d.processing)
 val evidence=jsonRows(meta?.optJSONArray("sources")).firstOrNull{it.optString("attachmentId")==asset?.id}
 val body=p?.editedText?.takeIf{it.isNotBlank()}?:p?.text.orEmpty()
 var expanded by remember(selected.id,asset?.id){mutableStateOf(false)};var raw by remember(selected.id,asset?.id){mutableStateOf(false)};var copied by remember(selected.id,asset?.id,body){mutableStateOf(false)};var seek by remember(selected.id,asset?.id){mutableStateOf<Long?>(null)}
 fun retryParsing(){if(!retrying&&!demo)scope.launch{retrying=true;try{api.call("/assignments/${selected.id}/processing/retry","POST",requestData());retry++}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{retrying=false}}}
 FullPage("作业详情",onClose){Column(Modifier.fillMaxSize().background(CheckinPalette.Cream)){
  val list=rememberLazyListState();LaunchedEffect(asset?.id){list.scrollToItem(0)}
  LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=list,contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
   navigation?.let{item{it()}}
   item{Column(verticalArrangement=Arrangement.spacedBy(7.dp)){Text("${Rules.types[d.type]?:d.title} · ${d.date}",fontSize=23.sp,fontWeight=FontWeight.SemiBold,color=CheckinPalette.Ink);Text("${d.studentNo} ${d.name}",fontSize=16.sp,color=CheckinPalette.Ink);Text((if(d.submittedAt.isNullOrBlank())"提交状态待确认"else if(d.timeliness=="late")"迟交"else"已按时提交")+(d.submittedAt?.let{" · "+Rules.displayTime(it)}?:""),fontSize=14.sp,color=if(d.timeliness=="late")CheckinPalette.Amber else OaPalette.TextSub);if(d.isTest)Text("测试资料",fontSize=13.sp)}}
   if(error.isNotBlank())item{ErrorLine(error);TextButton({retry++}){Text("重新读取")}}
   if(detail==null&&error.isBlank())item{CircularProgressIndicator()}
   if(d.type=="steps" && api.member?.id==d.memberId && !demo)item{TextButton({stepPhotos=true}){Text("查看当天照片")}}
   if(count>1)item{Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){repeat(count){i->FilterChip(selected=current==i,onClick={source=i},label={Text("第${i+1}份",fontSize=14.sp)},colors=FilterChipDefaults.filterChipColors(selectedContainerColor=CheckinPalette.Ink.copy(alpha=0.10f),selectedLabelColor=CheckinPalette.Ink))}}}
   asset?.let{item(key=it.id){HomeworkOriginal(it,api,demo,seek)}}
   item{DetailCard(if(d.type=="chant_audio")"文件名核验"else"解析文字"){
    if(p?.status in listOf("queued","running","retry"))Text("作业已提交，文字识别中…",fontSize=14.sp)
    if(p?.status in listOf("failed","blocked")){Text(p?.errorMessage?:"文字暂未识别成功，请结合原作业核对。",fontSize=14.sp);if(api.member?.id==d.memberId||api.member?.isSuperadmin==true)TextButton({retryParsing()},enabled=!retrying&&!demo){Text("重新识别")}}
    if(!p?.editedText.isNullOrBlank())Text("整理稿 · 请结合视频核对原意",fontSize=13.sp,color=OaPalette.TextSub)
    if(body.isNotBlank()){
     SelectionContainer{Text(if(expanded)body else body.take(600),fontSize=17.sp,lineHeight=27.sp,maxLines=if(expanded)Int.MAX_VALUE else 7)}
     Row{TextButton({expanded=!expanded}){Text(if(expanded)"收起全文"else"展开全文")};TextButton({clipboard.setText(AnnotatedString(body));copied=true}){Text(if(copied)"已复制"else"复制文字")}}
    }else Text(if(d.type=="chant_audio")"仅按文件名核验日期、学号，不转写录音。"else"暂无识别文字，请结合上方原作业核对。",fontSize=14.sp,color=OaPalette.TextSub)
    if(d.type=="chant_audio")Text("文件名：${asset?.name?:"未提供"}",fontSize=14.sp)
    if(!p?.editedText.isNullOrBlank()){TextButton({raw=!raw}){Text(if(raw)"收起原始转写"else"查看原始转写")};if(raw)SelectionContainer{Text(p?.text.orEmpty(),fontSize=16.sp,lineHeight=26.sp)};p?.editionUncertain?.forEach{Text("待核：$it",fontSize=13.sp)}}
    if(p?.editionStatus in listOf("queued","running"))Text("正在整理文字，原始转写已保留。",fontSize=14.sp)
    if(p?.editionStatus in listOf("failed","blocked")){Text("文字整理暂未完成，原始转写已保留。",fontSize=14.sp);if(api.member?.id==d.memberId||api.member?.isSuperadmin==true)TextButton({retryParsing()},enabled=!retrying&&!demo){Text("重新整理文字")}}
    p?.segments?.filter{it.seekable}?.forEach{segment->TextButton({seek=segment.startMillis}){Text("%02d:%02d".format(segment.startMillis/60000,segment.startMillis/1000%60)+" · "+segment.text,fontSize=14.sp)}}
    if(d.type!="chant_audio")Text("机器识别，可能有误。",fontSize=13.sp,color=OaPalette.TextSub)
   }}
   if(evidence!=null)item{DetailCard("核验依据"){Text(evidence.optString("reason").takeUnless{it.isBlank()||it=="null"}?:"等待核验",fontSize=15.sp,color=CheckinPalette.Ink);Text("作业日期：${d.date}",fontSize=14.sp);p?.observedDate?.let{Text("读出日期：$it",fontSize=14.sp)};if(d.type=="steps"){val step=Regex("([0-9][0-9,]*)\\s*步").find(evidence.optString("reason"))?.groupValues?.get(1);Text(step?.let{"$it 步"}?:"步数待确认",fontSize=28.sp,fontWeight=FontWeight.SemiBold,color=CheckinPalette.Ink);Text("图片来源 · 达标线 10,000 步",fontSize=14.sp)}}}
  }
  if(reviewFooter!=null)reviewFooter.invoke(asset?.id)else if(evidence!=null)CheckinReviewPanel(api,evidence){retry++}
 }}
}
@Composable private fun DetailCard(title:String,content:@Composable ColumnScope.()->Unit){Surface(color=androidx.compose.ui.graphics.Color.White,shape=RoundedCornerShape(18.dp)){Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){Text(title,fontSize=17.sp,fontWeight=FontWeight.SemiBold,color=CheckinPalette.Ink);content()}}}
