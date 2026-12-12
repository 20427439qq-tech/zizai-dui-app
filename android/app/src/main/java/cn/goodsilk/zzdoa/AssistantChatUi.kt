package cn.goodsilk.zzdoa

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable fun AssistantContextBar(name:String?,generation:JSONObject?,receivedAt:Long,onEnd:()->Unit){
 var tick by remember{mutableLongStateOf(SystemClock.elapsedRealtime())}
 LaunchedEffect(generation){while(true){tick=SystemClock.elapsedRealtime();delay(1000)}}
 val items=generation?.optJSONArray("items");val count=items?.length()?:0
 Column(Modifier.fillMaxWidth().background(Color(0xFFEDEFF2)).padding(horizontal=12.dp)){
  if(count>0){for(i in 0 until count){val item=items!!.getJSONObject(i);val view=assistantProgressView(item,generation.optString("serverTime"),tick-receivedAt)
   Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
    Text(if(view.live)"●" else "○",color=if(view.live)OaPalette.Primary.copy(alpha=if(tick/1000%2==0L)1f else 0.4f)else OaPalette.TextSub,fontSize=12.sp)
    Column(Modifier.weight(1f).padding(start=8.dp)){
     Text(item.optString("name")+"："+view.text,fontSize=13.sp,color=OaPalette.TextSub)
     if(view.live)Text("已等待${view.elapsedSeconds}秒"+if(count>1)" · ${i+1}/$count" else "",fontSize=13.sp,color=OaPalette.TextSub)
    }
    if(i==0&&name!=null)TextButton(onEnd){Text("结束",fontSize=14.sp)}
   }
  }}
  if(name!=null&&count==0)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Text("正在与${name}对话，可直接追问",Modifier.weight(1f),fontSize=13.sp,color=OaPalette.TextSub)
   TextButton(onEnd){Text("结束",fontSize=14.sp)}
  }
 }
}
