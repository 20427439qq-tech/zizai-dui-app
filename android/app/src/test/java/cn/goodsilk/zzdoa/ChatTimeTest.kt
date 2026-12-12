package cn.goodsilk.zzdoa
import org.junit.Test
import org.junit.Assert.*
import java.time.*
class ChatTimeTest {
 private val now=Instant.parse("2026-10-20T03:07:59Z")
 @Test fun usesCalendarDaysAndMinutePrecision(){
  val cases=mapOf("2026-10-20T03:05:44Z" to "11:05","2026-10-19T03:35:11Z" to "昨天 11:35","2026-10-18T02:05:32Z" to "星期日 10:05","2026-10-14T02:05:32Z" to "星期三 10:05","2026-10-13T02:35:59Z" to "10月13日 10:35","2026-11-02T02:35:59Z" to "11月2日 10:35")
  cases.forEach{(input,want)->assertEquals(want,chatTime(input,now))}
  assertEquals("待确认",chatTime("bad",now));assertEquals("待确认",chatTime(null,now))
 }
 @Test fun midnightAndDaylightSavingUseDatesInsteadOfElapsedHours(){
  assertEquals("昨天 23:59",chatTime("2026-10-19T15:59:59Z",Instant.parse("2026-10-19T16:00:01Z")))
  assertEquals("昨天 12:00",chatTime("2026-10-31T16:00:00Z",Instant.parse("2026-11-01T17:00:00Z"),ZoneId.of("America/New_York")))
  assertEquals("11:05",chatTime("2026-10-20T03:05:44.123Z",now))
 }
}
