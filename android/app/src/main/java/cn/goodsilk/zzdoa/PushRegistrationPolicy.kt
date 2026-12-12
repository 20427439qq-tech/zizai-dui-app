package cn.goodsilk.zzdoa

/** A first token must register; it cannot be discarded just because no binding exists yet. */
internal fun pushSyncNeedsRegistration(wanted:Boolean,allowed:Boolean,binding:String)=wanted&&allowed&&binding.isBlank()
internal fun retryPushRegistration(attempt:Int)=attempt<6

/** Cached/callback tokens remain usable even when the HMS request cannot run in the background. */
internal suspend fun pushRegistrationToken(cached:()->String,request:suspend()->String):String {
 val current=cached();if(current.isNotBlank())return current
 return request().ifBlank{cached()}
}
internal suspend fun completePushRegistration(cached:()->String,request:suspend()->String,eligible:()->Boolean,register:suspend(String)->Unit):Boolean {
 if(!eligible())return false
 val token=pushRegistrationToken(cached,request)
 if(token.isBlank()||!eligible())return false
 register(token)
 return true
}
internal fun pushRegistrationFailure(stage:String,code:String):String {
 val safe=code.takeIf{it.matches(Regex("[A-Z0-9_-]{1,60}"))}?:"UNKNOWN"
 return "$stage 未完成（$safe），点击重试登记；系统允许通知不代表已接通推送"
}
