package cn.goodsilk.zzdoa

/** IDs only. Every target must still pass the authenticated context API before any content is shown. */
data class PushTarget(val memberId:String,val conversationId:String,val messageId:String,val noticeId:String) {
 companion object {
  const val ACTION="cn.goodsilk.zzdoa.OPEN_MENTION"
  fun parse(member:String?,conversation:String?,message:String?,notice:String?):PushTarget? {
   val values=listOf(member,conversation,message,notice)
   if(values.any{it==null||!it.matches(Regex("[A-Za-z0-9-]{1,100}"))})return null
   return PushTarget(member!!,conversation!!,message!!,notice!!)
  }
 }
}
