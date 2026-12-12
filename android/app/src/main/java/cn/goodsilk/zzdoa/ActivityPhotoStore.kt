package cn.goodsilk.zzdoa

import android.content.Context
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.*

data class ActivityPhotoDraft(val owner:String,val activityId:String,val photoDate:String,val file:DraftFile,val photoId:String="")
/** Separate original-photo store: never invokes the homework media compressor. */
class ActivityPhotoStore(private val context:Context){
 private val idPattern=Regex("[a-f0-9-]{1,100}")
 private fun root(owner:String,activity:String):File{require(activity.matches(idPattern));return File(context.filesDir,"activity-photos/${digest(owner.toByteArray())}/$activity")}
 fun list(owner:String,activity:String):List<ActivityPhotoDraft>{
  val dir=root(owner,activity)
  return dir.listFiles{f->f.extension=="json"}.orEmpty().map{p->
   val o=JSONObject(AtomicFile(p).openRead().use{it.bufferedReader().readText()});require(o.getString("owner")==owner&&o.getString("activityId")==activity)
   val id=o.getString("id");require(id.matches(idPattern));val f=File(dir,"$id.original");require(f.isFile&&f.length()==o.getLong("bytes")){"待上传原图不完整，请重新选择照片"}
   ActivityPhotoDraft(owner,activity,o.getString("photoDate"),DraftFile(id,o.getString("name"),o.getString("mime"),o.getLong("bytes"),o.getString("sha256"),f.absolutePath),o.optString("photoId"))
  }.sortedBy{it.file.id}
 }
 suspend fun attach(owner:String,activity:String,uri:Uri,start:String,end:String,fallback:String):ActivityPhotoDraft=withContext(Dispatchers.IO){
  var displayName="";context.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())displayName=it.getString(0).orEmpty()}
  val(name,mime)=activityPhotoName(displayName,context.contentResolver.getType(uri))
  val video=mime.startsWith("video/")
  val limitMiB=if(video)512 else 50
  root(owner,activity).mkdirs()
  val id=UUID.randomUUID().toString();val file=File(root(owner,activity),"$id.original");var n=0L;val hash=MessageDigest.getInstance("SHA-256")
  try{context.contentResolver.openInputStream(uri)?.use{source->file.outputStream().use{sink->val b=ByteArray(65536);while(true){currentCoroutineContext().ensureActive();val size=source.read(b);if(size<0)break;n+=size;require(n<=limitMiB*1048576L){"单个文件最多 $limitMiB MiB"};hash.update(b,0,size);sink.write(b,0,size)}}}?:error("无法读取所选文件");require(n>0){"文件为空"}
   val captured=if(video)null else runCatching{ExifInterface(file.absolutePath).let{it.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?:it.getAttribute(ExifInterface.TAG_DATETIME)}}.getOrNull()
   ActivityPhotoDraft(owner,activity,activityPhotoDay(captured,start,end,fallback),DraftFile(id,name,mime,n,hash.digest().hex(),file.absolutePath)).also(::save)
  }catch(e:Throwable){file.delete();throw e}
 }
 fun save(d:ActivityPhotoDraft){val f=d.file;root(d.owner,d.activityId).mkdirs();val o=JSONObject().put("owner",d.owner).put("activityId",d.activityId).put("photoDate",d.photoDate).put("id",f.id).put("name",f.name).put("mime",f.mime).put("bytes",f.bytes).put("sha256",f.sha256).put("photoId",d.photoId);val a=AtomicFile(File(root(d.owner,d.activityId),f.id+".json"));val out=a.startWrite();try{out.write(o.toString().toByteArray());a.finishWrite(out)}catch(e:Exception){a.failWrite(out);throw e}}
 fun discard(d:ActivityPhotoDraft){AtomicFile(File(root(d.owner,d.activityId),d.file.id+".json")).delete();File(d.file.path).delete()}
}
