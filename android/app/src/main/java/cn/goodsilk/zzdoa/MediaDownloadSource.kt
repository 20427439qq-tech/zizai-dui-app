package cn.goodsilk.zzdoa
import okhttp3.HttpUrl
internal fun trustedMediaDownload(url:HttpUrl):Boolean {
 if(!url.isHttps||url.port!=443||url.username.isNotEmpty()||url.password.isNotEmpty()||url.fragment!=null)return false
 if(url.host=="goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com")return true
 return url.host=="zzd.goodsilk.cn"&&url.encodedPath in setOf("/api/v1/chant-recordings/content","/app-review/api/v1/chant-recordings/content")&&url.encodedQuery?.matches(Regex("token=[a-f0-9]{64}"))==true
}
