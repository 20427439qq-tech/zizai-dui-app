package cn.goodsilk.zzdoa
import org.junit.Test
import org.junit.Assert.*
class TravelPolicyTest {
 private fun leg(a:String,b:String,z:String="Asia/Tokyo")=TravelLegRule(a,b,"JP",z)
 @Test fun twoCountryTripMustBeCompleteAndOrdered(){assertTrue(validTravelRules(listOf(leg("2026-10-20","2026-10-21"),leg("2026-10-22","2026-10-23","America/New_York")),"2026-10-20"));assertFalse(validTravelRules(listOf(leg("2026-10-20","2026-10-21"),leg("2026-10-21","2026-10-23")),"2026-10-20"))}
 @Test fun missingZonePastDatesAndExcessiveDurationBlockSubmit(){assertFalse(validTravelRules(listOf(leg("2026-10-20","2026-10-20","")),"2026-10-20"));assertFalse(validTravelRules(listOf(leg("2026-10-19","2026-10-20")),"2026-10-20"));assertFalse(validTravelRules(listOf(leg("2026-10-20","2027-11-20")),"2026-10-20"));assertFalse(validTravelRules(emptyList(),"2026-10-20"))}
}
