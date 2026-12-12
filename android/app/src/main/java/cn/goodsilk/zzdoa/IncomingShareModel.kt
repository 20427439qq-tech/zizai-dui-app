package cn.goodsilk.zzdoa

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class IncomingShareState(val batch:IncomingShare?=null,val receiving:Boolean=true,val sending:Boolean=false,val error:String="",val progress:MediaTransfer?=null)

internal class IncomingShareModel(app:Application):AndroidViewModel(app) {
 private val store=IncomingShareStore(app)
 private val mutable=MutableStateFlow(IncomingShareState())
 val state=mutable.asStateFlow()
 var batchId:String="";private set
 private var receivingJob:Job?=null
 fun initialize(intent:Intent,restoredId:String?) {
  if(batchId.isNotEmpty())return
  batchId=restoredId ?: UUID.randomUUID().toString()
  receivingJob=viewModelScope.launch {
   try {
    val batch=if(restoredId!=null) withContext(Dispatchers.IO) { store.load(batchId) } else store.receive(intent,batchId)
    mutable.value=IncomingShareState(batch,receiving=false)
   } catch(e:CancellationException) { throw e }
   catch(e:Exception) { mutable.value=IncomingShareState(receiving=false,error=e.message ?: "读取分享失败，请重新分享") }
  }
 }
 fun send(me:Member,conversationId:String,conversationName:String) {
  val initial=state.value.batch ?: return
  if(state.value.sending || initial.messageId.isNotBlank())return
  mutable.update { it.copy(sending=true,error="") }
  viewModelScope.launch {
   var batch=initial
   try {
    // Reload the encrypted session so another Activity's logout/account switch cannot reuse an old identity.
    val api=ArchiveApi(getApplication());val current=api.me()
    require(current.id==me.id && !current.passwordChangeRequired) { "登录身份已变化，请关闭分享后重新登录" }
    require(batch.ownerId.isEmpty() || batch.ownerId==current.id) { "这份分享属于其他账号，请重新分享" }
    require(batch.conversationId.isEmpty() || batch.conversationId==conversationId) { "请在原会话重试，避免重复发送" }
    val caps=api.capabilities();require(caps.messages && (batch.files.isEmpty() || caps.upload)) { "当前账号暂不能发送附件" }
    val targets=jsonRows(api.call("/social/share-targets","POST",JSONObject()).getJSONArray("items"))
    val target=targets.firstOrNull { it.optString("conversationId")==conversationId } ?: error("当前已无权访问所选聊天，请重新分享")
    batch=batch.copy(ownerId=current.id,conversationId=conversationId,conversationName=target.optString("name",conversationName))
    withContext(Dispatchers.IO) { store.save(batch) };mutable.update { it.copy(batch=batch) }
    for(file in batch.files) {
     if(file.id !in batch.uploaded) {
      val uploadedId=api.uploadChatAttachment(conversationId,file) { progress -> mutable.update { it.copy(progress=progress) } }
      batch=batch.copy(uploaded=batch.uploaded+(file.id to uploadedId))
      withContext(Dispatchers.IO) { store.save(batch) };mutable.update { it.copy(batch=batch) }
     }
    }
    require(ArchiveApi(getApplication()).me().id==current.id) { "登录身份已变化，文件尚未发送到聊天" }
    val response=api.call("/social/conversations/$conversationId/messages","POST",JSONObject()
     .put("clientRequestId",batch.id).put("text",batch.text).put("attachmentIds",JSONArray(batch.files.map { batch.uploaded.getValue(it.id) })))
    batch=batch.copy(messageId=response.getString("messageId"))
    withContext(Dispatchers.IO) { store.save(batch) }
    mutable.update { it.copy(batch=batch,sending=false,progress=null) }
   } catch(e:CancellationException) { throw e }
   catch(e:Exception) { mutable.update { it.copy(batch=batch,sending=false,progress=null,error=friendly(e)) } }
  }
 }
 fun close(onClosed:()->Unit) {
  if(state.value.sending)return
  viewModelScope.launch {
   receivingJob?.cancelAndJoin()
   withContext(Dispatchers.IO) { state.value.batch?.let(store::discard) ?: store.discardIncomplete(batchId) }
   onClosed()
  }
 }
}
