package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
class ActivityDatesTest {
 @Test fun rangeIsCompactAndDoesNotUseLabels(){assertEquals("2026.10.23—2026.10.25",activityDateRange("2026-10-23","2026-10-25"))}
 @Test fun captureDateWinsOnlyWithinActivity(){assertEquals("2026-10-24",activityPhotoDay("2026:10:24 09:20:10","2026-10-23","2026-10-25","2026-10-23"));assertEquals("2026-10-23",activityPhotoDay("2025:10:24 09:20:10","2026-10-23","2026-10-25","2026-10-23"));assertEquals("2026-10-25",activityPhotoDay(null,"2026-10-23","2026-10-25","2026-10-25"))}
 @Test fun validCalendarDaysRequired(){assertEquals("2026-10-23",activityPhotoDay("2026:02:30 09:00:00","2026-10-23","2026-10-25","2026-10-23"));assertEquals("2026-10-25",activityDefaultDay("2026-10-23","2026-10-25",LocalDate.parse("2026-10-28")))}
}
