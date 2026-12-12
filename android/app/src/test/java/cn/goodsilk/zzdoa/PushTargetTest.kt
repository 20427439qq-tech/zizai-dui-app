package cn.goodsilk.zzdoa

import org.junit.Assert.*
import org.junit.Test

class PushTargetTest {
 @Test fun exactIdsSurviveNotificationRouting(){val target=PushTarget.parse("member-13","group-01","message-22","notice-9");assertEquals("message-22",target?.messageId);assertEquals("member-13",target?.memberId)}
 @Test fun rejectsMissingAndInjectedTargets(){assertNull(PushTarget.parse(null,"g","m","n"));assertNull(PushTarget.parse("u","g","m;S.other=1","n"));assertNull(PushTarget.parse("u","https://foreign.example/","m","n"));assertNull(PushTarget.parse("u","g","m",""));assertNull(PushTarget.parse("u","g","m","n".repeat(101)))}
}
