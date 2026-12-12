package cn.goodsilk.zzdoa

import android.content.Intent
import android.os.SystemClock
import android.test.InstrumentationTestCase
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/** Exercises polling with the real Android JSON implementation, without a server or account. */
class ChatRefreshAcceptanceTest:InstrumentationTestCase(){
 private fun row(id:String,seq:Int)=JSONObject().put("messageId",id).put("seq",seq)
  .put("senderName","测试成员").put("text",id).put("readCount",0)

 fun testUnchangedPollRetainsListAndChangedReceiptUpdatesOnlyItsRow(){
  val history=row("history",1);val latest=row("latest",2);val current=listOf(history,latest)
  val poll=JSONObject().put("items",JSONArray().put(JSONObject(latest.toString())))
  assertSame(current,reconcileChatRefresh(current,poll,false))
  poll.getJSONArray("items").getJSONObject(0).put("readCount",1)
  val next=reconcileChatRefresh(current,poll,false)
  assertSame(history,next[0]);assertEquals(1,next[1].getInt("readCount"));assertEquals(0,latest.getInt("readCount"))
 }

 fun testHiddenAndRecalledMessagesStayHiddenAndRecalledAcrossPolls(){
  val hidden=row("hidden",1);val recalled=row("recalled",2).put("attachments",JSONArray().put("image"))
  val poll=JSONObject().put("items",JSONArray().put(recalled)).put("hiddenMessageIds",JSONArray().put("hidden"))
   .put("recalledMessages",JSONArray().put(JSONObject().put("messageId","recalled").put("recalledAt","2026-11-13T07:00:00+08:00")))
  val next=reconcileChatRefresh(listOf(hidden,recalled),poll,false)
  assertEquals(listOf("recalled"),next.map{it.getString("messageId")})
  assertEquals(0,next.single().getJSONArray("attachments").length())
  assertSame(next,reconcileChatRefresh(next,poll,false))
  assertSame(next,reconcileChatRefresh(next,poll,true))
 }

 fun testPrependingHistoryKeepsVisibleMessageAndPixelOffset(){
  val context=instrumentation.targetContext
  val activity=instrumentation.startActivitySync(Intent(context,MainActivity::class.java)
   .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  try{
   val rows=mutableStateOf((51..100).toList())
   val list=LazyListState(2,19)
   instrumentation.runOnMainSync{activity.setContent{ZzdTheme{
    LazyColumn(Modifier.fillMaxSize(),state=list){items(rows.value,key={it}){n->
     Text("合成群聊 $n",Modifier.height((64+n%3*24).dp))
    }}
   }}}
   fun awaitIndex(index:Int){
    val deadline=SystemClock.uptimeMillis()+5000
    var actual=-1
    while(SystemClock.uptimeMillis()<deadline){
     instrumentation.runOnMainSync{if(list.layoutInfo.visibleItemsInfo.isNotEmpty())actual=list.firstVisibleItemIndex}
     if(actual==index)return
     SystemClock.sleep(25)
    }
    assertEquals(index,actual)
   }
   awaitIndex(2)
   instrumentation.runOnMainSync{rows.value=(1..50).toList()+rows.value}
   awaitIndex(52)
   var anchor:Any?=null
   var offset=-1
   instrumentation.runOnMainSync{
    anchor=list.layoutInfo.visibleItemsInfo.firstOrNull{it.index==52}?.key
    offset=list.firstVisibleItemScrollOffset
   }
   assertEquals(53,anchor)
   assertEquals(19,offset)
  }finally{instrumentation.runOnMainSync{activity.finish()}}
 }
}
