package cn.goodsilk.zzdoa

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class UploadConfirmationTest {
 @Test fun serverProcessingBeyondThirtySecondsDoesNotTimeout(){
  MockWebServer().use{server->server.enqueue(MockResponse().setHeadersDelay(31,TimeUnit.SECONDS).setBody("archived"));server.start()
   val ordinary=OkHttpClient.Builder().readTimeout(30,TimeUnit.SECONDS).build();val upload=mediaUploadClient(ordinary)
   assertEquals(900000,upload.readTimeoutMillis);assertEquals(120000,upload.writeTimeoutMillis);assertEquals(1800000,upload.callTimeoutMillis);assertFalse(upload.retryOnConnectionFailure)
   val start=System.nanoTime();upload.newCall(Request.Builder().url(server.url("/content")).build()).execute().use{assertEquals(200,it.code);assertEquals("archived",it.body!!.string())};assertTrue(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime()-start)>=30)
  }
 }
 @Test fun alreadyArchivedAndInFlightNeverUploadAgain()=runBlocking{
  var puts=0;confirmMediaUpload({"archived"},{puts++});assertEquals(0,puts)
  var reads=0;confirmMediaUpload({if(reads++<2)"uploading"else "archived"},{puts++},pollMillis=1);assertEquals(0,puts)
 }
 @Test fun disconnectedPutConfirmsExistingArchiveWithoutResending()=runBlocking{
  var reads=0;var puts=0;var waiting=0
  confirmMediaUpload({when(reads++){0->"pending";1->"uploading";else->"archived"}},{puts++;throw SocketTimeoutException("synthetic disconnect")},{waiting++},pollMillis=1)
  assertEquals(1,puts);assertTrue(waiting>0)
 }
 @Test fun authFailureDoesNotRetryOrClaimSuccess()=runBlocking{
  var puts=0
  try{confirmMediaUpload({throw ApiFailure(403,"ATTACHMENT_DENIED","denied")},{puts++});fail("must deny")}catch(e:ApiFailure){assertEquals(403,e.status)};assertEquals(0,puts)
 }
 @Test fun failedUploadDoesNotEnterAnAutomaticPutLoop()=runBlocking{
  var reads=0;var puts=0
  try{confirmMediaUpload({if(reads++==0)"pending"else "failed"},{puts++;throw IOException("synthetic failure")},pollMillis=1);fail("must fail")}catch(_:IOException){};assertEquals(1,puts)
 }
 @Test fun aSlowPutCannotRunPastTheConfirmationDeadline()=runBlocking{
  var writes=0;val start=System.nanoTime()
  try{confirmMediaUpload({"pending"},{writes++;delay(120)},timeoutMillis=20,pollMillis=1);fail("must expire even inside PUT")}
  catch(e:ApiFailure){assertEquals("ARCHIVE_CONFIRM_TIMEOUT",e.code)}
  assertEquals(1,writes);assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<100)
 }
 @Test fun stalledHeadersCanBeCancelledWithoutWaitingForSocketTimeout()=runBlocking{
  MockWebServer().use{server->server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.NO_RESPONSE));server.start()
   val call=mediaUploadClient(OkHttpClient()).newCall(Request.Builder().url(server.url("/content")).build())
   val task=async{call.awaitResult{it.body!!.string()}}
   withContext(Dispatchers.IO){assertNotNull(server.takeRequest(3,TimeUnit.SECONDS))}
   val start=System.nanoTime();task.cancelAndJoin()
   assertTrue(call.isCanceled());assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<1000)
  }
 }
 @Test fun stalledResponseBodyCannotOutliveArchiveDeadline()=runBlocking{
  MockWebServer().use{server->server.enqueue(MockResponse().setBody("archived").setBodyDelay(5,TimeUnit.SECONDS));server.start()
   val call=mediaUploadClient(OkHttpClient()).newCall(Request.Builder().url(server.url("/content")).build());var puts=0
   try{confirmMediaUpload({"pending"},{puts++;call.awaitResult{it.body!!.string()};Unit},timeoutMillis=50);fail("must expire")}
   catch(e:ApiFailure){assertEquals("ARCHIVE_CONFIRM_TIMEOUT",e.code)}
   assertTrue(call.isCanceled());assertEquals(1,puts)
  }
 }
 @Test fun confirmationHasABoundedDeadline()=runBlocking{
  try{confirmMediaUpload({"uploading"},{fail("must not resend")},timeoutMillis=15,pollMillis=1);fail("must expire")}catch(e:ApiFailure){assertEquals("ARCHIVE_CONFIRM_TIMEOUT",e.code)}
 }
}
