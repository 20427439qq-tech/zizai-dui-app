package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
class ResumablePartsTest {
 @Test fun resumedTransferSendsOnlyMissingPartsAndHandlesShortTail(){val p=ResumableParts(11,4,listOf(2,0));assertEquals(listOf(2,0),p.parts.map{it.index});assertEquals(8L,p.parts[0].offset);assertEquals(3,p.parts[0].bytes);assertEquals(4,p.parts[1].bytes)}
 @Test fun rejectsInvalidServerPartPlan(){for(missing in listOf(listOf(-1),listOf(3),listOf(1,1))){assertThrows(IllegalArgumentException::class.java){ResumableParts(11,4,missing)}}}
}
