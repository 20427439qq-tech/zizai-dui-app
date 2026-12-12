package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
class MediaPreparationTest {
 @Test fun outputPreservesPortraitLandscapeAndNeverUpscales(){assertEquals(720 to 1280,mediaOutputSize(1080,1920));assertEquals(1280 to 720,mediaOutputSize(3840,2160));assertEquals(480 to 640,mediaOutputSize(481,641));assertTrue(mediaOutputSize(201,399).let{it.first%2==0&&it.second%2==0})}
 @Test fun extensionCannotBypassVideoCompression(){assertEquals("video",localMediaKind(DraftFile("id","clip.MOV","application/octet-stream",1,"hash","path")));assertEquals("image",localMediaKind(DraftFile("id","photo.JPG","application/octet-stream",1,"hash","path")));assertEquals("file",localMediaKind(DraftFile("id","念经.m4a","audio/mp4",1,"hash","path")))}
 @Test fun nonWidescreenFitsServerVideoBounds(){assertEquals(960 to 720,mediaOutputSize(1920,1440));assertEquals(720 to 960,mediaOutputSize(1440,1920));assertEquals(720 to 720,mediaOutputSize(1080,1080))}
 @Test(expected=IllegalArgumentException::class)fun invalidDimensionsBlockUpload(){mediaOutputSize(0,1080)}
}
