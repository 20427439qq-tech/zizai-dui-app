package cn.goodsilk.zzdoa
import org.junit.Test
import org.junit.Assert.*
class FinanceTest {
 @Test fun acceptsOnlyExactPositiveCents(){assertEquals(1L,financeCents("0.01"));assertEquals(100020L,financeCents("1000.20"));for(s in listOf("0","-1","1.001","1.000","NaN","1000000.01",""))assertNull(s,financeCents(s))}
}
class FinanceFeedbackTest {
 @org.junit.Test fun approvalLocksBothChoicesUntilRequestFinishes(){val state=FinanceActionState();org.junit.Assert.assertTrue(state.begin());org.junit.Assert.assertTrue(state.submitting);org.junit.Assert.assertFalse(state.begin());state.finish();org.junit.Assert.assertFalse(state.submitting);org.junit.Assert.assertTrue(state.begin())}
}
