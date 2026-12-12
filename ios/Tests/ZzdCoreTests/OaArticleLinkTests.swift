import XCTest
@testable import ZzdCore
final class OaArticleLinkTests:XCTestCase {
 func testApprovedTargetAndHandoff(){XCTAssertEqual(OaArticleLink.target(URL(string:"https://zzd.goodsilk.cn/awards.html?id=2a8753bd-16be-41b0-bbc5-eef73ef36789")!),"/awards.html?id=2a8753bd-16be-41b0-bbc5-eef73ef36789");XCTAssertNotNil(OaArticleLink.handoff("https://zzd.goodsilk.cn/open-from-oa#ticket=synthetic"))}
 func testForeignDestinationsNeverGetIdentity(){for raw in ["http://zzd.goodsilk.cn/awards.html","https://zzd.goodsilk.cn.evil.invalid/awards.html","https://name@zzd.goodsilk.cn/awards.html","https://zzd.goodsilk.cn:443/awards.html","https://zzd.goodsilk.cn/awards.html?next=https://evil.invalid","https://zzd.goodsilk.cn/awards.html#ticket=bad"]{XCTAssertNil(OaArticleLink.target(URL(string:raw)!))};XCTAssertNil(OaArticleLink.handoff("https://evil.invalid/open-from-oa#ticket=bad"))}
}
