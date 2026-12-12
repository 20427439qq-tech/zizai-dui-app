package cn.goodsilk.zzdoa
import android.content.*
import android.graphics.Bitmap
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
class AlbumAcceptanceTest:InstrumentationTestCase(){
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun await(s:String):AccessibilityNodeInfo{repeat(150){nodes().firstOrNull{it.text?.toString()==s||it.contentDescription?.toString()==s}?.let{return it};SystemClock.sleep(100)};error("Missing $s")}
 private fun tap(s:String){var n:AccessibilityNodeInfo?=await(s);while(n!=null){if(n.isClickable&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();SystemClock.sleep(300);return};n=n.parent};error("Not clickable $s")}
 private fun proof(name:String){val folder=File(instrumentation.targetContext.getExternalFilesDir(null),"album-evidence").apply{mkdirs()};File(folder,"$name.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}}
 fun testArrowsThumbnailsAndLargeImage(){
  val c=instrumentation.targetContext;val api=ArchiveApi(c);val owner=Member("synthetic-album","99","合成队员",true)
  ArchiveApi::class.java.getDeclaredField("member").apply{isAccessible=true}.set(api,owner)
  val bytes=ByteArrayOutputStream().apply{val bmp=Bitmap.createBitmap(800,480,Bitmap.Config.ARGB_8888);bmp.eraseColor(android.graphics.Color.rgb(40,130,100));bmp.compress(Bitmap.CompressFormat.PNG,100,this);bmp.recycle()}.toByteArray()
  val sha=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
  val client=OkHttpClient.Builder().addInterceptor{chain->val req=chain.request();val body=if(req.url.host=="goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com")bytes.toResponseBody("image/png".toMediaType())else JSONObject().put("downloadUrl","https://goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com/synthetic-only/photo").put("byteSize",bytes.size).put("sha256",sha).put("contentType","image/png").toString().toResponseBody("application/json".toMediaType());Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body).build()}.build()
  for(field in listOf("client","bodies"))ArchiveApi::class.java.getDeclaredField(field).apply{isAccessible=true}.set(api,client)
  val rows=(1..3).map{n->JSONObject().put("photoId","00000000-0000-0000-0000-00000000000$n").put("originalName","合成照片$n.png").put("contentType","image/png").put("byteSize",bytes.size).put("sha256",sha).put("status","archived").put("hasPreview",true).put("canDelete",true).put("uploaderName","合成队员$n").put("photoDate","2026-11-21").put("uploadedAt","2026-11-21T01:00:00Z")}
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ActivityPhotoDetails(api,"00000000-0000-0000-0000-000000000099",rows[0],rows,onClose={},onRemoved={})}}}
  await("合成队员1上传 · 2026-11-21");await("下载原图");SystemClock.sleep(500);await("上一张照片").performAction(AccessibilityNodeInfo.ACTION_CLICK);await("1 / 3")
  tap("下一张照片");await("合成队员2上传 · 2026-11-21");tap("查看缩略图：合成照片3.png");await("3 / 3");await("下一张照片").performAction(AccessibilityNodeInfo.ACTION_CLICK);await("3 / 3");proof("third-photo-strip")
  tap("合成照片3.png");await("关闭大图");tap("上一张照片");await("2 / 3");tap("关闭大图");await("合成队员2上传 · 2026-11-21");val remove=await("移除照片");val bounds=android.graphics.Rect();remove.getBoundsInScreen(bounds);assertTrue(bounds.bottom<c.resources.displayMetrics.heightPixels);proof("second-photo-footer")
 }


 fun testUnsupportedHeicUsesCompatibleViewAndKeepsOriginalDownload(){checkCompatibleHeic()}
 fun testRealReportedHeicUsesCompatibleView(){checkCompatibleHeic(real=true)}
 fun testPreviewFailureDoesNotDisableOriginalDownload(){checkCompatibleHeic(failView=true)}
 private fun checkCompatibleHeic(real:Boolean=false,failView:Boolean=false){
  val c=instrumentation.targetContext;val api=ArchiveApi(c);val owner=Member("synthetic-album","99","合成队员",true);ArchiveApi::class.java.getDeclaredField("member").apply{isAccessible=true}.set(api,owner)
  val fixture=File(c.filesDir,"heic-real-fixture");val original=if(real)File(fixture,"original.heic").readBytes()else "synthetic HEIC that the Android system decoder cannot read".toByteArray();val jpeg=if(real)File(fixture,"view.jpg").readBytes()else ByteArrayOutputStream().apply{val b=Bitmap.createBitmap(1800,1200,Bitmap.Config.ARGB_8888);b.eraseColor(android.graphics.Color.rgb(60,130,190));b.compress(Bitmap.CompressFormat.JPEG,90,this);b.recycle()}.toByteArray()
  val thumb=if(real)File(fixture,"thumb.jpg").readBytes()else jpeg
  fun sha(b:ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
  val calls=java.util.concurrent.CopyOnWriteArrayList<String>()
  val client=OkHttpClient.Builder().addInterceptor{chain->val request=chain.request();val path=request.url.encodedPath;calls.add(path);val preview=path.endsWith("/view-ticket")||path.endsWith("/preview-ticket");val display=path.endsWith("/view-ticket");val data=if(display)jpeg else if(preview)thumb else original
   if(failView&&preview)return@addInterceptor Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(503).message("Synthetic preview unavailable").body(JSONObject().put("message","预览暂不可用").toString().toResponseBody("application/json".toMediaType())).build()
   val body=if(request.url.host=="goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com"){(if(path.endsWith("view"))jpeg else if(path.endsWith("thumb"))thumb else original).toResponseBody("application/octet-stream".toMediaType())}else JSONObject().put("downloadUrl","https://goodsilk-zzd-archive.oss-cn-hangzhou.aliyuncs.com/synthetic-only/"+if(display)"view"else if(preview)"thumb"else"original").put("byteSize",data.size).put("sha256",sha(data)).put("contentType",if(preview)"image/jpeg"else"image/heic").toString().toResponseBody("application/json".toMediaType());Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body).build()
  }.build();for(field in listOf("client","bodies"))ArchiveApi::class.java.getDeclaredField(field).apply{isAccessible=true}.set(api,client)
  val photo=JSONObject().put("photoId","00000000-0000-0000-0000-000000000088").put("originalName","synthetic.heic").put("contentType","image/heic").put("byteSize",original.size).put("sha256",sha(original)).put("status","archived").put("hasPreview",true).put("uploaderName","合成队员").put("photoDate","2026-11-21").put("uploadedAt","2026-11-21T01:00:00Z")
  activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ActivityPhotoDetails(api,"00000000-0000-0000-0000-000000000099",photo,onClose={},onRemoved={})}}}
  if(failView)await("这张照片暂时无法显示，可下载原图或重试")else await("兼容预览 · 下载仍为原图");val button=await("下载原图");assertTrue(button.isEnabled);assertTrue(calls.any{it.endsWith("view-ticket")});assertFalse(nodes().any{it.text?.toString()?.contains("getPixels")==true});proof(if(real)"real-reported-heic-compatible"else if(failView)"preview-failed-original-enabled"else "heic-compatible-large-image");if(!failView){tap("synthetic.heic");await("关闭大图");tap("关闭大图")}
  tap("下载原图");repeat(30){if(nodes().none{it.packageName?.toString()?.contains("documentsui")==true})SystemClock.sleep(100)};assertTrue("Original download must open the system save picker",nodes().any{it.packageName?.toString()?.contains("documentsui")==true});instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
  val originals=File(c.cacheDir,"verified-media").walkTopDown().filter{it.isFile&&it.extension=="heic"}.toList();assertTrue("Verified original bytes must remain downloadable",originals.any{it.readBytes().contentEquals(original)})
 }
 fun testTwentyPhotoSelectionAndTwentyFirstBlocked(){
  val c=instrumentation.targetContext;val owned=mutableListOf<android.net.Uri>();var chosen=emptyList<android.net.Uri>()
  mediaGalleryPermissions().forEach{instrumentation.uiAutomation.grantRuntimePermission(c.packageName,it)}
  try{
   for(n in 1..21){val values=ContentValues().apply{put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME,"ZZD-album20-%02d.jpg".format(n));put(android.provider.MediaStore.MediaColumns.MIME_TYPE,"image/jpeg");put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,"Pictures/ZZD-Album-Test");put(android.provider.MediaStore.MediaColumns.IS_PENDING,1)};val uri=c.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values)!!;owned.add(uri);c.contentResolver.openOutputStream(uri)!!.use{output->val bitmap=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);bitmap.eraseColor(android.graphics.Color.rgb(n*10,80,100));bitmap.compress(Bitmap.CompressFormat.JPEG,80,output);bitmap.recycle()};c.contentResolver.update(uri,ContentValues().apply{put(android.provider.MediaStore.MediaColumns.IS_PENDING,0)},null,null)}
   activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
   instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{MediaGallery(initialMime="image/*",maxSelection=20,confirmLabel="选择",photosOnly=true,originals=true,onDismiss={},onChosen={chosen=it})}}}
   for(n in 21 downTo 2){val name="选择素材：ZZD-album20-%02d.jpg".format(n);repeat(30){if(nodes().none{it.contentDescription?.toString()==name}){nodes().firstOrNull{it.isScrollable}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);SystemClock.sleep(100)}};tap(name)}
   await("选择 (20)");tap("选择素材：ZZD-album20-01.jpg");await("最多选择 20 份素材");proof("twenty-selected-limit");tap("选择 (20)");assertEquals(20,chosen.size);assertEquals(20,chosen.distinct().size)
  }finally{owned.forEach{c.contentResolver.delete(it,null,null)}}
 }
 override fun tearDown(){activity?.let{instrumentation.runOnMainSync{it.finish()}};super.tearDown()}
}
