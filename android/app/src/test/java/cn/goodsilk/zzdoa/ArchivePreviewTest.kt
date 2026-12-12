package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
class ArchivePreviewTest {
 private fun row(type:String,status:String,text:String?,engine:String?)=Assignment("a","m","合成","01","2026-10-20",type,"合成",null,null,true,1,processing=listOf(ProcessingItem(sourceName="合成",label="合成",status=status,errorCode=null,text=text,engine=engine,observedName=null,observedNumber=null,observedDate=null)))
 @Test fun filenameIsNotAnAudioTranscript(){assertEquals("暂无转写文字，可播放原录音",archivePreview(row("chant_audio","done","07+念经+20261020","filename-parser-v1")))}
 @Test fun actualRecognizedTextAndPendingState(){assertEquals("工作 计划",archivePreview(row("work_plan","done","工作\n 计划","ocr")));assertEquals("文字识别中…",archivePreview(row("work_plan","running",null,null)))}
}
