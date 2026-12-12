package cn.goodsilk.zzdoa

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp

/** Historical source notice only. No recall command or target message is created. */
internal fun bridgeSystemNotice(kind:String?,raw:String,sourceName:String?,memberName:String):String? {
 if(kind!="system"||sourceName.isNullOrBlank()||memberName.isBlank())return null
 return if(raw=="\"$sourceName\" 撤回了一条消息")"\"$memberName\" 撤回了一条消息" else null
}

@Composable internal fun ChatSourceSystemNotice(value:String){
 Text(value,Modifier.fillMaxWidth(),fontSize=13.sp,color=OaPalette.TextSub,textAlign=TextAlign.Center)
}
