package cn.goodsilk.zzdoa
import org.junit.Test
import org.junit.Assert.*
class UpdatePolicyTest {
 @Test fun updateRequiresStrictlyHigherCode(){assertTrue(UpdatePolicy.isNewer(5,4));assertFalse(UpdatePolicy.isNewer(4,4));assertFalse(UpdatePolicy.isNewer(3,4))}
 @Test fun alteredOrTruncatedPackageIsRejected(){val bytes="release-apk".toByteArray();val hash=UpdatePolicy.digest(bytes);assertTrue(UpdatePolicy.matches(bytes.size.toLong(),hash,bytes.size.toLong(),hash));assertFalse(UpdatePolicy.matches(bytes.size.toLong()-1,hash,bytes.size.toLong(),hash));assertFalse(UpdatePolicy.matches(bytes.size.toLong(),"0".repeat(64),bytes.size.toLong(),hash))}
 @Test fun onlyPinnedHttpsReleaseUrlAllowed(){assertTrue(UpdatePolicy.validUrl("https://zzd.goodsilk.cn/api/v1/app/releases/5/apk",5));assertFalse(UpdatePolicy.validUrl("http://zzd.goodsilk.cn/api/v1/app/releases/5/apk",5));assertFalse(UpdatePolicy.validUrl("https://evil.example/api/v1/app/releases/5/apk",5));assertFalse(UpdatePolicy.validUrl("https://zzd.goodsilk.cn/api/v1/app/releases/4/apk",5));assertFalse(UpdatePolicy.validUrl("https://zzd.goodsilk.cn/api/v1/app/releases/5/apk?redirect=1",5))}
}
