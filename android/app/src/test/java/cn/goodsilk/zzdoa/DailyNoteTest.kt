package cn.goodsilk.zzdoa

import org.junit.Assert.*
import org.junit.Test

class DailyNoteTest {
 @Test fun snapshotIncludesEveryFieldAndRealIdentity() {
  val n=DailyNote(listOf(DailyPriority("核对库存","确认真实数量",true)),"完成两份核对","先核对再承诺","先联系仓库","待验证想法")
  val text=n.snapshotText("2026-11-20","合成甲","09")
  for(value in listOf("2026-11-20","合成甲","学号：09","核对库存","确认真实数量","完成两份核对","先核对再承诺","先联系仓库"))assertTrue(value,text.contains(value))
  assertFalse("随手记默认只存私人草稿",text.contains("待验证想法"))
  assertFalse(text.contains("PHOENIX"))
 }
 @Test fun blankCannotSubmitButMorningPlanDoesNotRequireEveningSummary() {
  assertFalse(DailyNote().hasSubmissionContent())
  assertFalse(DailyNote(priorities=listOf(DailyPriority("  ","",false))).hasSubmissionContent())
  assertFalse(DailyNote(nextStep="仅明天的计划").hasSubmissionContent())
  assertTrue(DailyNote(priorities=listOf(DailyPriority("核对库存","安排工作",false))).hasSubmissionContent())
  assertTrue(DailyNote(result="今天完成了库存核对").hasSubmissionContent())
 }
 @Test fun overlongContentIsRejectedRatherThanSilentlyTruncated() {
  assertNull(DailyNote(result="字".repeat(2000)).validationError())
  assertNotNull(DailyNote(result="字".repeat(2001)).validationError())
  assertNotNull(DailyNote(priorities=List(4){DailyPriority()}).validationError())
 }
}
