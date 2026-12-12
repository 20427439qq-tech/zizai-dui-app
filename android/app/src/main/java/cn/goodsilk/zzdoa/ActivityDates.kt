package cn.goodsilk.zzdoa

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

fun activityDateRange(start:String,end:String)=start.replace('-','.')+"—"+end.replace('-','.')
fun activityDefaultDay(start:String,end:String,today:LocalDate=LocalDate.now(Rules.zone)):String = today.coerceIn(LocalDate.parse(start),LocalDate.parse(end)).toString()
fun activityPhotoDay(exif:String?,start:String,end:String,fallback:String):String {
 val date=runCatching{LocalDate.parse(exif.orEmpty().take(10),DateTimeFormatter.ofPattern("uuuu:MM:dd").withResolverStyle(ResolverStyle.STRICT)).toString()}.getOrNull()
 return date?.takeIf{it>=start&&it<=end}?:fallback.also{require(it>=start&&it<=end);LocalDate.parse(it)}
}
