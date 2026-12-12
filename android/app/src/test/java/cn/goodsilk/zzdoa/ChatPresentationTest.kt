package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
class ChatPresentationTest {
 @Test fun sourceVisibleVideoDurationDoesNotOverwriteTechnicalDuration(){
  assertEquals("3:06",chatVideoDisplayDuration(186478))
  assertEquals("3:07",chatVideoDisplayDuration(186478,"3:07"))
  assertEquals("3:06",chatVideoDisplayDuration(186478,"3:99"))
  assertEquals("3:06",chatVideoDisplayDuration(186478,"5:07"))
 }
 @Test fun videoDurationMatchesVerifiedWechatLabelsWithoutTruncatingMilliseconds(){
  assertEquals("2:35",chatVideoDuration(154533))
  assertEquals("2:25",chatVideoDuration(144600))
  assertEquals("3:27",chatVideoDuration(206600))
  assertEquals("2:41",chatVideoDuration(160647))
  assertEquals("2:32",chatVideoDuration(152167))
  assertEquals("1:00",chatVideoDuration(59999))
  assertEquals("1:00:00",chatVideoDuration(3599999))
  assertEquals("时长待读取",chatVideoDuration(0))
 }
 @Test fun sameMinuteUsesSourceOrderAfterDelayedEvidence(){data class Row(val id:String,val seq:Int,val source:Int);val rows=mergeChatRows(emptyList(),listOf(Row("second",1,2),Row("first",2,1)),{it.id},{it.seq},{1000L},{it.source});assertEquals(listOf("first","second"),rows.map{it.id})}
 @Test fun sourceChronologySurvivesLateImportAndDeduplicatesById(){data class Row(val id:String,val seq:Int,val at:Long);val rows=mergeChatRows(listOf(Row("oa",1,2000)),listOf(Row("wechat",2,1000),Row("oa",1,2000)),{it.id},{it.seq},{it.at});assertEquals(listOf("wechat","oa"),rows.map{it.id})}
 @Test fun longImportedHistoryReadsEachTimestampOnlyOnce(){
  val rows=(1..1200).toList().shuffled(kotlin.random.Random(7))
  var parses=0
  val sorted=mergeChatRows(rows,emptyList(),{it.toString()},{it},{parses++;it.toLong()})
  assertEquals((1..1200).toList(),sorted)
  assertEquals("Extract sort keys once per message",rows.size,parses)
 }
 @Test fun imageDimensionsMatchFangdaAndNeverCrop(){val wide=chatPreviewBounds(800,500,244f);assertEquals(176f,wide.width,.01f);assertEquals(110f,wide.height,.01f);val tall=chatPreviewBounds(500,1000,244f);assertEquals(92f,tall.width,.01f);assertEquals(184f,tall.height,.01f);assertEquals(140f,chatPreviewBounds(0,0,244f).width,.01f);assertEquals(90f,chatPreviewBounds(800,500,90f).width,.01f)}
 @Test fun receiptStatesAndFileLabels(){assertNull(chatReceipt(null,false));assertEquals("○",chatReceipt(0,false));assertEquals("✓",chatReceipt(1,false));assertEquals("2",chatReceipt(2,true));assertEquals("24.00MB",chatFileSize(24L*1048576));assertEquals("W",chatFileIconStyle("作业.docx").label);assertEquals("X",chatFileIconStyle("表格.xlsx").label);assertEquals("0:12",chatVideoDuration(12000))}
 @Test fun refreshReplacesExistingRowsWithoutDroppingOlderPages(){data class Row(val id:String,val seq:Int,val reads:Int);val merged=mergeChatRows(listOf(Row("old",1,0),Row("same",2,0)),listOf(Row("same",2,2),Row("new",3,0)),{it.id},{it.seq});assertEquals(listOf("old","same","new"),merged.map{it.id});assertEquals(2,merged[1].reads)}
}
