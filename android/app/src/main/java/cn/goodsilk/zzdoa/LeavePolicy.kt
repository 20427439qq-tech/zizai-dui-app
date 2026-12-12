package cn.goodsilk.zzdoa

import java.time.*

internal val leaveTypeNames=Rules.types+mapOf("weekly_sharing" to "分享会")
internal fun minimumLeaveStart(at:Instant):LocalDate {
 val time=at.atZone(Rules.zone)
 return time.toLocalDate().plusDays(if(time.toLocalTime()>=LocalTime.of(22,0))1 else 0)
}
internal fun sharingLeaveDeadline(from:String,to:String):Instant? {
 if(!Rules.validRange(from,to))return null
 var day=LocalDate.parse(from);val end=LocalDate.parse(to)
 while(day<=end){if(day.dayOfWeek==DayOfWeek.SUNDAY)return day.minusDays(1).atTime(22,0).atZone(Rules.zone).toInstant();day=day.plusDays(1)}
 return null
}
internal data class LeaveOption(val type:String,val enabled:Boolean)
internal fun leaveOptions(from:String,to:String,at:Instant):List<LeaveOption> {
 val first=runCatching{LocalDate.parse(from)}.getOrNull()?:return emptyList()
 val deadline=first.atTime(22,0).atZone(Rules.zone).toInstant()
 return leaveTypesForRange(from,to).map{type->LeaveOption(type,at<deadline&&(type!="weekly_sharing"||sharingLeaveDeadline(from,to)?.let{at<it}==true))}
}
