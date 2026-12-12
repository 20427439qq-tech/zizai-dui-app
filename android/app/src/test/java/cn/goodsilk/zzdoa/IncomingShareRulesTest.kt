package cn.goodsilk.zzdoa

import org.junit.Assert.*
import org.junit.Test

class IncomingShareRulesTest {
 @Test fun preservesChineseOfficeFileName() { assertEquals("07+易经 损卦 20261021.docx",IncomingShareRules.fileName("07+易经 损卦 20261021.docx")) }
 @Test fun removesPathsAndControlCharacters() { assertEquals("报告_2026.docx",IncomingShareRules.fileName("../../private/报告\n2026.docx"));assertEquals("文档.pdf",IncomingShareRules.fileName("C:\\temp\\文档.pdf")) }
 @Test fun rejectsEmptyAndOversizedShares() {
  for((count,text) in listOf(0 to " ",10 to "",1 to "文".repeat(4001))) {
   try { IncomingShareRules.validate(count,text);fail("Invalid share accepted") }catch(_:IllegalArgumentException){}
  }
 }
 @Test fun supportsSingleMultipleAndTextOnly() { IncomingShareRules.validate(1,"");IncomingShareRules.validate(9,"");IncomingShareRules.validate(0,"https://example.com");assertTrue(IncomingShareRules.fileName("x".repeat(220)).length<=180) }
}
