package cn.goodsilk.zzdoa

import org.json.JSONObject
import java.time.Instant

data class AssistantProgressView(val text:String,val live:Boolean,val elapsedSeconds:Long)
fun assistantProgressView(item:JSONObject,serverTime:String,ageMillis:Long):AssistantProgressView{
 fun timestamp(value:String)=runCatching{Instant.parse(value).toEpochMilli()}.getOrDefault(0L)
 val age=ageMillis.coerceAtLeast(0);val now=timestamp(serverTime)+age;val stage=item.optString("stage")
 val stale=age>=12000 || (stage!="queued" && now-timestamp(item.optString("heartbeatAt"))>=15000) || (stage=="queued" && now-timestamp(item.optString("startedAt"))>=120000)
 val failed=stage=="failed";val live=item.optBoolean("live")&&!stale&&!failed
 return AssistantProgressView(if(failed)"处理未完成，请稍后重试" else if(!live)"连接暂未更新，请稍后查看" else item.optString("text"),live,((now-timestamp(item.optString("startedAt"))).coerceAtLeast(0)/1000))
}
