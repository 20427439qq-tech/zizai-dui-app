package cn.goodsilk.zzdoa

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class WeRunDay(val date:String,val steps:Long?,val syncedAt:String?) {
 val stepsLabel:String get()=steps?.let { "$it 步" }?:"待同步"
 val reachedTarget:Boolean? get()=steps?.let { it>=10000 }
 val syncedLabel:String get()=syncedAt?.let { value -> runCatching {
  DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.of("Asia/Shanghai")).format(Instant.parse(value))
 }.getOrDefault("待核") }?:"尚未同步"
}
