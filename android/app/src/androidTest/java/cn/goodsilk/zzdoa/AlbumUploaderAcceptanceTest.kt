package cn.goodsilk.zzdoa
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
class AlbumUploaderAcceptanceTest:InstrumentationTestCase(){
 private var activity:BridgePresentationFixtureActivity?=null
 private val aid="00000000-0000-0000-0000-000000000099"
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun await(s:String):AccessibilityNodeInfo{repeat(100){nodes().firstOrNull{it.text?.toString()==s||it.contentDescription?.toString()==s}?.let{return it};SystemClock.sleep(100)};error("Missing $s")}
 private fun tap(s:String){var n:AccessibilityNodeInfo?=await(s);while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){SystemClock.sleep(300);return};n=n.parent};error("Not clickable $s")}
 private fun setup():Triple<ArchiveApi,List<JSONObject>,CopyOnWriteArrayList<String>>{
  val c=instrumentation.targetContext;val api=ArchiveApi(c);ArchiveApi::class.java.getDeclaredField("member").apply{isAccessible=true}.set(api,Member("owner","99","合成测试",true))
  val bytes=ByteArrayOutputStream().apply{val b=Bitmap.createBitmap(240,160,Bitmap.Config.ARGB_8888);b.eraseColor(android.graphics.Color.rgb(45,125,85));b.compress(Bitmap.CompressFormat.PNG,100,this);b.recycle()}.toByteArray();val sha=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
  val rows=(1..4).map{n->JSONObject().put("photoId","00000000-0000-0000-0000-00000000000$n").put("originalName","合成$n.png").put("contentType","image/png").put("byteSize",bytes.size).put("sha256",sha).put("status","archived").put("hasPreview",n!=1).put("uploaderId",if(n<4)"person-a"else"person-b").put("uploaderName",if(n<4)"合成甲"else"合成乙").put("photoDate","2026-11-21").put("uploadedAt","2026-11-21T01:00:00Z")}
  val calls=CopyOnWriteArrayList<String>();var previewAttempts=0
  val client=OkHttpClient.Builder().addInterceptor{chain->val r=chain.request();val path=r.url.encodedPath;calls.add(path+"?"+r.url.encodedQuery.orEmpty());var status=200
   val body=if(r.url.host=="goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com")bytes.toResponseBody("image/png".toMediaType())else{
    val json=when{
     path.endsWith("/preview-ticket")&&++previewAttempts==1->{status=503;JSONObject().put("code","PHOTO_PROCESSOR_BUSY").put("message","合成繁忙")}
     path.endsWith("-ticket")->JSONObject().put("downloadUrl","https://goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com/synthetic-only/photo").put("byteSize",bytes.size).put("sha256",sha).put("contentType","image/png")
     path.endsWith("/photos")->{val user=r.url.queryParameter("uploaderId");val list=rows.filter{user==null||it.getString("uploaderId")==user};val more=r.url.queryParameter("before")!=null;JSONObject().put("items",JSONArray(if(user==null)list else if(more)list.drop(2)else list.take(2))).put("nextCursor",if(user!=null&&!more)"fixture-next"else JSONObject.NULL)}
     else->JSONObject().put("activityId",aid).put("title","合成个人相册").put("startDate","2026-11-20").put("endDate","2026-11-22").put("photoCount",4)
    };json.toString().toResponseBody("application/json".toMediaType())}
   Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(status).message("fixture").body(body).build()
  }.build();for(f in listOf("client","bodies"))ArchiveApi::class.java.getDeclaredField(f).apply{isAccessible=true}.set(api,client)
  activity=instrumentation.startActivitySync(Intent(c,BridgePresentationFixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as BridgePresentationFixtureActivity
  return Triple(api,rows,calls)
 }
 fun testStaleMissingFlagStillLoadsAndRetriesThumbnail(){val(api,rows,calls)=setup();instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ActivityPhotoThumbnail(api,aid,rows[0],Modifier.size(90.dp))}}};repeat(60){if(calls.count{it.contains("preview-ticket")}<2)SystemClock.sleep(100)};assertTrue("A stale hasPreview=false must not permanently hide a repaired thumbnail",calls.count{it.contains("preview-ticket")}>=2);assertFalse(nodes().any{it.text?.toString()=="暂无缩略图"})}
 fun testUploaderLabelOpensOnlyTheirPhotosAndPaginationRetainsUploader(){val(api,rows,calls)=setup();instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ActivityDetails(api,Member("owner","99","合成测试",true),aid,onClose={},onEdit={})}}};tap("只看合成甲上传的照片");await("1 / 2 · 可继续浏览");tap("下一张照片");await("2 / 2 · 可继续浏览");tap("下一张照片");await("3 / 3");assertTrue(calls.any{it.contains("uploaderId=person-a")&&it.contains("before=")});assertFalse(nodes().any{it.text?.toString()?.contains("合成乙上传")==true});val dir=File(instrumentation.targetContext.getExternalFilesDir(null),"album-uploader-evidence").apply{mkdirs()};File(dir,"personal-only.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}}
 override fun tearDown(){activity?.let{instrumentation.runOnMainSync{it.finish()}};super.tearDown()}
}
