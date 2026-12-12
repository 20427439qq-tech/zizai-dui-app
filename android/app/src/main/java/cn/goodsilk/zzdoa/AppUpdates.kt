package cn.goodsilk.zzdoa

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object UpdatePolicy {
 fun isNewer(candidate:Int,current:Int)=candidate>current
 fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
 fun matches(actualBytes:Long,actualHash:String,expectedBytes:Long,expectedHash:String)=actualBytes==expectedBytes&&actualHash==expectedHash
 fun validUrl(value:String,code:Int)=runCatching{val u=URI(value);u.scheme=="https"&&u.host=="zzd.goodsilk.cn"&&u.port==-1&&u.rawUserInfo==null&&u.rawQuery==null&&u.rawFragment==null&&u.rawPath=="/api/v1/app/releases/$code/apk"}.getOrDefault(false)
}
data class AppRelease(val code:Int,val version:String,val notes:List<String>,val bytes:Long,val sha:String,val url:String,val json:String)
data class UpdateStatus(val phase:String="idle",val release:AppRelease?=null,val progress:Int=0,val error:String="",val dialog:Boolean=false)
object ReleaseNotes {
 fun entries(context:Context):List<Triple<String,String,List<String>>> {val history=JSONObject(context.assets.open("release-history.json").bufferedReader().use{it.readText()}).getJSONArray("history");return (0 until history.length()).map{history.getJSONObject(it)}.filter{it.getInt("versionCode")<=BuildConfig.VERSION_CODE}.map{row->val n=row.getJSONArray("notes");Triple(row.getString("versionName"),row.getString("date"),(0 until n.length()).map{n.getString(it)})}}
}
class AppUpdateModel(app:Application):AndroidViewModel(app){
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 private val state=MutableStateFlow(UpdateStatus());val status=state.asStateFlow()
 private val context=app.applicationContext
 private val root=File(context.filesDir,"app-updates").apply{mkdirs()}
 private val client=OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).connectTimeout(20,TimeUnit.SECONDS).readTimeout(60,TimeUnit.SECONDS).callTimeout(10,TimeUnit.MINUTES).build()
 private val downloadClient = client.newBuilder().readTimeout(20, TimeUnit.SECONDS).build()
 private var job:Job?=null
 private fun parse(value:String):AppRelease{val o=JSONObject(value);val code=o.getInt("versionCode");val bytes=o.getLong("byteSize");val notes=o.getJSONArray("releaseNotes");val url=o.getString("apkUrl");val sha=o.getString("sha256");require(o.getString("packageName")==context.packageName&&code>0&&bytes in 1..268435456&&sha.matches(Regex("[a-f0-9]{64}"))&&UpdatePolicy.validUrl(url,code)&&notes.length() in 1..30){"版本资料不完整，请稍后重试"};val text=(0 until notes.length()).map{notes.getString(it)};require(text.all{it.isNotBlank()&&it.length<=1000});return AppRelease(code,o.getString("versionName"),text,bytes,sha,url,value)}
 init{runCatching{val f=File(root,"pending.json");if(f.exists()){val r=parse(f.readText());if(UpdatePolicy.isNewer(r.code,BuildConfig.VERSION_CODE)&&File(root,"${r.code}.apk").exists())state.value=UpdateStatus("ready",r,100,dialog=true)else{f.delete();root.listFiles()?.filter{it.extension=="apk"||it.extension=="part"}?.forEach{it.delete()}}}}}
 fun check(manual:Boolean=false){if(job?.isActive==true||state.value.phase in listOf("ready","waiting","permission","installing")) {if(manual)state.value=state.value.copy(dialog=true);return};job=scope.launch{state.value=state.value.copy(phase="checking",error="");try{val release=withContext(Dispatchers.IO){client.newCall(Request.Builder().url(ArchiveApi.ORIGIN+"/api/v1/app/releases/latest").build()).execute().use{r->check(r.isSuccessful){"版本检查失败，请重试"};val body=r.body?:error("版本资料为空");require(body.contentLength()<=65536);val raw=body.byteStream().use{input->val buffer=ByteArray(65537);var count=0;while(count<buffer.size){val n=input.read(buffer,count,buffer.size-count);if(n<0)break;count+=n};buffer.copyOf(count)};require(raw.size<=65536);val value=raw.toString(Charsets.UTF_8);if(!JSONObject(value).optBoolean("available"))null else parse(value)}};if(release!=null&&UpdatePolicy.isNewer(release.code,BuildConfig.VERSION_CODE))state.value=UpdateStatus("available",release,dialog=true)else state.value=UpdateStatus("latest",dialog=manual)}catch(e:CancellationException){throw e}catch(e:Exception){state.value=UpdateStatus("error",error=friendly(e),dialog=manual)}}}
 fun dismiss(){if(state.value.phase!="downloading")state.value=state.value.copy(dialog=false)}
 fun show(){state.value=state.value.copy(dialog=true)}
 fun download() {
  val release = state.value.release ?: return
  if (job?.isActive == true) return
  job = scope.launch {
   state.value = UpdateStatus("downloading", release, dialog = true)
   try {
    withContext(Dispatchers.IO) {
     val target = File(root, "${release.code}.apk")
     if (target.exists()) {
      val verified = runCatching { verify(target, release) }
      if (verified.isSuccess) {
       File(root, "pending.json").writeText(release.json)
       return@withContext
      }
      check(target.delete()) { "无法移除失效的安装包" }
     }
     val part = File(root, "${release.code}-${release.sha}.part")
     val progress: (Int) -> Unit = { state.value = state.value.copy(progress = it) }
     try {
      downloadApk(downloadClient, release, part, progress)
     } catch (failure: IOException) {
      state.value = state.value.copy(error = "连接中断，正在续传…")
      delay(750)
      try {
       downloadApk(downloadClient, release, part, progress)
      } catch (retryFailure: IOException) {
       throw IllegalStateException("下载中断，点击「重试」可继续。", retryFailure)
      }
      state.value = state.value.copy(error = "")
     }
     try {
      verify(part, release)
     } catch (failure: Exception) {
      part.delete()
      throw failure
     }
     check(part.renameTo(target)) { "无法保存安装包" }
     File(root, "pending.json").writeText(release.json)
    }
    state.value = UpdateStatus("ready", release, 100, dialog = true)
   } catch (failure: CancellationException) {
    throw failure
   } catch (failure: Exception) {
    state.value = UpdateStatus("error", release, error = friendly(failure), dialog = true)
   }
  }
 }
 @Suppress("DEPRECATION") fun verify(file:File,r:AppRelease){
  val hash=MessageDigest.getInstance("SHA-256");file.inputStream().use{input->val b=ByteArray(65536);while(true){val n=input.read(b);if(n<0)break;hash.update(b,0,n)}};val actual=hash.digest().joinToString(""){"%02x".format(it)}
  check(UpdatePolicy.matches(file.length(),actual,r.bytes,r.sha)){"安装包校验失败，请重新下载"}
  val flags=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
  val candidate=context.packageManager.getPackageArchiveInfo(file.absolutePath,flags)?:error("无法识别安装包")
  val current=context.packageManager.getPackageInfo(context.packageName,flags)
  val code=if(Build.VERSION.SDK_INT>=28)candidate.longVersionCode else candidate.versionCode.toLong()
  check(candidate.packageName==context.packageName&&code==r.code.toLong()&&candidate.versionName==r.version&&code>BuildConfig.VERSION_CODE){"安装包版本或应用不匹配"}
  fun signatures(p:android.content.pm.PackageInfo)=if(Build.VERSION.SDK_INT>=28)p.signingInfo?.apkContentsSigners?.map{UpdatePolicy.digest(it.toByteArray())}?.toSet() else p.signatures?.map{UpdatePolicy.digest(it.toByteArray())}?.toSet()
  check(!signatures(current).isNullOrEmpty()&&signatures(current)==signatures(candidate)){"安装包签名不匹配，已停止升级"}
 }
 fun needsPermission()=!context.packageManager.canRequestPackageInstalls()
 fun phase(value:String){state.value=state.value.copy(phase=value)}
 fun fail(message:String){state.value=state.value.copy(phase="error",error=message,dialog=true)}
 suspend fun installIntent():Intent=withContext(Dispatchers.IO){val r=state.value.release?:error("请先检查更新");val file=File(root,"${r.code}.apk");verify(file,r);Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(context,context.packageName+".files",file),"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)}
 override fun onCleared(){scope.cancel()}
}
@Composable fun UpdateDialogs(model:AppUpdateModel){
 val state by model.status.collectAsState();val context=LocalContext.current;val scope=rememberCoroutineScope()
 val installer=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult() ){model.phase("waiting")}
 fun install(){scope.launch{try{val intent=model.installIntent();model.phase("installing");installer.launch(intent)}catch(e:Exception){model.fail(friendly(e))}}}
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){if(!model.needsPermission())install()else model.phase("permission")}
 fun proceed(){if(model.needsPermission()){model.phase("permission");try{permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+context.packageName)))}catch(e:Exception){model.fail("无法打开安装权限设置，请在系统设置中允许自在队OA安装应用")}}else install()}
 LaunchedEffect(state.phase){if(state.phase=="ready"&&state.dialog)proceed()}
 if(state.dialog)AlertDialog(onDismissRequest={model.dismiss()},title={Text(when(state.phase){"latest"->"已是最新版本";"error"->"更新未完成";"permission"->"允许安装更新";"installing"->"请确认系统安装";else->"发现新版本 ${state.release?.version.orEmpty()}"})},text={Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){Text("当前版本 ${BuildConfig.VERSION_NAME}",fontSize=14.sp);state.release?.let{r->Text("新版本 ${r.version} · ${"%.1f".format(r.bytes/1048576.0)} MB",fontSize=14.sp);r.notes.forEach{Text("• $it",fontSize=15.sp)}};when(state.phase){"downloading"->{LinearProgressIndicator(progress={state.progress/100f},modifier=Modifier.fillMaxWidth());Text(state.error.ifEmpty { "正在下载 ${state.progress}%" })};"permission"->Text("首次升级需在系统设置中允许自在队OA安装应用，返回后继续安装。");"installing"->Text("已打开安卓系统安装界面，请点击安装。");"error"->ErrorLine(state.error);"latest"->Text("当前已是最新版本");"ready","waiting"->Text("下载及校验完成，可继续安装。")}}},confirmButton={when(state.phase){"available"->TextButton({model.download()}){Text("确定")};"error"->TextButton({if(state.release!=null)model.download()else model.check(true)}){Text("重试")};"ready","waiting","permission","installing"->TextButton({proceed()}){Text(if(state.phase=="permission")"允许安装"else "继续安装")};"latest"->TextButton({model.dismiss()}){Text("确定")};else->{}}},dismissButton={if(state.phase!="downloading")TextButton({model.dismiss()}){Text(if(state.phase=="latest")"关闭"else "稍后")}})
}
@Composable fun VersionNotesScreen(onClose:()->Unit){
 val context=LocalContext.current
 val releases=remember(context){ReleaseNotes.entries(context)}
 // The first recorded release is the baseline; count only subsequent updates.
 val updateCount=(releases.size-1).coerceAtLeast(0)
 FullPage("版本说明",onClose,actions={Text("第 $updateCount 次更新",modifier=Modifier.padding(horizontal=16.dp),fontSize=14.sp,color=OaPalette.Primary)}){
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
   Text("当前版本 v${BuildConfig.VERSION_NAME}",fontSize=20.sp)
   releases.forEach{(version,date,notes)->PageCard("v$version · $date"){notes.forEach{Text("• $it",fontSize=15.sp)}}}
  }
 }
}
