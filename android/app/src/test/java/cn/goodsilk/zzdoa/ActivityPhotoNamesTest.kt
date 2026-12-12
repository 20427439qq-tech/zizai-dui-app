package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
class ActivityPhotoNamesTest {
 @Test fun noExtensionUsesProviderTypeAndKeepsName(){assertEquals("相机照片" to "image/jpeg",activityPhotoName("相机照片","image/jpeg"));assertEquals("活动照片" to "image/png",activityPhotoName(null,"image/png"))}
 @Test fun knownExtensionPreserved(){assertEquals("旅行.JPG" to "image/jpeg",activityPhotoName("旅行.JPG",null))}
 @Test fun videosKeepOriginalNamesAndUseAlbumMime(){
  assertEquals("活动.MOV" to "video/quicktime",activityPhotoName("活动.MOV",null))
  assertEquals("活动.mp4" to "video/mp4",activityPhotoName("活动.mp4","application/octet-stream"))
 }
 @Test fun misleadingExtensionNotAccepted(){try{activityPhotoName("文件.html","image/jpeg");fail()}catch(_:IllegalArgumentException){}}
}
