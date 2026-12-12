package cn.goodsilk.zzdoa

import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun bridgeAvatarLabel(name:String,imported:Boolean):String = if(imported)
    Regex("^([0-9]{1,8})(?=[+\\s])").find(name)?.groupValues?.get(1) ?: name.take(1)
    else name.take(1)

fun bridgeCaption(imported:Boolean,text:String,attachmentNames:List<String>):String =
    if(imported&&attachmentNames.size==1&&text==attachmentNames.single()) "" else text

fun bridgeSearchTimeLabel(raw:String,precision:String,sourceAt:String="",zone:String="Asia/Shanghai"):String {
    if(raw.isBlank())return "原时间待核"
    val relative=Regex("^(今天|昨天|前天|今日|昨日)\\s*.*$").matches(raw)
    val value=if(relative) {
        val original=runCatching{OffsetDateTime.parse(sourceAt).atZoneSameInstant(ZoneId.of(zone))}.getOrNull()
        if(original==null||precision !in listOf("minute","second","segment")) "$raw（日期待核）"
        else original.format(DateTimeFormatter.ofPattern(if(precision=="second")"yyyy-MM-dd HH:mm:ss"else "yyyy-MM-dd HH:mm"))
    }else if(sourceAt.isNotBlank()&&Regex("^[0-9]{1,2}:[0-9]{2}(:[0-9]{2})?$").matches(raw)) {
        val date=runCatching{OffsetDateTime.parse(sourceAt).atZoneSameInstant(ZoneId.of(zone)).toLocalDate().toString()}.getOrNull()
        if(date==null)"$raw（日期待核）"else "$date $raw"
    }else raw
    return value+when(precision){"minute"->"（分钟精度）";"segment"->"（聊天段时间）";else->""}
}

fun bridgeSourceTimeLabel(raw:String,precision:String,sourceAt:String="",zone:String="Asia/Shanghai"):String =
    if(raw.isBlank()) "微信原时间待核" else "微信原时间 "+bridgeSearchTimeLabel(raw,precision,sourceAt,zone)
