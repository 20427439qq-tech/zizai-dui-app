package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
class OaArticleLinksTest {
 @Test fun approvedArticleLinkBecomesBoundServerDestination(){assertEquals("/awards.html?id=2a8753bd-16be-41b0-bbc5-eef73ef36789",oaArticleTarget("https://zzd.goodsilk.cn/awards.html?id=2a8753bd-16be-41b0-bbc5-eef73ef36789"));assertEquals("/awards.html",oaArticleTarget("https://zzd.goodsilk.cn/awards.html"))}
 @Test fun foreignHostsCredentialsFragmentsAndArbitraryQueriesNeverGetOaIdentity(){for(raw in listOf("http://zzd.goodsilk.cn/awards.html","https://zzd.goodsilk.cn.evil.invalid/awards.html","https://name@zzd.goodsilk.cn/awards.html","https://zzd.goodsilk.cn:443/awards.html","https://zzd.goodsilk.cn/awards.html?next=https://evil.invalid","https://zzd.goodsilk.cn/awards.html#token=bad","https://zzd.goodsilk.cn/awards.html?id=bad"))assertNull(raw,oaArticleTarget(raw))}
}
