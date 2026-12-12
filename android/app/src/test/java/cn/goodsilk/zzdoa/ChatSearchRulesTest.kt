package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
class ChatSearchRulesTest{
 @Test fun directionalDragRevealsAndHidesOnlyAfterThreshold(){assertTrue(chatSearchVisibleAfterDrag(true,-3f,12f));assertFalse(chatSearchVisibleAfterDrag(true,-12f,12f));assertTrue(chatSearchVisibleAfterDrag(false,12f,12f));assertFalse(chatSearchVisibleAfterDrag(false,0f,12f))}
 @Test fun literalUnicodeAndRepeatedCaseInsensitiveMatches(){assertEquals(listOf(0..1,4..5),chatKeywordRanges("作业记录作业","作业"));assertEquals(listOf(0..2,4..6),chatKeywordRanges("DOC doc","doc"));assertEquals(listOf(1..2),chatKeywordRanges("x%_x","%_"));assertTrue(chatKeywordRanges("abc","").isEmpty());assertTrue(chatKeywordRanges("abc","未找到").isEmpty())}
}
