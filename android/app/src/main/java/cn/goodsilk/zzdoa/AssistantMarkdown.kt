package cn.goodsilk.zzdoa

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable fun AssistantMarkdownText(document:JSONObject,meId:String,highlight:String="",modifier:Modifier=Modifier,onOpenLink:((String)->Unit)?=null){
 Column(modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
  jsonRows(document.optJSONArray("blocks")).forEach { block ->
   val kind=block.optString("kind");val heading=kind=="heading"
   val font=if(heading&&block.optInt("level",3)<=2)20.sp else if(heading)18.sp else if(kind=="code")14.sp else 16.sp
   val runs=jsonRows(block.optJSONArray("runs"))
   val annotated=remember(block.toString(),meId,highlight,onOpenLink){buildAnnotatedString{
    runs.forEach { run ->
     val start=length;append(run.optString("text"));val end=length
     if(start<end){
      val mention=run.optString("memberId").isNotBlank();val url=run.optString("url")
      addStyle(SpanStyle(fontWeight=if(heading||run.optBoolean("bold")||mention)FontWeight.Bold else FontWeight.Normal,fontStyle=if(run.optBoolean("italic"))FontStyle.Italic else FontStyle.Normal,fontFamily=if(run.optBoolean("code"))FontFamily.Monospace else FontFamily.Default,color=if(mention||url.isNotBlank())Color(0xFF1763AE)else Color.Unspecified,background=if(mention&&run.optString("memberId")==meId)Color(0xFFFFE6AF)else if(run.optBoolean("code"))Color(0xFFF0F1F4)else Color.Transparent),start,end)
      if(url.startsWith("https://")||url.startsWith("http://"))addLink(LinkAnnotation.Url(url,linkInteractionListener=onOpenLink?.let{open->LinkInteractionListener{open(url)}}),start,end)
     }
    }
    chatKeywordRanges(toString(),highlight).forEach{addStyle(SpanStyle(background=Color(0xFFFFE6AF),fontWeight=FontWeight.Bold),it.first,it.last+1)}
   }}
   when(kind){
    "divider"->HorizontalDivider(color=Color(0xFFE1E4EA))
    "list"->Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.Top){Text(block.optString("marker","•"),fontSize=16.sp);Text(annotated,Modifier.weight(1f,false),fontSize=font,lineHeight=25.sp)}
    "quote"->Row(Modifier.background(Color(0xFFF3F5F8),RoundedCornerShape(4.dp)).padding(8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){Box(Modifier.width(3.dp).heightIn(min=22.dp).background(Color(0xFFBCC9D9)));Text(annotated,Modifier.weight(1f,false),fontSize=font,lineHeight=25.sp,color=OaPalette.TextSub)}
    "code"->Text(annotated,Modifier.background(Color(0xFFF0F1F4),RoundedCornerShape(4.dp)).padding(8.dp),fontSize=font,lineHeight=22.sp)
    else->Text(annotated,fontSize=font,lineHeight=if(heading)28.sp else 25.sp)
   }
  }
 }
}
