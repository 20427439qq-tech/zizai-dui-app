package cn.goodsilk.zzdoa

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.JSONArray
import org.json.JSONObject

@Composable fun MentionReminderBanner(count:Int,locating:Boolean,onClick:()->Unit,onDismiss:()->Unit={}){
 val tint=Color(0xFF805000)
 Row(Modifier.fillMaxWidth().background(Color(0xFFFFF3D9)).padding(start=16.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically){
  Row(Modifier.weight(1f).clickable(enabled=!locating,onClick=onClick).semantics(mergeDescendants=true){contentDescription=if(locating)"有人@我，正在定位"else "有人@我，${count}条，点击定位"}.padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
   Text("@",color=Color(0xFFB45F00),fontSize=19.sp,fontWeight=FontWeight.Bold)
   Text("有人@我",fontSize=15.sp,fontWeight=FontWeight.SemiBold,color=tint)
   Text(if(locating)"正在定位…"else "${count}条 · 点击查看",Modifier.weight(1f),fontSize=14.sp,color=tint)
  }
  IconButton(onDismiss){Icon(Icons.Default.Close,contentDescription="关闭@提醒",tint=tint,modifier=Modifier.size(20.dp))}
 }
}

@Composable fun MentionMessageText(value:String,mentions:JSONArray?,meId:String,highlight:String="",sourceVisualBody:JSONObject?=null){
 val visual=sourceVisualBody?.toString()
 val glyphs=remember(value,visual){capturedGlyphRuns(value,sourceVisualBody)}
 val inline=capturedGlyphContent(glyphs)
 val raw=mentions?.toString().orEmpty()
 val ranges=remember(value,raw){
  val rows=runCatching{val array=JSONArray(raw);(0 until array.length()).mapNotNull{i->array.optJSONObject(i)?.let{MessageMention(it.optString("memberId"),it.optString("name"),it.optInt("start",-1),it.optInt("end",-1))}}}.getOrDefault(emptyList())
  validMessageMentions(value,rows)
 }
 val mentionSummary=remember(ranges){ranges.map{it.name}.distinct().joinToString("、")}

 val annotated=remember(value,ranges,meId,highlight,glyphs){buildAnnotatedString{
  if(glyphs==null)append(value)else glyphs.forEachIndexed{i,r->if(r.kind=="text")append(r.text)else appendInlineContent("native-glyph-$i","\ufffc")}
  chatKeywordRanges(value,highlight).forEach{addStyle(SpanStyle(background=Color(0xFFFFE6AF),fontWeight=FontWeight.SemiBold),it.first,it.last+1)}
  for(r in ranges){addStyle(SpanStyle(color=Color(0xFF1763AE),fontWeight=FontWeight.SemiBold,background=if(r.memberId==meId)Color(0xFFFFE6AF)else Color.Transparent),r.start,r.end);addStringAnnotation("mention",r.memberId,r.start,r.end)}
 }}
 Text(annotated,Modifier.padding(12.dp).semantics{if(ranges.isNotEmpty())stateDescription="提及："+mentionSummary},fontSize=16.sp,inlineContent=inline)
}
