package cn.goodsilk.zzdoa

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class ChatPreviewLoadingTest {
 @Test fun repairedPosterReloadsWhileOriginalAndAccountStayTheSame()=runBlocking {
  val clock=BroadcastFrameClock();val recomposer=Recomposer(coroutineContext+clock)
  val worker=launch(clock){recomposer.runRecomposeAndApplyChanges()}
  val composition=Composition(object:AbstractApplier<Unit>(Unit){
   override fun insertTopDown(index:Int,instance:Unit){};override fun insertBottomUp(index:Int,instance:Unit){}
   override fun remove(index:Int,count:Int){};override fun move(from:Int,to:Int,count:Int){};override fun onClear(){}
  },recomposer)
  var revision by mutableStateOf("old-thumbnail-hash");var shown:State<String?>?=null;var loads=0
  suspend fun settle(){repeat(12){Snapshot.sendApplyNotifications();yield();clock.sendFrame(System.nanoTime());yield()}}
  try{
   composition.setContent{shown=rememberChatPreview("same-original","same-original-hash","same-member",true,revision){loads++;revision}}
   settle();assertEquals("old-thumbnail-hash",shown!!.value);assertEquals(1,loads)
   revision="corrected-thumbnail-hash";settle()
   assertEquals("corrected-thumbnail-hash",shown!!.value);assertEquals(2,loads)
   settle();assertEquals(2,loads)
  }finally{composition.dispose();recomposer.close();worker.cancelAndJoin()}
 }
 @Test fun existingOpenChatLoadsLatePreviewWithoutReopening()=runBlocking {
  val clock=BroadcastFrameClock()
  val recomposer=Recomposer(coroutineContext+clock)
  val worker=launch(clock){recomposer.runRecomposeAndApplyChanges()}
  val composition=Composition(object:AbstractApplier<Unit>(Unit){
   override fun insertTopDown(index:Int,instance:Unit){}
   override fun insertBottomUp(index:Int,instance:Unit){}
   override fun remove(index:Int,count:Int){}
   override fun move(from:Int,to:Int,count:Int){}
   override fun onClear(){}
  },recomposer)
  var available by mutableStateOf(false)
  var displayed:State<String?>?=null
  var loads=0
  suspend fun settle(){repeat(12){Snapshot.sendApplyNotifications();yield();clock.sendFrame(System.nanoTime());yield()}}
  try{
   composition.setContent{displayed=rememberChatPreview("same-original","same-hash","same-member",available){loads++;"decoded-thumbnail"}}
   settle();assertNull(displayed!!.value);assertEquals(0,loads)
   available=true;settle()
   assertEquals("decoded-thumbnail",displayed!!.value);assertEquals(1,loads)
   available=false;settle();assertNull(displayed!!.value)
  }finally{composition.dispose();recomposer.close();worker.cancelAndJoin()}
 }
}
