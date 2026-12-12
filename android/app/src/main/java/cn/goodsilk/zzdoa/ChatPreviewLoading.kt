package cn.goodsilk.zzdoa

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState

@Composable
internal fun <T> rememberChatPreview(
 attachmentId:String,sha256:String,memberId:String?,available:Boolean,previewRevision:String="",load:suspend ()->T?
):State<T?> = produceState<T?>(null,attachmentId,sha256,memberId,available,previewRevision){
 value=null
 value=if(available)load()else null
}
