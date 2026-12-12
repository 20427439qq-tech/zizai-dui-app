package cn.goodsilk.zzdoa

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.Duration

/** Display state only; source evidence, ordering and assessment retain their original timestamps. */
data class ChatTimelineStamp(val at:String,val sourceGroup:String="",val segmentKey:String="")
fun chatTimelineLabel(current:ChatTimelineStamp,previous:ChatTimelineStamp?,now:Instant=Instant.now(),zone:ZoneId=Rules.zone):String? {
 val sent=runCatching{OffsetDateTime.parse(current.at).toInstant().atZone(zone)}.getOrNull()?:return "待确认"
 val before=previous?.let{runCatching{OffsetDateTime.parse(it.at).toInstant().atZone(zone)}.getOrNull()}
 if(current.segmentKey.isNotBlank()) {
  if(before!=null&&previous!=null&&current.sourceGroup==previous.sourceGroup&&current.segmentKey==previous.segmentKey&&sent.toLocalDate()==before.toLocalDate())return null
  // A different explicitly observed WeChat time label begins a source segment.
  return chatTime(current.at,now,zone)
 }
 if(before!=null&&sent.toLocalDate()==before.toLocalDate()) {
  val seconds=Duration.between(before,sent).seconds
  if(seconds in 0..299)return null
 }
 return chatTime(current.at,now,zone)
}
