package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
class ChatInfoOrderTest{
 data class Entry(val no:String,val bot:Boolean=false)
 @Test fun numericNumbersBeatOwnerOrResponseOrderAndAiStayLast(){val rows=listOf(Entry("07"),Entry("BOT-MEMORY",true),Entry("13"),Entry("02"),Entry("01"),Entry("10"),Entry("BOT-FINANCE",true));assertEquals(listOf("01","02","07","10","13","BOT-MEMORY","BOT-FINANCE"),sortedChatInfoMembers(rows,{it.bot},{it.no}).map{it.no})}
 @Test fun missingOrTestNumbersAreNotTurnedIntoZero(){val rows=listOf(Entry("TEST"),Entry(""),Entry("12"),Entry("3"),Entry("AI",true));assertEquals(listOf("3","12","","TEST","AI"),sortedChatInfoMembers(rows,{it.bot},{it.no}).map{it.no})}
}
