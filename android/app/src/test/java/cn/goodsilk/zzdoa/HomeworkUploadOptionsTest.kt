package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
class HomeworkUploadOptionsTest {
 @Test fun eachTaskExposesOnlyItsAcceptedSource(){
  assertEquals(listOf("拍照","照片上传"),homeworkUploadOptions("work_plan"))
  assertEquals(listOf("拍照","照片上传"),homeworkUploadOptions("scripture_copy"))
  assertEquals(listOf("照片上传"),homeworkUploadOptions("steps"))
  assertEquals(listOf("音频上传"),homeworkUploadOptions("chant_audio"))
  assertEquals(listOf("视频上传"),homeworkUploadOptions("video_diary"))
  for(t in listOf("written_assignment","company_philosophy"))assertEquals(listOf("文档上传"),homeworkUploadOptions(t))
  assertTrue(homeworkUploadOptions("work_summary").isEmpty())
 }
}
