package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
class ChatLinksTest {
 @Test fun mixedProseAndMarkdownKeepOnlyRealDistinctWebLinks(){assertEquals(listOf("https://example.com/a?q=1","https://mp.weixin.qq.com/s/abc"),chatLinks("看看 https://example.com/a?q=1。还有[文章](https://mp.weixin.qq.com/s/abc)，https://example.com/a?q=1。"));assertTrue(chatLinks("javascript:alert(1) https://name:secret@example.com/").isEmpty())}
 @Test fun rootURLNormalizesLikeServer(){assertEquals(listOf("https://example.com/"),chatLinks("https://EXAMPLE.com"));assertTrue(standaloneChatLink("https://example.com"))}
 @Test fun standaloneUrlHidesOnlyTheUrlBubble(){assertTrue(standaloneChatLink(" https://example.com/a\n"));assertFalse(standaloneChatLink("推荐阅读 https://example.com/a"));assertFalse(standaloneChatLink("https://example.com/a https://example.com/b"))}
}
