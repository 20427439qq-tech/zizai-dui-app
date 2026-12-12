package cn.goodsilk.zzdoa

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.resume

/** Cancellation must close the socket even while waiting for headers or the response body. */
internal suspend fun <T> Call.awaitResult(read:(Response)->T):T=suspendCancellableCoroutine { continuation ->
 continuation.invokeOnCancellation { cancel() }
 enqueue(object:Callback {
  override fun onFailure(call:Call,e:IOException){if(continuation.isActive)continuation.resumeWithException(e)}
  override fun onResponse(call:Call,response:Response){
   try{val value=response.use(read);if(continuation.isActive)continuation.resume(value)}
   catch(e:Exception){if(continuation.isActive)continuation.resumeWithException(e)}
  }
 })
}
