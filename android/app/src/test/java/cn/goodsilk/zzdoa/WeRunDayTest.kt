package cn.goodsilk.zzdoa

import org.junit.Assert.*
import org.junit.Test

class WeRunDayTest {
 @Test fun missingReadingNeverBecomesZeroOrNotReached() {
  val day=WeRunDay("2026-10-16",null,null)
  assertEquals("待同步",day.stepsLabel)
  assertNull(day.reachedTarget)
 }
 @Test fun actualZeroAndTenThousandAreDistinctFromMissing() {
  assertEquals("0 步",WeRunDay("2026-10-16",0,null).stepsLabel)
  assertEquals(false,WeRunDay("2026-10-16",0,null).reachedTarget)
  assertEquals(true,WeRunDay("2026-10-16",10000,null).reachedTarget)
  assertEquals(false,WeRunDay("2026-10-16",9999,null).reachedTarget)
 }
 @Test fun timestampsUseBeijingAndInvalidTimeStaysUnverified() {
  assertEquals("2026-10-16 00:01:00",WeRunDay("2026-10-16",1,"2026-10-15T16:01:00Z").syncedLabel)
  assertEquals("待核",WeRunDay("2026-10-16",1,"not-a-time").syncedLabel)
 }
}
