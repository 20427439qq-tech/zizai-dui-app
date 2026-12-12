import XCTest
@testable import ZzdCore
final class ChatLinksTests:XCTestCase {
 func testMixedProseAndMarkdownDoNotSwallowText(){XCTAssertEqual(chatLinks("看看 https://example.com/a?q=1。还有[文章](https://mp.weixin.qq.com/s/abc)，https://example.com/a?q=1。"),["https://example.com/a?q=1","https://mp.weixin.qq.com/s/abc"]);XCTAssertEqual(chatLinks("javascript:alert(1) https://name:secret@example.com/"),[])}
 func testRootURLNormalizesLikeServer(){XCTAssertEqual(chatLinks("https://EXAMPLE.com"),["https://example.com/"]);XCTAssertTrue(standaloneChatLink("https://example.com"))}
 func testOnlySingleUrlHidesItsTextBubble(){XCTAssertTrue(standaloneChatLink(" https://example.com/a\n"));XCTAssertFalse(standaloneChatLink("推荐阅读 https://example.com/a"));XCTAssertFalse(standaloneChatLink("https://example.com/a https://example.com/b"))}
}
