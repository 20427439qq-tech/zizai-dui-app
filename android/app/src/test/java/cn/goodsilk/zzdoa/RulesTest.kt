package cn.goodsilk.zzdoa
import org.junit.Test
import org.junit.Assert.*
import java.time.*
class RulesTest {
 @Test fun shanghaiDayAcrossUtcBoundary(){assertEquals(LocalDate.parse("2026-10-15"),Rules.today(Clock.fixed(Instant.parse("2026-10-14T16:00:00Z"),ZoneOffset.UTC)))}
 @Test fun weeklySchedule(){assertEquals(6,Rules.scheduled(LocalDate.parse("2026-10-14")).size);assertEquals("written_assignment",Rules.scheduled(LocalDate.parse("2026-10-17")).last());assertEquals("company_philosophy",Rules.scheduled(LocalDate.parse("2026-10-18")).last());assertEquals(5,Rules.scheduled(LocalDate.parse("2026-10-15")).size)}
 @Test fun defaultThirtyNaturalDays(){assertEquals(LocalDate.parse("2026-09-16") to LocalDate.parse("2026-10-15"),Rules.range("30",LocalDate.parse("2026-10-15")))}
 @Test fun yearIsCalendarYear(){assertEquals(LocalDate.parse("2026-01-01"),Rules.range("year",LocalDate.parse("2026-10-15")).first)}
 @Test fun invalidDatesNeverSilentlyBecomeZero(){assertFalse(Rules.validRange("2026-02-30","2026-03-01"));assertFalse(Rules.validRange("2026-10-16","2026-10-15"));assertTrue(Rules.validRange("2026-10-15","2026-10-15"))}
}
