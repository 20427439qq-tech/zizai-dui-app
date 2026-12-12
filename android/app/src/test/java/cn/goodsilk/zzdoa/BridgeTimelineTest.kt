package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
class BridgeTimelineTest {
 private val now=Instant.parse("2026-10-27T10:00:00Z")
 @Test fun oneHeaderForSharedSourceSegment(){
  val a=ChatTimelineStamp("2026-10-27T17:17:00+08:00","zizai","oct27-label-1717")
  assertEquals("17:17",chatTimelineLabel(a,null,now));assertNull(chatTimelineLabel(a,a,now))
  assertEquals("17:33",chatTimelineLabel(a.copy(at="2026-10-27T17:33:00+08:00",segmentKey="oct27-label-1733"),a,now))
 }
 @Test fun relativeDatesAndSevenDayBoundary(){
  val cases=mapOf("2026-10-27T09:00:00+08:00" to "09:00","2026-10-26T09:00:00+08:00" to "昨天 09:00","2026-10-25T09:00:00+08:00" to "星期日 09:00","2026-10-21T09:00:00+08:00" to "星期三 09:00","2026-10-20T09:00:00+08:00" to "10月20日 09:00")
  cases.forEach{(at,label)->assertEquals(label,chatTimelineLabel(ChatTimelineStamp(at),null,now))}
 }
 @Test fun normalMessagesKeepFiveMinuteRuleAndMidnightDate(){
  val a=ChatTimelineStamp("2026-10-27T17:17:00+08:00")
  assertNull(chatTimelineLabel(a.copy(at="2026-10-27T17:21:59+08:00"),a,now))
  assertEquals("17:22",chatTimelineLabel(a.copy(at="2026-10-27T17:22:00+08:00"),a,now))
  assertEquals("00:01",chatTimelineLabel(ChatTimelineStamp("2026-10-27T00:01:00+08:00"),ChatTimelineStamp("2026-10-26T23:59:00+08:00"),now))
 }
 @Test fun groupKeyAloneCannotMergeDifferentDaysOrSources(){
  val a=ChatTimelineStamp("2026-10-26T17:17:00+08:00","one","same")
  assertEquals("17:17",chatTimelineLabel(a.copy(at="2026-10-27T17:17:00+08:00"),a,now))
  assertEquals("昨天 17:17",chatTimelineLabel(a.copy(sourceGroup="two"),a,now))
 }
}
