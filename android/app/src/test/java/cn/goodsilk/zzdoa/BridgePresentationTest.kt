package cn.goodsilk.zzdoa

import org.junit.Assert.*
import org.junit.Test

class BridgePresentationTest {
 @Test fun sharedVisibleLabelIsMarkedAsSegmentWithoutInventingTime(){assertEquals("微信原时间 2026-10-26 22:00（聊天段时间）",bridgeSourceTimeLabel("昨天 22:00","segment","2026-10-26T22:00:00+08:00"));assertEquals("22:00（聊天段时间）",bridgeSearchTimeLabel("22:00","segment"))}
 @Test fun numberedSourceAvatarsRemainDistinct(){assertEquals("05",bridgeAvatarLabel("05+合成甲财务委员",true));assertEquals("06",bridgeAvatarLabel("06+合成乙学习委员",true));assertEquals("自",bridgeAvatarLabel("自在账房 · AI",false))}
 @Test fun sourceFilenameCardIsNotDuplicatedButRealCaptionsRemain(){assertEquals("",bridgeCaption(true,"03+作业20261028.docx",listOf("03+作业20261028.docx")));assertEquals("说明",bridgeCaption(true,"说明",listOf("资料.pdf")));assertEquals("资料.pdf",bridgeCaption(false,"资料.pdf",listOf("资料.pdf")))}
 @Test fun sameMinuteLateImportUsesSourceOrder(){data class Row(val id:String,val seq:Int,val at:Long,val source:Int);val rows=mergeChatRows(emptyList(),listOf(Row("later-import",9,1000,1),Row("first-import",2,1000,2),Row("night",3,2000,3)),{it.id},{it.seq},{it.at},{it.source});assertEquals(listOf("later-import","first-import","night"),rows.map{it.id})}
 @Test fun sourceMinutesDoNotInventSeconds(){assertEquals("微信原时间 10:04（分钟精度）",bridgeSourceTimeLabel("10:04","minute"));assertEquals("微信原时间 10:04:12",bridgeSourceTimeLabel("10:04:12","second"))}
 @Test fun sourceDateSurvivesMidnightAndSearchNeverAddsSeconds(){assertEquals("微信原时间 2026-10-26 10:04（分钟精度）",bridgeSourceTimeLabel("10:04","minute","2026-10-26T10:04:00+08:00"));assertEquals("2026-10-27 00:04（分钟精度）",bridgeSearchTimeLabel("00:04","minute","2026-10-26T16:04:00Z"))}
 @Test fun relativeSourceLabelsKeepTheirVerifiedDateAfterLaterReads(){assertEquals("微信原时间 2026-10-26 18:05（分钟精度）",bridgeSourceTimeLabel("昨天 18:05","minute","2026-10-26T18:05:00+08:00"));assertEquals("2026-10-26 19:24（分钟精度）",bridgeSearchTimeLabel("昨天19:24","minute","2026-10-26T11:24:00Z"));assertEquals("2026-10-27 00:04:12",bridgeSearchTimeLabel("今天 00:04:12","second","2026-10-26T16:04:12Z"))}
 @Test fun relativeDateWithoutEvidenceStaysPending(){assertEquals("昨天 18:05（日期待核）（分钟精度）",bridgeSearchTimeLabel("昨天 18:05","minute"));assertEquals("昨天 18:05（日期待核）（分钟精度）",bridgeSearchTimeLabel("昨天 18:05","minute","invalid"));assertEquals("2026-10-26 18:05（分钟精度）",bridgeSearchTimeLabel("2026-10-26 18:05","minute","2026-10-26T18:05:00+08:00"))}
}
