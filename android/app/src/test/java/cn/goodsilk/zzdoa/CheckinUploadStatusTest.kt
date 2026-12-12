package cn.goodsilk.zzdoa

import org.junit.Assert.assertEquals
import org.junit.Test

class CheckinUploadStatusTest {
    @Test fun verificationSeparatesUploadedFromQualified() {
        assertEquals("✓", checkinVerdict("passed", "10000步").symbol)
        assertEquals(true, checkinVerdict("passed", "10000步").qualified)
        assertEquals("✕", checkinVerdict("failed", "日期错误").symbol)
        assertEquals("日期错误", checkinVerdict("failed", "日期错误").label)
        assertEquals(false, checkinVerdict("processing", null).qualified)
        assertEquals("正在解析并核验", checkinVerdict("processing", null).label)
        assertEquals("查看", checkinAction("invalid", "uploaded-id"))
        assertEquals("查看", checkinAction("pending", "uploaded-id"))
    }
    @Test fun uploadProgressChangesTheMissingTaskLabel() {
        assertEquals("草稿·未提交", checkinStatusLabel("missing", true, null))
        assertEquals("上传中", checkinStatusLabel("missing", true, HomeworkUploadPhase.Uploading))
        assertEquals("已上传、待归档", checkinStatusLabel("missing", true, HomeworkUploadPhase.AwaitingArchive))
        assertEquals("上传失败", checkinStatusLabel("missing", true, HomeworkUploadPhase.Failed))
        assertEquals("待提交", checkinStatusLabel("missing", false, null))
    }

    @Test fun confirmedServerStatusTakesPrecedenceOverAnOldLocalJob() {
        assertEquals("已提交 · 另有草稿", checkinStatusLabel("on_time", true, HomeworkUploadPhase.Failed))
        assertEquals("迟交 · 乐捐保留", checkinStatusLabel("late", true, HomeworkUploadPhase.Uploading))
        assertEquals("微信作业已归档 · 等待考核核对", checkinStatusLabel("pending", false, null))
    }
}
