package cn.goodsilk.zzdoa
import org.junit.Test
import org.junit.Assert.*
class ChatHomeworkProgressTest{
 @Test fun onlyArchivedSubmissionStatusesCount(){assertTrue(chatHomeworkComplete("on_time","submission"));assertTrue(chatHomeworkComplete("late","submission"));for(s in listOf(null,"missing","uploading","pending","needs_confirmation","failed"))assertFalse(chatHomeworkComplete(s,"submission"))}
 @Test fun statusWithoutSubmissionCannotComplete(){for(id in listOf(null,"","null"))assertFalse(chatHomeworkComplete("on_time",id))}
}
