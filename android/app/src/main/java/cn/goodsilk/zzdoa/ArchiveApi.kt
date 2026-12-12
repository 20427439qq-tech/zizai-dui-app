package cn.goodsilk.zzdoa

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*
import java.io.*
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.TimeUnit

class ArchiveApi(val context:Context) {
 companion object { const val ORIGIN="https://zzd.goodsilk.cn" }
 private val sessions=SessionStore(context)
 private val client=OkHttpClient.Builder().cookieJar(sessions).connectTimeout(10,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS).callTimeout(40,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 private val bodies=OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS).callTimeout(15,TimeUnit.MINUTES).followRedirects(false).followSslRedirects(false).build()
 private val sessionRevision=java.util.concurrent.atomic.AtomicLong(0)
 private val passwordGate=MutableStateFlow(false)
 val passwordChangeRequired=passwordGate.asStateFlow()
 @Volatile private var csrf=""
 @Volatile var member:Member?=null; private set
 private fun array(a:JSONArray?)=(0 until (a?.length()?:0)).map{a!!.getJSONObject(it)}
 private fun nullable(o:JSONObject,key:String)=if(o.isNull(key))null else o.optString(key).takeIf{it.isNotBlank()}
 private fun assignment(o:JSONObject)=Assignment(o.getString("assignmentId"),o.getString("memberId"),o.optString("name","待确认"),o.optString("studentNo","待确认"),o.getString("assignmentDate"),o.getString("assignmentType"),o.getString("title"),nullable(o,"submittedAt"),nullable(o,"timeliness"),o.getBoolean("isTest"),o.getInt("attachmentCount"),array(o.optJSONArray("attachments")).map{Asset(it.getString("attachmentId"),it.getString("originalName"),it.getString("contentType"),it.getLong("byteSize"),it.getString("sha256"),it.getString("assetKind"),it.getString("status"),nullable(it,"uploadedAt"),sourceBytes=it.optLong("sourceByteSize",0),compressionStatus=it.optJSONObject("compression")?.optString("status").orEmpty())},array(o.optJSONObject("processing")?.optJSONArray("items")).map{p->val fields=p.optJSONObject("fields");ProcessingItem(p.optString("sourceName"),p.optString("label"),p.optString("status"),nullable(p,"errorCode"),nullable(p,"text"),nullable(p,"engine"),fields?.let{nullable(it,"observedName")},fields?.let{nullable(it,"observedStudentNo")},fields?.let{nullable(it,"observedDate")},nullable(p,"sourceAttachmentId"),nullable(p,"editedText"),nullable(p,"editionStatus"),p.optJSONArray("editionUncertain")?.let{notes->(0 until notes.length()).map{notes.getString(it)}}.orEmpty(),errorMessage=nullable(p,"errorMessage"),segments=array(p.optJSONArray("segments")).map{TranscriptSegment(it.optLong("startMillis",-1),it.optLong("endMillis",-1),it.optString("text"))}.filter{it.seekable},fields=fields)})
 suspend fun call(path:String,method:String="GET",data:JSONObject?=null):JSONObject=withContext(Dispatchers.IO) {
  val revision=sessionRevision.get()
  if(passwordGate.value&&!PasswordSecurity.allowedWhileRestricted(path))throw ApiFailure(403,"PASSWORD_CHANGE_REQUIRED","请先修改初始密码")
  require(path.startsWith('/')&&!path.startsWith("//"))
  val b=Request.Builder().url(ORIGIN+"/api/v1"+path).header("Origin",ORIGIN)
  if(csrf.isNotBlank())b.header("X-CSRF-Token",csrf)
  if(method!="GET")b.method(method,(data?:JSONObject()).toString().toRequestBody("application/json".toMediaType()))
  client.newCall(b.build()).awaitResult{r->
   if(revision!=sessionRevision.get())throw CancellationException("登录状态已变化")
   val value=runCatching{JSONObject(r.body?.string().orEmpty())}.getOrElse{throw ApiFailure(r.code,"INVALID_RESPONSE","档案服务返回异常，请稍后重试")}
   if(!r.isSuccessful){if(r.code==403&&value.optString("code")=="PASSWORD_CHANGE_REQUIRED")passwordGate.value=true;if(r.code==401)clearSession();throw ApiFailure(r.code,value.optString("code"),value.optString("message","读取失败，请重试"))};if(value.optString("sessionPolicy")=="until_logout")sessions.rememberUntilLogout();value
  }
 }
 suspend fun login(studentNo:String,password:String):Member {
  val loginRevision=sessionRevision.incrementAndGet()
  try{call("/auth/login","POST",JSONObject().put("loginName",studentNo).put("password",password).put("rememberDevice",true));return me()}catch(e:Exception){if(sessionRevision.get()==loginRevision)clearSession();throw e}
 }
 suspend fun me():Member {val o=call("/auth/me");val identity=Member(o.getString("memberId"),o.getString("studentNo"),o.getString("name"),o.getBoolean("isTest"),o.optBoolean("isSuperadmin"),o.optBoolean("canManagePasswords"),o.optBoolean("passwordChangeRequired"));csrf=o.getString("csrfToken");member=identity;passwordGate.value=identity.passwordChangeRequired;if(!sessions.persistent())call("/auth/remember","POST");return identity}
 suspend fun logout(){try{call("/auth/logout","POST")}finally{clearSession()}}
 fun hasStoredSession()=sessions.hasSession()
 fun clearSession(){HomeworkUploads.cancelAll(context);sessionRevision.incrementAndGet();csrf="";member=null;passwordGate.value=false;sessions.clear()}
 suspend fun passwordPolicy():PasswordPolicy {requirePasswordAdmin();return PasswordPolicy.from(call("/admin/password-policy"))}
 suspend fun updatePasswordPolicy(enabled:Boolean,revision:Int):PasswordPolicy {requirePasswordAdmin();return PasswordPolicy.from(call("/admin/password-policy","PATCH",JSONObject().put("requirePasswordChange",enabled).put("revision",revision)))}
 suspend fun resetPassword(memberId:String,clientRequestId:String) {requirePasswordAdmin();require(memberId.matches(Regex("[a-zA-Z0-9-]{1,100}")));require(UUID.fromString(clientRequestId).toString()==clientRequestId);val result=call("/admin/users/$memberId/reset-password","POST",JSONObject().put("clientRequestId",clientRequestId));check(result.optBoolean("ok")){"重置结果未确认，请重试查询"}}
 suspend fun changePassword(newPassword:String,confirmPassword:String){require(PasswordSecurity.validation(newPassword,confirmPassword)==null){PasswordSecurity.validation(newPassword,confirmPassword).orEmpty()};call("/auth/change-password","POST",JSONObject().put("newPassword",newPassword).put("confirmPassword",confirmPassword))}
 private fun requirePasswordAdmin(){if(member?.canManagePasswords!=true)throw ApiFailure(403,"FORBIDDEN","当前账号无权管理密码")}
 suspend fun catalog():Catalog {val o=call("/catalog");val types=o.getJSONObject("types");return Catalog(array(o.getJSONArray("members")).map{Member(it.getString("memberId"),it.getString("studentNo"),it.getString("name"),it.optInt("isTest")==1)},types.keys().asSequence().associateWith{if(it in setOf("scripture_copy","chant_audio"))Rules.types.getValue(it) else types.getString(it)},LocalDate.parse(o.getString("today")))}
 suspend fun query(f:ArchiveFilter):ArchivePage {
  require(Rules.validRange(f.start,f.end)){"请检查起止日期"}
  val query=(ORIGIN+"/api/v1/assignments").toHttpUrl().newBuilder().addQueryParameter("startDate",f.start).addQueryParameter("endDate",f.end).addQueryParameter("memberId",f.memberId).addQueryParameter("assignmentType",f.type).addQueryParameter("q",f.query).addQueryParameter("page",f.page.toString()).addQueryParameter("pageSize",f.pageSize.toString()).build().encodedQuery
  val o=call("/assignments?$query");return ArchivePage(array(o.getJSONArray("items")).map(::assignment),o.getInt("total"),o.getInt("page"),o.getInt("pageSize"),o.getString("startDate"),o.getString("endDate"),o.getString("serverTime"))
 }
 suspend fun detail(id:String):Assignment { require(id.matches(Regex("[a-f0-9-]{1,100}")));return assignment(call("/assignments/$id")) }
 suspend fun capabilities():Capabilities = try {val o=call("/mobile/capabilities");Capabilities(o.optBoolean("upload"),o.optBoolean("tasks"),o.optBoolean("messages"),o.optBoolean("ledger"),o.optBoolean("directory"),o.optBoolean("activities"),o.optString("assignmentGroupId").takeUnless{it=="null"}.orEmpty(),o.optBoolean("resumableUpload"))}catch(e:ApiFailure){if(e.status==404||e.status==501)Capabilities()else throw e}
 suspend fun download(asset:Asset,onProgress:(Long,Long)->Unit):File=download(asset,onProgress,false)
 suspend fun download(asset:Asset,onProgress:(Long,Long)->Unit,chat:Boolean,preview:Boolean=false,activityId:String?=null,cover:Boolean=false,view:Boolean=false,forExternalOpen:Boolean=false):File=withContext(Dispatchers.IO) {
  require(asset.id.matches(Regex("[a-f0-9-]{1,100}")))
  require(asset.status=="archived"&&asset.bytes in 1..536870912&&asset.sha256.matches(Regex("[a-f0-9]{64}"))) {"原件元数据尚未核实"}
  require(!view||(activityId!=null&&!preview&&!cover&&!chat)){"浏览副本下载类型冲突"}
  require(!cover||(!chat&&activityId==null)){"封面和相册下载类型冲突"}
  require(!forExternalOpen || (chat && !preview)) { "仅可打开聊天附件原件" }
  require(activityId==null||activityId.matches(Regex("[a-f0-9-]{1,100}")))
  val owner=member?.id?:throw ApiFailure(401,"LOGIN_REQUIRED","请重新登录")
  val revision=sessionRevision.get()
  val ticket=call((if(cover)"/activities/covers/${asset.id}"else if(activityId!=null)"/activities/$activityId/photos/${asset.id}"else (if(chat)"/social"else "")+"/attachments/${asset.id}")+"/${if(view)"view-ticket"else if(preview)"preview-ticket"else "download-ticket"}","POST")
  val expectedBytes=if(preview||view)ticket.getLong("byteSize")else asset.bytes
  val expectedSha=if(preview||view)ticket.getString("sha256")else asset.sha256
  require(!preview||(expectedBytes in 1..524288&&expectedSha.matches(Regex("[a-f0-9]{64}"))&&ticket.getString("contentType").startsWith("image/"))){"缩略图元数据不正确"}
  require(!view||(expectedBytes in 1..8388608&&expectedSha.matches(Regex("[a-f0-9]{64}"))&&ticket.getString("contentType")=="image/jpeg")){"浏览副本元数据不正确"}
  val url=ticket.getString("downloadUrl").toHttpUrl()
  require(trustedMediaDownload(url)){ "原件下载来源不正确" }
  if (member?.id != owner || sessionRevision.get() != revision) throw CancellationException("登录身份已变化")
  val root=File(context.cacheDir,"verified-media/${digest(owner.toByteArray())}").apply{mkdirs()}
  val cached=if(preview||view)File(root,(if(view)"view-"else"preview-")+asset.id+"-"+expectedSha+".jpg")else null
  if(cached?.isFile==true&&cached.length()==expectedBytes&&digest(cached.readBytes())==expectedSha)return@withContext cached
  val temporary=File(root,UUID.randomUUID().toString()+".part")
  val hash=MessageDigest.getInstance("SHA-256");var total=0L
  try {
   bodies.newCall(Request.Builder().url(url).build()).execute().use{response->
    if(!response.isSuccessful)throw ApiFailure(response.code,"OSS_DOWNLOAD_FAILED","原件下载失败或链接过期，请重新尝试")
    val input=response.body?.byteStream()?:throw IOException("原件内容为空")
    input.use{source->temporary.outputStream().use{sink->val buffer=ByteArray(65536);while(true){currentCoroutineContext().ensureActive();if(member?.id!=owner)throw CancellationException("登录身份已变化");val n=source.read(buffer);if(n<0)break;total+=n;if(total>expectedBytes)throw IOException("原件大小不符");hash.update(buffer,0,n);sink.write(buffer,0,n);onProgress(total,expectedBytes)}}}
   }
   if(total!=expectedBytes||hash.digest().hex()!=expectedSha)throw IOException("原件校验失败，请重试")
   currentCoroutineContext().ensureActive()
   if (member?.id != owner || sessionRevision.get() != revision) throw CancellationException("登录身份已变化")
   val targetRoot = if (forExternalOpen) File(root, "opened-documents").apply {
    mkdirs()
    // The receiving app may read the URI after we return to the chat.
    val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
    listFiles()?.filter { it.isFile && it.lastModified() < cutoff }?.forEach { it.delete() }
   } else root
   val target=cached?:File(targetRoot,UUID.randomUUID().toString()+"."+asset.name.substringAfterLast('.',"bin").filter{it.isLetterOrDigit()}.take(12))
   check(temporary.renameTo(target)){"无法保存已校验原件"};target
  }catch(e:Exception){temporary.delete();throw e}
 }
 internal suspend fun upload(id:String,file:DraftFile,progress:(Long,Long)->Unit,chat:Boolean=false,onConfirming:()->Unit={}):JSONObject=withContext(Dispatchers.IO) {
  require(id.matches(Regex("[a-f0-9-]{1,100}")))
  if(!chat&&capabilities().resumableUpload){uploadResumable(id,file,progress,onConfirming);return@withContext JSONObject().put("status","archived").put("attachmentId",id)}
  val owner=member?.id?:throw ApiFailure(401,"LOGIN_REQUIRED","请重新登录")
  val coroutine=currentCoroutineContext()
  val requestBody=object:RequestBody(){
   override fun contentType()="application/octet-stream".toMediaType()
   override fun contentLength()=file.bytes
   override fun writeTo(sink:okio.BufferedSink){
    var sent=0L
    File(file.path).inputStream().use{input->val buffer=ByteArray(65536);while(true){coroutine.ensureActive();if(member?.id!=owner)throw IOException("登录身份已变化");val n=input.read(buffer);if(n<0)break;sent+=n;sink.write(buffer,0,n);progress(sent,file.bytes)}}
    if(sent!=file.bytes)throw IOException("草稿大小已变化")
   }
  }
  val path="/"+(if(chat)"social"else "mobile")+"/attachments/$id"
  confirmMediaUpload(query={
   if(member?.id!=owner)throw CancellationException("登录身份已变化")
   val state=call("$path/status")
   if(state.optString("status")=="archived"&&(state.optString("sourceSha256",state.optString("sha256"))!=file.sha256||state.optLong("sourceByteSize",state.optLong("byteSize"))!=file.bytes))throw ApiFailure(409,"UPLOAD_NOT_VERIFIED","归档文件与本机压缩文件不一致")
   state.getString("status")
  },onWaiting=onConfirming,put={
   mediaUploadClient(client).newCall(Request.Builder().url(ORIGIN+"/api/v1$path/content").header("Origin",ORIGIN).header("X-CSRF-Token",csrf).put(requestBody).build()).awaitResult{r->
    val value=runCatching{JSONObject(r.body?.string().orEmpty())}.getOrElse{throw IOException("上传响应无效，正在查询归档状态")}
    if(!r.isSuccessful){if(r.code==403&&value.optString("code")=="PASSWORD_CHANGE_REQUIRED")passwordGate.value=true;throw ApiFailure(r.code,value.optString("code"),value.optString("message","上传失败，草稿仍保留"))}
    if(value.optString("status")!="archived")throw IOException("服务端尚未确认归档")
   }
  })
  JSONObject().put("status","archived").put("attachmentId",id)

 }
 private suspend fun uploadResumable(id:String,file:DraftFile,progress:(Long,Long)->Unit,onConfirming:()->Unit){
  val owner=member?.id?:throw ApiFailure(401,"LOGIN_REQUIRED","请重新登录")
  val path="/mobile/attachments/$id/transfer"
  var state=call(path,"POST",JSONObject())
  var received=state.optLong("receivedBytes")
  progress(received,file.bytes)
  val missing=state.getJSONArray("missingParts");val plan=ResumableParts(file.bytes,state.getInt("partSize"),(0 until missing.length()).map{missing.getInt(it)})
  java.io.RandomAccessFile(file.path,"r").use{source->for(part in plan.parts){
   currentCoroutineContext().ensureActive();if(member?.id!=owner)throw CancellationException("登录身份已变化")
   val bytes=ByteArray(part.bytes);source.seek(part.offset);source.readFully(bytes)
   val revision=sessionRevision.get();val request=Request.Builder().url(ORIGIN+"/api/v1"+path+"/parts/${part.index}/"+digest(bytes)).header("Origin",ORIGIN).header("X-CSRF-Token",csrf).put(bytes.toRequestBody("application/octet-stream".toMediaType())).build()
   mediaUploadClient(client).newCall(request).awaitResult{r->if(revision!=sessionRevision.get())throw CancellationException("登录身份已变化");val value=JSONObject(r.body?.string().orEmpty());if(!r.isSuccessful)throw ApiFailure(r.code,value.optString("code"),value.optString("message","分片上传失败，可继续上传"));state=value}
   received=state.optLong("receivedBytes");progress(received,file.bytes)
  }}
  onConfirming()
  withTimeout(20*60*1000L){while(state.optString("status")!="archived"){
   if(member?.id!=owner)throw CancellationException("登录身份已变化")
   if(state.optString("status")=="failed")throw ApiFailure(409,"ARCHIVE_FAILED","视频已上传，服务器处理失败，可重试归档")
   delay(2000);state=call(path)
  }}
  val verified=call("/mobile/attachments/$id/status")
  if(verified.optString("sourceSha256",verified.optString("sha256"))!=file.sha256||verified.optLong("sourceByteSize",verified.optLong("byteSize"))!=file.bytes)throw ApiFailure(409,"UPLOAD_NOT_VERIFIED","归档校验未通过")
 }
 suspend fun uploadActivityPhoto(d:ActivityPhotoDraft,onProgress:(Float?)->Unit):JSONObject {
  val timing=if(uploadDiagnosticKind(d.file)=="video")
   MediaUploadDiagnostic(context,d.owner,"activity","video",d.file.bytes) else null
  return traceMediaUpload(timing){uploadActivityMedia(d,onProgress,timing)}
 }
 private suspend fun uploadActivityMedia(d:ActivityPhotoDraft,onProgress:(Float?)->Unit,timing:MediaUploadDiagnostic?):JSONObject=withContext(Dispatchers.IO){
  val owner=member?.id?:throw ApiFailure(401,"LOGIN_REQUIRED","请重新登录");require(owner==d.owner)
  require(d.activityId.matches(Regex("[a-f0-9-]{1,100}")))
  val path="/activities/${d.activityId}/photos"
  timing?.phase("initialize")
  val init=call(path,"POST",JSONObject().put("clientRequestId",d.file.id).put("originalName",d.file.name).put("contentType",d.file.mime).put("byteSize",d.file.bytes).put("sha256",d.file.sha256).put("photoDate",d.photoDate))
  val id=init.getString("photoId");require(id.matches(Regex("[a-f0-9-]{1,100}")));ActivityPhotoStore(context).save(d.copy(photoId=id));val file=d.file;val coroutine=currentCoroutineContext()
  timing?.attachmentId=id
  confirmMediaUpload(query={val state=call("$path/$id/status");if(state.optString("status")=="archived"&&(state.getString("sha256")!=file.sha256||state.getLong("byteSize")!=file.bytes))throw ApiFailure(409,"UPLOAD_NOT_VERIFIED","原图校验不符");state.getString("status")},onWaiting={timing?.phase("archive");onProgress(null)},put={
   timing?.phase("transfer")
   val body=object:RequestBody(){override fun contentType()="application/octet-stream".toMediaType();override fun contentLength()=file.bytes;override fun writeTo(sink:okio.BufferedSink){var sent=0L;File(file.path).inputStream().use{input->val b=ByteArray(65536);while(true){coroutine.ensureActive();if(member?.id!=owner)throw java.io.IOException("登录身份已变化");val n=input.read(b);if(n<0)break;sent+=n;sink.write(b,0,n);if(sent>=file.bytes)timing?.phase("archive");onProgress(if(sent>=file.bytes)null else sent.toFloat()/file.bytes)}};check(sent==file.bytes){"原图大小已变化"}}}
   if(member?.id!=owner)throw CancellationException("登录身份已变化")
   mediaUploadClient(client).newCall(Request.Builder().url(ORIGIN+"/api/v1$path/$id/content").header("Origin",ORIGIN).header("X-CSRF-Token",csrf).put(body).build()).execute().use{r->val value=runCatching{JSONObject(r.body?.string().orEmpty())}.getOrElse{throw java.io.IOException("正在确认原图归档状态")};if(!r.isSuccessful){if(r.code==403&&value.optString("code")=="PASSWORD_CHANGE_REQUIRED")passwordGate.value=true;throw ApiFailure(r.code,value.optString("code"),value.optString("message","上传失败"))};check(value.optString("status")=="archived"){"照片尚未归档"}}
  });timing?.phase("archive");call("$path/$id/status")
 }
 fun gateway(capabilities:Capabilities,onTransfer:(MediaTransfer)->Unit={}):SubmissionGateway = if(capabilities.upload)MobileSubmissionGateway(this,onTransfer) else PendingSubmissionGateway()
 suspend fun uploadChatAttachment(conversationId:String,source:DraftFile,onTransfer:(MediaTransfer)->Unit={}):String {
  val owner=member?.id?:throw ApiFailure(401,"LOGIN_REQUIRED","请重新登录")
  val timing=uploadDiagnosticKind(source)?.let{MediaUploadDiagnostic(context,owner,"chat",it,source.bytes)}
  return traceMediaUpload(timing){uploadChatMedia(conversationId,source,owner,onTransfer,timing)}
 }
 private suspend fun uploadChatMedia(conversationId:String,source:DraftFile,owner:String,onTransfer:(MediaTransfer)->Unit,timing:MediaUploadDiagnostic?):String {
  val file=prepareLocalMedia(context,source,onTransfer)
  timing?.bytes=file.bytes
  timing?.phase("initialize")
  if(member?.id!=owner)throw CancellationException("登录身份已变化")
  require(conversationId.matches(Regex("[a-f0-9-]{1,100}")))
  val serverCompress=try{call("/mobile/capabilities").optBoolean("mediaCompression")}catch(e:ApiFailure){if(e.status==404||e.status==501)false else throw e}
  val prepared=if(serverCompress)null else prepareChatPreview(file)
  val metadata=JSONObject()
  try{if(prepared!=null){metadata.put("width",prepared.width).put("height",prepared.height).put("durationMillis",prepared.durationMillis);prepared.thumbnail?.let{thumb->
    val item=call("/social/conversations/$conversationId/attachments","POST",JSONObject().put("clientRequestId",file.id+"-preview").put("originalName",thumb.name).put("byteSize",thumb.bytes).put("sha256",thumb.sha256));val thumbId=item.getString("attachmentId");upload(thumbId,thumb,{_,_->},chat=true);metadata.put("thumbnailAttachmentId",thumbId)
  }}
  val value=call("/social/conversations/$conversationId/attachments","POST",JSONObject().put("clientRequestId",file.id).put("originalName",file.name).put("byteSize",file.bytes).put("sha256",file.sha256).apply{metadata.keys().forEach{key->put(key,metadata.get(key))}})
  val id=value.getString("attachmentId")
  timing?.attachmentId=id
  timing?.phase("transfer")
  onTransfer(MediaTransfer(source.id,TransferStage.Uploading,0f))
  upload(id,file,{done,total->
   if(done>=total)timing?.phase("archive")
   onTransfer(MediaTransfer(source.id,if(done>=total)TransferStage.Archiving else TransferStage.Uploading,if(done>=total)null else done.toFloat()/total.coerceAtLeast(1)))
  },chat=true,onConfirming={timing?.phase("archive");onTransfer(MediaTransfer(source.id,TransferStage.Archiving))})
  return id
  }finally{prepared?.thumbnail?.let{File(it.path).delete()}}
 }
}
fun ByteArray.hex()=joinToString(""){"%02x".format(it)}
fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).hex()

