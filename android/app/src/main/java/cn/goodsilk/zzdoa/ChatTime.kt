package cn.goodsilk.zzdoa
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
/** Chat presentation only; business deadline and audit timestamps retain their exact format. */
fun chatTime(raw:String?,now:Instant=Instant.now(),zone:ZoneId=Rules.zone):String=runCatching {
 val sent=Instant.parse(raw).atZone(zone)
 val days=ChronoUnit.DAYS.between(sent.toLocalDate(),now.atZone(zone).toLocalDate())
 val hm=sent.format(DateTimeFormatter.ofPattern("HH:mm",Locale.CHINA))
 when(days){
  0L->hm
  1L->"昨天 $hm"
  in 2L..6L->"星期${listOf("一","二","三","四","五","六","日")[sent.dayOfWeek.value-1]} $hm"
  else->sent.format(DateTimeFormatter.ofPattern("M月d日 HH:mm",Locale.CHINA))
 }
}.getOrDefault("待确认")
