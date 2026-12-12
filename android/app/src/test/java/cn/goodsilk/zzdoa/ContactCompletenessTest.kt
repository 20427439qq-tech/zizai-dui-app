package cn.goodsilk.zzdoa
import org.junit.Test
import org.junit.Assert.*
class ContactCompletenessTest {
 @Test fun missingEitherFieldRequiresReminder(){assertTrue(contactMissing(null,"街道"));assertTrue(contactMissing("12345",null));assertTrue(contactMissing("  ","街道"));assertTrue(contactMissing("12345","  "));assertFalse(contactMissing("+86 10000000000","街道2号"))}
}
