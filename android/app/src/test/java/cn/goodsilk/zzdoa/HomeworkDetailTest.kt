package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
class HomeworkDetailTest {
 private fun asset(id:String,name:String)=Asset(id,name,"image/jpeg",1,"","source_image","archived",null)
 private fun work(id:String?,name:String)=ProcessingItem(name,"OCR","done",null,"text",null,null,null,null,sourceAttachmentId=id)
 @Test fun stableIdWinsAndAmbiguousNamesDoNotFallback(){
  val a=asset("a","same.jpg");val b=asset("b","same.jpg");val p=work("b","same.jpg")
  assertEquals(p,HomeworkDetailPresentation.processing(b,listOf(a,b),listOf(p)))
  assertNull(HomeworkDetailPresentation.processing(a,listOf(a,b),listOf(p)))
  assertNull(HomeworkDetailPresentation.processing(a,listOf(a,b),listOf(work(null,"same.jpg"))))
 }
 @Test fun legacyNameMustBeUniqueAndUnbound(){val a=asset("a","one.jpg");val p=work(null,"one.jpg");assertEquals(p,HomeworkDetailPresentation.processing(a,listOf(a),listOf(p)));assertNull(HomeworkDetailPresentation.processing(a,listOf(a),listOf(work("other","one.jpg"))))}
 @Test fun missingAndInvalidTimesAreNotSeekable(){assertFalse(TranscriptSegment(-1,300,"bad").seekable);assertFalse(TranscriptSegment(400,300,"bad").seekable);assertTrue(TranscriptSegment(28000,56000,"actual").seekable)}
}