/** Candidate mobile contract. Only current-member Cookie+CSRF; no service Bearer or cloud credentials. */
class MobileSubmissionGateway(
 private val api:ArchiveApi,
 private val onTransfer:(MediaTransfer)->Unit={},
 private val onAllFilesReceived:()->Unit={},
):SubmissionGateway {
 override suspend fun submit(draft:UploadDraft,progress:(Long,Long)->Unit):String {
  if(api.member?.id!=draft.memberId)throw ApiFailure(403,"MEMBER_MISMATCH","草稿与当前登录身份不一致")
  val mediaKind=when(draft.type){
   "video_diary"->"video"
   "chant_audio"->"audio"
   else->null
  }
  val media=draft.files.firstOrNull{mediaKind!=null&&uploadDiagnosticKind(it)==mediaKind}
  val timing=media?.let{MediaUploadDiagnostic(api.context,draft.memberId,"homework",requireNotNull(mediaKind),it.bytes)}
  return traceMediaUpload(timing){submitDraft(draft,progress,timing,media?.id)}
 }
 private suspend fun submitDraft(draft:UploadDraft,progress:(Long,Long)->Unit,timing:MediaUploadDiagnostic?,diagnosticSourceId:String?):String {
  val capabilities=api.capabilities()
  if(!capabilities.upload)throw ApiFailure(501,"MOBILE_UPLOAD_NOT_CONNECTED","上传接口尚未接入，草稿保留在本机")
  val prepared=draft.files.sortedByDescending{it.id==draft.stepProofId}.map{source->
   val file=prepareHomeworkMedia(api.context,source,draft.type,onTransfer)
   require(file.bytes in 1..HOMEWORK_MAX_BYTES){"处理后的附件须在512 MiB以内"}
   source to file
  }
  if(api.member?.id!=draft.memberId)throw CancellationException("登录身份已变化")
  timing?.phase("initialize")
  val created=api.call("/mobile/submissions","POST",JSONObject().put("clientSubmissionId",draft.id).put("assignmentDate",draft.date).put("assignmentType",draft.type).put("title",draft.title))
  val id=created.getString("submissionId")
  val expectedIds=mutableListOf<Pair<DraftFile,String>>()
  for((index,item) in prepared.withIndex()) {
   val (source,file)=item
   if(api.member?.id!=draft.memberId)throw CancellationException("登录身份已变化")
   val kind=when {
    draft.type=="steps" && draft.stepProofId!=null -> if(source.id==draft.stepProofId) "step_proof" else "step_workout"
    file.mime.startsWith("image/") -> "photo"
    file.mime.startsWith("video/") -> "source_video"
    file.mime.startsWith("audio/") -> "audio"
    else -> "document"
   }
   val attachment=api.call("/mobile/submissions/$id/attachments/init","POST",JSONObject().put("clientAttachmentId",file.id).put("originalName",file.name).put("byteSize",file.bytes).put("sha256",file.sha256).put("assetKind",kind))
   expectedIds.add(file to attachment.getString("attachmentId"))
   val fileTiming=timing?.takeIf{source.id==diagnosticSourceId}
   if(fileTiming!=null){
    fileTiming.bytes=file.bytes
    fileTiming.attachmentId=attachment.getString("attachmentId")
    if(attachment.optString("status")!="archived")fileTiming.phase("transfer")
   }
   if(attachment.optString("status")!="archived") {onTransfer(MediaTransfer(source.id,TransferStage.Uploading,0f));api.upload(attachment.getString("attachmentId"),file,{done,total->if(done>=total)fileTiming?.phase("archive");progress(done,total);onTransfer(MediaTransfer(source.id,if(done>=total)TransferStage.Archiving else TransferStage.Uploading,if(done>=total)null else done.toFloat()/total.coerceAtLeast(1)))},onConfirming={
    fileTiming?.phase("archive")
    onTransfer(MediaTransfer(source.id,TransferStage.Archiving))
    if(capabilities.resumableUpload&&index==prepared.lastIndex)onAllFilesReceived()
   })}
  }
  timing?.phase("archive")
  val state=api.call("/mobile/submissions/$id")
  val files=state.getJSONArray("attachments")
  if(expectedIds.map{it.second}.distinct().size!=draft.files.size || expectedIds.any{(expected,id)->(0 until files.length()).none{val actual=files.getJSONObject(it);actual.optString("attachmentId")==id&&actual.optString("sourceSha256",actual.optString("sha256"))==expected.sha256&&actual.optLong("sourceByteSize",actual.optLong("byteSize"))==expected.bytes&&actual.optString("status")=="archived"}})throw ApiFailure(409,"UPLOAD_NOT_VERIFIED","部分附件尚未归档，请查询状态后重试")
  return id
 }
}
