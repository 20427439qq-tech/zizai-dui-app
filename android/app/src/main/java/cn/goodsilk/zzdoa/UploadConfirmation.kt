package cn.goodsilk.zzdoa

import okhttp3.OkHttpClient
import kotlinx.coroutines.*
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Media processing may outlast the ordinary API's 30-second read timeout. */
internal fun mediaUploadClient(base:OkHttpClient):OkHttpClient=base.newBuilder()
 .readTimeout(15,TimeUnit.MINUTES).writeTimeout(2,TimeUnit.MINUTES)
 .callTimeout(30,TimeUnit.MINUTES).retryOnConnectionFailure(false).build()

/** Query before retrying: a disconnected request may already be archived. Never PUT twice here. */
internal suspend fun confirmMediaUpload(query:suspend()->String,put:suspend()->Unit,onWaiting:()->Unit={},timeoutMillis:Long=15*60*1000L,pollMillis:Long=2000L){
 val completed=withTimeoutOrNull(timeoutMillis){
 var attempted=false;var failure:Throwable?=null
 while(true){
  currentCoroutineContext().ensureActive()
  val status=try{query()}catch(e:CancellationException){throw e}catch(e:IOException){failure=e;onWaiting();delay(pollMillis);continue}
  when(status){
   "archived"->return@withTimeoutOrNull true
   "uploading"->onWaiting()
   "pending","failed"->{
    if(attempted)throw (failure?:ApiFailure(409,"UPLOAD_NOT_ARCHIVED","文件尚未归档，素材仍保留，可重试。"))
    attempted=true
    try{put();return@withTimeoutOrNull true}catch(e:CancellationException){throw e}catch(e:Exception){
     if(e !is IOException&&(e !is ApiFailure||!(e.status in setOf(408,502,503,504)||e.code=="UPLOAD_IN_PROGRESS")))throw e
     failure=e;onWaiting();continue
    }
   }
   else->throw ApiFailure(409,"INVALID_UPLOAD_STATE","上传状态无效，尚未确认归档。")
  }
  delay(pollMillis)
 }
 @Suppress("UNREACHABLE_CODE") false
 }
 if(completed!=true)throw ApiFailure(408,"ARCHIVE_CONFIRM_TIMEOUT","暂未确认归档，素材仍保留。请稍后重试确认，不必重新选择文件。")
}
