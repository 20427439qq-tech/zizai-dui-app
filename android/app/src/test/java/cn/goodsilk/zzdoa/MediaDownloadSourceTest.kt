package cn.goodsilk.zzdoa
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test
class MediaDownloadSourceTest {
 @Test fun permitsExactLocalChantTicketsAndOssOnly() {
  val token="a".repeat(64)
  for(path in listOf("/api/v1","/app-review/api/v1"))assertTrue(trustedMediaDownload("https://zzd.goodsilk.cn$path/chant-recordings/content?token=$token".toHttpUrl()))
  assertTrue(trustedMediaDownload("https://goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com/a?signature=x".toHttpUrl()))
  for(raw in listOf("https://zzd.goodsilk.cn/api/v1/other?token=$token","https://zzd.goodsilk.cn/api/v1/chant-recordings/content?token=short","https://zzd.goodsilk.cn/api/v1/chant-recordings/content?token=$token&url=evil","https://user:secret@zzd.goodsilk.cn/api/v1/chant-recordings/content?token=$token","http://zzd.goodsilk.cn/api/v1/chant-recordings/content?token=$token","https://evil.example/api/v1/chant-recordings/content?token=$token"))assertFalse(raw,trustedMediaDownload(raw.toHttpUrl()))
 }
}
