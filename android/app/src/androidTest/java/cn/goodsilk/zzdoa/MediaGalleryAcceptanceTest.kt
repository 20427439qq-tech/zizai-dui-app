package cn.goodsilk.zzdoa

import android.content.*
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Synthetic media and test identities only. Captures measured codec progress and HTTPS/OSS receipts. */
class MediaGalleryAcceptanceTest:InstrumentationTestCase(){
 private val c get()=instrumentation.targetContext
 private var activity:MainActivity?=null
 private val owned=mutableListOf<Uri>()
 private fun all(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::all).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::all).orEmpty().filter{it.isVisibleToUser}}
 private fun find(s:String)=nodes().lastOrNull{it.text?.toString()==s||it.contentDescription?.toString()==s}
 private fun await(s:String):AccessibilityNodeInfo{repeat(100){find(s)?.let{return it};SystemClock.sleep(100)};proof("gallery-failed");fail("Missing control: $s");throw AssertionError()}
 private fun tap(s:String){var node:AccessibilityNodeInfo?=await(s);while(node!=null){if(node.isClickable&&node.performAction(AccessibilityNodeInfo.ACTION_CLICK)){instrumentation.waitForIdleSync();SystemClock.sleep(100);return};node=node.parent};fail("Not clickable: $s")}
 private fun report(name:String,o:JSONObject){File(c.getExternalFilesDir(null),"test-evidence/$name.json").apply{parentFile!!.mkdirs()}.writeText(o.toString(2))}
 private fun proof(name:String){instrumentation.waitForIdleSync();SystemClock.sleep(200);val root=File(c.getExternalFilesDir(null),"test-evidence").apply{mkdirs()};File(root,"$name-nodes.txt").writeText(nodes().joinToString("\n"){"${it.className}|${it.contentDescription}|${it.text}|${it.stateDescription}|${android.graphics.Rect().also{r->it.getBoundsInScreen(r)}}"});File(root,"$name.png").outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)}}
 private fun render(content:@Composable ()->Unit){if(activity==null)activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{content()}}};instrumentation.waitForIdleSync()}
 private fun sourceVideo():DraftFile {val src=File(c.getExternalFilesDir(null),"synthetic-portrait.mp4");assertTrue("Synthetic fixture required",src.length()>1000000);val out=File(c.cacheDir,"chat-outgoing/${UUID.randomUUID()}.mp4").apply{parentFile!!.mkdirs()};src.copyTo(out);return DraftFile(UUID.randomUUID().toString(),"合成验收视频.mp4","video/mp4",out.length(),runBlocking{fileSha256(out)},out.path)}
 private fun sourceImage():DraftFile{val out=File(c.cacheDir,"chat-outgoing/${UUID.randomUUID()}.png").apply{parentFile!!.mkdirs()};val bitmap=Bitmap.createBitmap(2800,2200,Bitmap.Config.ARGB_8888);val canvas=android.graphics.Canvas(bitmap);canvas.drawColor(Color.WHITE);val paint=android.graphics.Paint().apply{color=Color.BLACK;textSize=80f};canvas.drawText("Synthetic homework 2026",100f,160f,paint);out.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle();return DraftFile(UUID.randomUUID().toString(),"合成验收图片.png","image/png",out.length(),runBlocking{fileSha256(out)},out.path)}
 fun test01GalleryGridSelectionPreviewAndDuration(){
  mediaGalleryPermissions().forEach{instrumentation.uiAutomation.grantRuntimePermission(c.packageName,it)}
  val v=sourceVideo()
  for(i in 1..6){val isVideo=i==3;val media=ContentValues().apply{put(MediaStore.MediaColumns.DISPLAY_NAME,"ZZD-gallery-$i."+if(isVideo)"mp4"else "jpg");put(MediaStore.MediaColumns.MIME_TYPE,if(isVideo)"video/mp4"else "image/jpeg");if(isVideo)put(MediaStore.Video.VideoColumns.DURATION,12000);if(Build.VERSION.SDK_INT>=29){put(MediaStore.MediaColumns.RELATIVE_PATH,if(isVideo)"Movies/ZZD-Test"else "Pictures/ZZD-Test");put(MediaStore.MediaColumns.IS_PENDING,1)}}
   val uri=c.contentResolver.insert(if(isVideo)MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI,media)!!;owned.add(uri)
   c.contentResolver.openOutputStream(uri)!!.use{out->if(isVideo)File(v.path).inputStream().use{it.copyTo(out)}else{val bmp=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888);bmp.eraseColor(Color.rgb(20*i,30*i,20));bmp.compress(Bitmap.CompressFormat.JPEG,85,out);bmp.recycle()}}
   if(Build.VERSION.SDK_INT>=29)c.contentResolver.update(uri,ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)},null,null)
  }
  var chosen=emptyList<Uri>()
  render{MediaGallery(maxSelection=2,onDismiss={},onChosen={chosen=it})};await("选择素材：ZZD-gallery-1.jpg");await("0:12")
  val bounds=android.graphics.Rect();await("预览素材：ZZD-gallery-1.jpg").getBoundsInScreen(bounds);val width=c.resources.displayMetrics.widthPixels
  assertTrue("Four-column gallery",bounds.width() in (width/4-5)..(width/4+5));proof("gallery-grid")
  tap("选择素材：ZZD-gallery-1.jpg");tap("选择素材：ZZD-gallery-3.mp4");await("发送 (2)");val sendBounds=android.graphics.Rect();await("发送 (2)").getBoundsInScreen(sendBounds);assertTrue("Send control must be physically visible: $sendBounds",sendBounds.top>=0&&sendBounds.bottom<=activity!!.windowManager.currentWindowMetrics.bounds.height());proof("gallery-selected");tap("选择素材：ZZD-gallery-2.jpg");await("最多选择 2 份素材")
  tap("预览");await("1/2");proof("gallery-preview");tap("返回");tap("发送 (2)");assertEquals(2,chosen.size);assertEquals(owned[0],chosen[0]);assertEquals(owned[2],chosen[1]);report("gallery-selection",JSONObject().put("fourColumns",true).put("maxSelectionEnforced",true).put("durationVisible",true).put("selectionOrderPreserved",true))
  File(v.path).delete()
 }
 fun test02LocalCompressionMeasuredRingAndRetry(){
  val source=sourceVideo();val states=java.util.concurrent.CopyOnWriteArrayList<Float>();var transfer by mutableStateOf<MediaTransfer?>(MediaTransfer(source.id,TransferStage.Compressing))
  render{Box(Modifier.fillMaxSize()){PendingMediaCard(source,transfer)}}
  val result=runBlocking{val export=async{prepareLocalMedia(c,source){t->transfer=t;t.fraction?.let{states.add(it)}}};var captured=false;while(!export.isCompleted){if(!captured&&states.any{it in .05f.. .9f}){proof("video-compression-ring");captured=true};delay(150)};export.await()}
  assertTrue(File(source.path).isFile);assertTrue(result.bytes<source.bytes);assertEquals("video/mp4",result.mime);assertNotSame(source.path,result.path);assertTrue(states.any{it>0f&&it<1f});assertEquals(1f,states.last())
  val p=runBlocking{prepareChatPreview(result)}!!;assertTrue(p.width<=1280&&p.height<=1280);assertTrue(p.durationMillis in 11500..12500);p.thumbnail?.let{File(it.path).delete()}
  assertTrue("Percent is not rendered as text",nodes().none{it.text?.toString()?.contains('%')==true});val cached=runBlocking{prepareLocalMedia(c,source)};assertEquals(result.id,cached.id);assertEquals(result.sha256,cached.sha256)
  val changed=source.copy(bytes=source.bytes+1);var blocked=false;try{runBlocking{prepareLocalMedia(c,changed)}}catch(_:Exception){blocked=true};assertTrue("Changed input blocks transfer",blocked)
  val image=sourceImage();val photo=runBlocking{prepareLocalMedia(c,image)};val bounds=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true};android.graphics.BitmapFactory.decodeFile(photo.path,bounds);assertEquals("image/jpeg",photo.mime);assertEquals(2048,maxOf(bounds.outWidth,bounds.outHeight));assertTrue(File(image.path).isFile)
  report("local-compression",JSONObject().put("sourceBytes",source.bytes).put("compressedBytes",result.bytes).put("durationMillis",p.durationMillis).put("width",p.width).put("height",p.height).put("measuredFractions",JSONArray(states.distinct())).put("cachedIdStable",true).put("sourceMutationBlocked",true).put("visiblePercentText",false).put("imageMaxEdge",2048))
  removePreparedMedia(c,source);removePreparedMedia(c,image);File(source.path).delete();File(image.path).delete()
 }
 fun test03CancelledCompressionRetainsSource(){
  val source=sourceVideo()
  runBlocking{val started=CompletableDeferred<Unit>();val task=launch{prepareLocalMedia(c,source){if(it.fraction!=null&&it.fraction>0f)started.complete(Unit)}};withTimeout(60000){started.await()};task.cancelAndJoin();assertTrue(task.isCancelled)}
  assertTrue(File(source.path).isFile);val retry=runBlocking{prepareLocalMedia(c,source)};assertTrue(retry.bytes>0);report("compression-cancel",JSONObject().put("sourceRetained",true).put("retryCompleted",true));removePreparedMedia(c,source);File(source.path).delete()
 }
 fun test04LiveCompressedUploadDownloadAndMessage(){
  val configFile=File(c.getExternalFilesDir(null),"qa-gallery.json");val config=JSONObject(configFile.readText());configFile.delete();val api=ArchiveApi(c)
  runBlocking{
   val me=api.login(config.getString("name"),config.getString("password"));assertTrue(me.isTest);val caps=api.capabilities();val cid=config.getString("groupId");assertEquals(caps.assignmentGroupId,cid)
   val source=sourceVideo();val prepared=prepareLocalMedia(c,source);val stages=mutableListOf<String>();val assetId=api.uploadChatAttachment(cid,source){stages.add(it.stage.name)}
   assertTrue(stages.contains("Uploading"));assertTrue(stages.contains("Archiving"))
   val marker="技术测试·手机压缩圆环·"+System.currentTimeMillis();val sent=api.call("/social/conversations/$cid/messages","POST",requestData().put("text",marker).put("attachmentIds",JSONArray(listOf(assetId))))
   val row=jsonRows(api.call("/social/conversations/$cid/messages/${sent.getString("messageId")}/context").getJSONArray("items")).first{it.getString("messageId")==sent.getString("messageId")};val asset=row.getJSONArray("attachments").getJSONObject(0)
   assertEquals("archived",asset.getString("status"));assertEquals(prepared.sha256,asset.getString("sourceSha256"));assertEquals(prepared.bytes,asset.getLong("sourceByteSize"));assertTrue(asset.getLong("durationMillis")>11000)
   val downloaded=api.download(chatAsset(asset),{_,_->},true);assertEquals(asset.getString("sha256"),fileSha256(downloaded));assertEquals(asset.getLong("byteSize"),downloaded.length())
   report("live-compressed-oss",JSONObject().put("testIdentity",me.isTest).put("messageId",sent.getString("messageId")).put("attachmentId",assetId).put("originalBytes",source.bytes).put("transferredBytes",prepared.bytes).put("ossBytes",asset.getLong("byteSize")).put("compressedBytesWereUploaded",true).put("signedDownloadHashVerified",true).put("stages",JSONArray(stages.distinct())))
   render{ConversationDialog(api,me,cid,"技术测试群",false,caps){}};await(marker);proof("live-compressed-video")
   downloaded.delete();removePreparedMedia(c,source);File(source.path).delete()
  }
 }
 fun test05ChatGallerySendsWithRing(){
  mediaGalleryPermissions().forEach{instrumentation.uiAutomation.grantRuntimePermission(c.packageName,it)}
  val configFile=File(c.getExternalFilesDir(null),"qa-gallery.json");val config=JSONObject(configFile.readText());configFile.delete();val api=ArchiveApi(c)
  val me=runBlocking{api.login(config.getString("name"),config.getString("password"))};assertTrue(me.isTest);val caps=runBlocking{api.capabilities()};val cid=config.getString("groupId");assertEquals(caps.assignmentGroupId,cid)
  val source=sourceVideo();val name="ZZD-chat-gallery-"+System.currentTimeMillis()+".mp4"
  val uri=c.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,ContentValues().apply{put(MediaStore.MediaColumns.DISPLAY_NAME,name);put(MediaStore.MediaColumns.MIME_TYPE,"video/mp4");put(MediaStore.Video.VideoColumns.DURATION,12000);put(MediaStore.MediaColumns.RELATIVE_PATH,"Movies/ZZD-Test");put(MediaStore.MediaColumns.IS_PENDING,1)})!!;owned.add(uri)
  c.contentResolver.openOutputStream(uri)!!.use{out->File(source.path).inputStream().use{it.copyTo(out)}};c.contentResolver.update(uri,ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)},null,null)
  render{ConversationDialog(api,me,cid,"技术测试群",false,caps){}};await("更多功能");tap("更多功能");tap("视频");tap("选择素材：$name");tap("发送 (1)");await("待发送附件：$name");await("正在压缩")
  var durationFits=false
  repeat(60){if(!durationFits){val pending=find("待发送附件：$name");val duration=pending?.let(::all)?.firstOrNull{it.text?.toString()=="0:12"};val composer=find("语音输入");if(duration!=null&&composer!=null&&pending!=null){val a=android.graphics.Rect();val b=android.graphics.Rect();duration.getBoundsInScreen(a);composer.getBoundsInScreen(b);val pendingBounds=android.graphics.Rect();pending.getBoundsInScreen(pendingBounds);durationFits=a.bottom<=b.top&&a.top>0&&pendingBounds.height()>=183*c.resources.displayMetrics.density};if(!durationFits)SystemClock.sleep(50)}}
  proof("chat-outgoing-compression-ring");assertTrue("Pending video duration must remain above the composer",durationFits)
  assertTrue(nodes().none{it.text?.toString()?.contains('%')==true})
  var row:JSONObject?=null
  runBlocking{repeat(80){if(row==null){delay(500);row=jsonRows(api.call("/social/conversations/$cid/messages").getJSONArray("items")).firstOrNull{m->jsonRows(m.optJSONArray("attachments")).any{it.optString("originalName")==name}}}}}
  assertNotNull("Gallery send must archive and publish the video",row);await("查看附件：$name");await("0:12");proof("chat-gallery-sent")
  val asset=row!!.getJSONArray("attachments").getJSONObject(0);assertTrue(asset.getLong("sourceByteSize")<source.bytes)
  report("chat-gallery-send",JSONObject().put("messageId",row!!.getString("messageId")).put("gallerySendCompleted",true).put("pendingRingShown",true).put("durationVisible",true).put("sourceBytes",source.bytes).put("uploadedBytes",asset.getLong("sourceByteSize")))
  File(source.path).delete()
 }
 fun test06HomeworkGatewayUsesCompressedBytes(){
  val configFile=File(c.getExternalFilesDir(null),"qa-gallery.json");val config=JSONObject(configFile.readText());configFile.delete();val api=ArchiveApi(c)
  runBlocking{val me=api.login(config.getString("name"),config.getString("password"));assertTrue(me.isTest);val caps=api.capabilities();assertEquals(caps.assignmentGroupId,config.getString("groupId"))
   val source=sourceVideo();val prepared=prepareLocalMedia(c,source);val states=mutableListOf<String>();val draft=UploadDraft(UUID.randomUUID().toString(),me.id,Rules.today().toString(),"video_diary","技术测试·手机压缩作业",listOf(source))
   val id=api.gateway(caps){states.add(it.stage.name)}.submit(draft){_,_->};val attachment=api.call("/mobile/submissions/$id").getJSONArray("attachments").getJSONObject(0)
   assertEquals(prepared.sha256,attachment.getString("sourceSha256"));assertEquals(prepared.bytes,attachment.getLong("sourceByteSize"));assertEquals("archived",attachment.getString("status"))
   val sync=api.call("/mobile/submissions/$id/sync-group","POST",JSONObject());assertEquals("sent",sync.getString("status"))
   report("homework-compressed-oss",JSONObject().put("submissionId",id).put("sourceBytes",source.bytes).put("uploadedBytes",prepared.bytes).put("sourceHashVerified",true).put("groupSync",sync.getString("status")).put("stages",JSONArray(states.distinct())))
   removePreparedMedia(c,source);File(source.path).delete()
  }
 }
 fun test07DeniedPermissionKeepsSystemPicker(){
  render{MediaGallery(onDismiss={},onChosen={})}
  var denied=false
  repeat(60){if(!denied){val choice=nodes().firstOrNull{it.packageName?.toString()?.contains("permissioncontroller")==true&&it.text?.toString()?.uppercase() in setOf("DON’T ALLOW","DON'T ALLOW","不允许")};if(choice!=null){var node:AccessibilityNodeInfo?=choice;while(node!=null){if(node.isClickable&&node.performAction(AccessibilityNodeInfo.ACTION_CLICK)){denied=true;break};node=node.parent}}else SystemClock.sleep(100)}}
  await("系统选择");assertTrue("Permission denial must leave a working document-picker route",find("系统选择")!=null);proof("gallery-permission-fallback");tap("系统选择")
  repeat(50){if(instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()?.contains("documentsui")!=true)SystemClock.sleep(100)}
  assertTrue("Official system picker must open",instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()?.contains("documentsui")==true)
  report("gallery-permission-fallback",JSONObject().put("systemPickerOpened",true).put("denialHandled",denied))
 }
 fun test08LongVideoArchivesOnceAndRetryUsesStatus(){
  val configFile=File(c.getExternalFilesDir(null),"qa-gallery.json");val config=JSONObject(configFile.readText());configFile.delete();val api=ArchiveApi(c)
  runBlocking{val me=api.login(config.getString("name"),config.getString("password"));assertTrue(me.isTest);val caps=api.capabilities();val cid=config.getString("groupId");assertEquals(caps.assignmentGroupId,cid)
   val fixture=File(c.getExternalFilesDir(null),"synthetic-long90.mp4");assertTrue(fixture.length()>1000000)
   val local=File(c.cacheDir,"chat-outgoing/${UUID.randomUUID()}.mp4").apply{parentFile!!.mkdirs()};fixture.copyTo(local)
   val source=DraftFile(UUID.randomUUID().toString(),"技术测试·90秒视频.mp4","video/mp4",local.length(),fileSha256(local),local.path)
   try{
    val start=SystemClock.elapsedRealtime();val prepared=prepareLocalMedia(c,source);val encoded=SystemClock.elapsedRealtime();val states=mutableListOf<String>()
    File(prepared.path).copyTo(File(c.getExternalFilesDir(null),"native-prepared90.mp4"),overwrite=true)
    val aid=api.uploadChatAttachment(cid,source){states.add(it.stage.name)};val uploaded=SystemClock.elapsedRealtime();val a=api.call("/social/attachments/$aid/status")
    assertEquals("archived",a.getString("status"));assertEquals(prepared.sha256,a.getString("sourceSha256"));assertEquals(prepared.bytes,a.getLong("sourceByteSize"));assertTrue(a.getLong("durationMillis") in 89000..92000)
    assertEquals("h264-validated-copy",a.getJSONObject("compression").getString("method"))
    assertEquals(aid,api.uploadChatAttachment(cid,source));val confirmed=SystemClock.elapsedRealtime()
    val marker="技术测试·90秒归档与重试确认·"+System.currentTimeMillis();val sent=api.call("/social/conversations/$cid/messages","POST",requestData().put("text",marker).put("attachmentIds",JSONArray(listOf(aid))))
    val downloaded=api.download(chatAsset(a),{_,_->},true);assertEquals(a.getString("sha256"),fileSha256(downloaded));assertEquals(a.getLong("byteSize"),downloaded.length());downloaded.delete()
    report("long-video-upload",JSONObject().put("testIdentity",true).put("attachmentId",aid).put("messageId",sent.getString("messageId")).put("durationMillis",a.getLong("durationMillis")).put("sourceBytes",source.bytes).put("preparedBytes",prepared.bytes).put("ossBytes",a.getLong("byteSize")).put("compressionMethod",a.getJSONObject("compression").getString("method")).put("localCompressionMillis",encoded-start).put("uploadArchiveMillis",uploaded-encoded).put("retryConfirmMillis",confirmed-uploaded).put("sameAttachmentOnRetry",true).put("downloadHashVerified",true).put("stages",JSONArray(states.distinct())))
   }finally{removePreparedMedia(c,source);local.delete()}
  }
 }
 fun test09HighFrameRateDoesNotRequireServerReencoding(){
  val fixture=File(c.getExternalFilesDir(null),"synthetic-60fps.mp4");assertTrue(fixture.isFile)
  val source=DraftFile(UUID.randomUUID().toString(),"合成60fps.mp4","video/mp4",fixture.length(),runBlocking{fileSha256(fixture)},fixture.path)
  val prepared=runBlocking{prepareLocalMedia(c,source)}
  File(prepared.path).copyTo(File(c.getExternalFilesDir(null),"native-prepared60.mp4"),overwrite=true)
  val extractor=android.media.MediaExtractor();var frames=0;var audioBytes=0L
  try{extractor.setDataSource(prepared.path)
   for(i in 0 until extractor.trackCount){val format=extractor.getTrackFormat(i);extractor.selectTrack(i)
    if(format.getString(android.media.MediaFormat.KEY_MIME)!!.startsWith("video/")){while(extractor.sampleTime>=0){frames++;extractor.advance()}}
    else{while(extractor.sampleTime>=0){audioBytes+=extractor.sampleSize;extractor.advance()}};extractor.unselectTrack(i)
   }
  }finally{extractor.release()}
  report("high-frame-rate",JSONObject().put("frames",frames).put("audioBytes",audioBytes).put("preparedBytes",prepared.bytes).put("sourceBytes",source.bytes))
  assertTrue("6-second output must drop 60fps to at most 30fps; actual frames=$frames",frames<=183)
  assertTrue("Audio must meet the 160kbps server limit",audioBytes*8/6<=160000)
  val cfg=File(c.getExternalFilesDir(null),"qa-gallery.json");val conf=JSONObject(cfg.readText());cfg.delete();val api=ArchiveApi(c)
  runBlocking{val me=api.login(conf.getString("name"),conf.getString("password"));assertTrue(me.isTest)
   val aid=api.uploadChatAttachment(conf.getString("groupId"),source);val row=api.call("/social/attachments/$aid/status")
   assertEquals("archived",row.getString("status"));assertEquals("h264-validated-copy",row.getJSONObject("compression").getString("method"));assertEquals(aid,api.uploadChatAttachment(conf.getString("groupId"),source))
   report("high-frame-rate-archive",JSONObject().put("frames",frames).put("compressionMethod",row.getJSONObject("compression").getString("method")).put("sameAttachmentOnRetry",true))
  }
  removePreparedMedia(c,source)
 }
 fun test10HomeworkWaitingCanStopAndRetainsDraft(){
  val configFile=File(c.getExternalFilesDir(null),"qa-gallery.json");val config=JSONObject(configFile.readText());configFile.delete();val api=ArchiveApi(c)
  val me=runBlocking{api.login(config.getString("name"),config.getString("password"))};assertTrue(me.isTest)
  val caps=runBlocking{api.capabilities()};val date=Rules.today().toString();val store=DraftStore(c)
  store.forTask(me.id,date,"video_diary")?.let(store::discard)
  val fixture=File(c.getExternalFilesDir(null),"synthetic-long90.mp4")
  val capture=File(c.cacheDir,"chat-outgoing/cancel-test.mp4").apply{parentFile!!.mkdirs()};fixture.copyTo(capture,overwrite=true)
  val uri=androidx.core.content.FileProvider.getUriForFile(c,c.packageName+".files",capture)
  val saved=store.attach(me.id,date,"video_diary",uri)
  var submitted=false
  render{QuickHomeworkSubmit(api,me,date,"video_diary",false,caps,{}, {},{submitted=true})}
  tap("提交");tap("停止等待")
  await("提交");proof("homework-wait-stopped")
  assertFalse("Stopping must not claim a successful submission",submitted)
  val retained=store.forTask(me.id,date,"video_diary")!!;assertEquals(saved.id,retained.id);assertEquals(1,retained.files.size);assertTrue(File(retained.files.first().path).isFile)
  report("homework-stop-wait",JSONObject().put("stopped",true).put("draftRetained",true).put("falseSuccess",submitted))
 }
 fun test11HomeworkVideoCompletesAfterStoppingAndRetrying(){
  val cfg=File(c.getExternalFilesDir(null),"qa-gallery.json");val conf=JSONObject(cfg.readText());cfg.delete();val api=ArchiveApi(c)
  val me=runBlocking{api.login(conf.getString("name"),conf.getString("password"))};assertTrue(me.isTest)
  val caps=runBlocking{api.capabilities()};val date=Rules.today().toString();val store=DraftStore(c)
  assertNotNull("Stopped draft must still exist",store.forTask(me.id,date,"video_diary"))
  var submitted by mutableStateOf<String?>(null)
  render{if(submitted==null)QuickHomeworkSubmit(api,me,date,"video_diary",false,caps,{}, {},{submitted=it})else Text("提交成功")}
  tap("提交");await("停止等待");proof("homework-upload-ring")
  repeat(240){if(submitted==null)SystemClock.sleep(500)}
  assertNotNull("Submission must terminate with a verified server archive",submitted);await("提交成功")
  val saved=store.forTask(me.id,date,"video_diary")!!;assertEquals(submitted,saved.archivedSubmissionId)
  val row=runBlocking{api.call("/mobile/submissions/${submitted}")};val attachment=row.getJSONArray("attachments").getJSONObject(0)
  assertEquals("archived",attachment.getString("status"));assertEquals("h264-validated-copy",attachment.getJSONObject("compression").getString("method"))
  report("homework-retry-success",JSONObject().put("submissionId",submitted).put("status",attachment.getString("status")).put("compressionMethod",attachment.getJSONObject("compression").getString("method")));store.discard(saved)
 }
 override fun tearDown(){owned.forEach{runCatching{c.contentResolver.delete(it,null,null)}};activity?.let{a->instrumentation.runOnMainSync{a.finish()}};ArchiveApi(c).clearSession();super.tearDown()}
}
