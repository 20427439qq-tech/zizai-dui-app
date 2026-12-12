package cn.goodsilk.zzdoa

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import android.webkit.MimeTypeMap
import androidx.core.content.IntentCompat
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

internal object IncomingShareRules {
 const val MAX_FILES = 9
 const val MAX_BYTES = 536870912L
 const val MAX_TEXT = 4000
 fun fileName(value:String):String = value.substringAfterLast('/').substringAfterLast('\\')
  .replace(Regex("[\\p{Cntrl}]"), "_").trim().take(180).ifBlank { "分享附件" }
 fun validate(count:Int,text:String) {
  require(count in 0..MAX_FILES) { "一次最多分享9份文件，请分批发送" }
  require(count>0 || text.isNotBlank()) { "没有收到文件，请从原应用重新分享" }
  require(text.length<=MAX_TEXT) { "分享文字不能超过4000字，请缩短后重试" }
 }
}

internal data class IncomingShare(
 val id:String, val files:List<DraftFile>, val text:String,
 val ownerId:String="", val conversationId:String="", val conversationName:String="",
 val uploaded:Map<String,String> = emptyMap(), val messageId:String=""
)

/** Private local copy: content grants may expire while the user signs in. */
internal class IncomingShareStore(private val context:Context) {
 private fun root(id:String):File {
  require(id.matches(Regex("[a-f0-9-]{36}")))
  return File(context.filesDir,"incoming-shares/$id").apply { mkdirs() }
 }
 suspend fun receive(intent:Intent,id:String):IncomingShare = withContext(Dispatchers.IO) {
  require(intent.action in setOf(Intent.ACTION_SEND,Intent.ACTION_SEND_MULTIPLE)) { "不支持的分享方式" }
  val streams=when(intent.action) {
   Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent,Intent.EXTRA_STREAM,Uri::class.java).orEmpty()
   else -> listOfNotNull(IntentCompat.getParcelableExtra(intent,Intent.EXTRA_STREAM,Uri::class.java))
  }
  val clips=intent.clipData
  require((clips?.itemCount?:0)<=IncomingShareRules.MAX_FILES) { "一次最多分享9份文件，请分批发送" }
  val uris=(streams+(0 until (clips?.itemCount?:0)).mapNotNull { clips!!.getItemAt(it).uri }).distinct()
  val text=(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
   ?: if(uris.isEmpty() && (clips?.itemCount?:0)>0) clips?.getItemAt(0)?.text?.toString() else null).orEmpty()
  IncomingShareRules.validate(uris.size,text)
  require(uris.all { it.scheme=="content" && !it.authority.isNullOrBlank() && it.authority?.substringAfterLast('@')!="${context.packageName}.files" }) {
   "无法安全读取这个分享文件，请在原应用中重新选择文件分享"
  }
  var total=0L
  try {
   val files=uris.map { uri ->
    currentCoroutineContext().ensureActive()
    val mime=runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: intent.type ?: "application/octet-stream"
    var original="分享附件"
    context.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
     if(it.moveToFirst()) original=it.getString(0) ?: original
    }
    var name=IncomingShareRules.fileName(original)
    if(!name.contains('.')) MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { name="$name.$it" }
    val video = localMediaKind(name,mime) == "video"
    val fileId=UUID.randomUUID().toString(); val file=File(root(id),"$fileId.bin")
    val hash=MessageDigest.getInstance("SHA-256"); var size=0L
    context.contentResolver.openInputStream(uri)?.use { source -> file.outputStream().use { sink ->
     val buffer=ByteArray(65536)
     while(true) {
      currentCoroutineContext().ensureActive()
      val n=source.read(buffer); if(n<0) break
      size+=n
      if (!video) {
       total+=n
       require(total<=IncomingShareRules.MAX_BYTES) { "本次分享的非视频文件合计不能超过512 MiB" }
      }
      hash.update(buffer,0,n);sink.write(buffer,0,n)
     }
    } } ?: error("无法读取分享文件，请在原应用重新分享")
    require(size>0) { "不能发送空文件：$name" }
    DraftFile(fileId,name,mime,size,hash.digest().hex(),file.absolutePath)
   }
   IncomingShare(id,files,text).also(::save)
  } catch(e:Exception) { root(id).deleteRecursively();throw e }
 }
 @Synchronized fun save(value:IncomingShare) {
  val data=JSONObject().put("id",value.id).put("text",value.text).put("ownerId",value.ownerId)
   .put("conversationId",value.conversationId).put("conversationName",value.conversationName)
   .put("messageId",value.messageId).put("uploaded",JSONObject(value.uploaded))
   .put("files",JSONArray(value.files.map { f -> JSONObject().put("id",f.id).put("name",f.name)
    .put("mime",f.mime).put("bytes",f.bytes).put("sha256",f.sha256) }))
  val atomic=AtomicFile(File(root(value.id),"state.json"));val out=atomic.startWrite()
  try { out.write(data.toString().toByteArray());atomic.finishWrite(out) }
  catch(e:Exception) { atomic.failWrite(out);throw e }
 }
 @Synchronized fun load(id:String):IncomingShare {
  val data=JSONObject(AtomicFile(File(root(id),"state.json")).openRead().bufferedReader().use { it.readText() })
  require(data.getString("id")==id)
  val files=jsonRows(data.getJSONArray("files")).map { f ->
   val fileId=f.getString("id");require(fileId.matches(Regex("[a-f0-9-]{36}")))
   val file=File(root(id),"$fileId.bin")
   require(file.isFile && file.length()==f.getLong("bytes")) { "分享文件已失效，请从原应用重新分享" }
   DraftFile(fileId,f.getString("name"),f.getString("mime"),f.getLong("bytes"),f.getString("sha256"),file.absolutePath)
  }
  val uploaded=data.getJSONObject("uploaded")
  return IncomingShare(id,files,data.getString("text"),data.getString("ownerId"),data.getString("conversationId"),data.getString("conversationName"),uploaded.keys().asSequence().associateWith { uploaded.getString(it) },data.getString("messageId"))
 }
 fun discard(value:IncomingShare) {
  value.files.forEach { removePreparedMedia(context,it) }
  root(value.id).deleteRecursively()
 }
 fun discardIncomplete(id:String) { root(id).deleteRecursively() }
}
