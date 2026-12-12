package cn.goodsilk.zzdoa

import android.app.*
import android.app.job.*
import android.content.*
import android.content.pm.ServiceInfo
import android.net.NetworkRequest
import android.net.NetworkCapabilities
import android.os.*
import androidx.work.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal enum class HomeworkUploadPhase(val label:String) {
 Uploading("上传中"),
 AwaitingArchive("已上传、待归档"),
 Failed("上传失败"),
 Paused("上传已暂停"),
}

/** Durable identities only. Session secrets remain in the existing private session store. */
object HomeworkUploads {
 private const val CHANNEL="homework_uploads"
 private fun prefs(c:Context)=c.getSharedPreferences("homework_upload_jobs",Context.MODE_PRIVATE)
 @Volatile internal var syntheticRunner:(suspend (Context,JSONObject,(String)->Unit)->Unit)?=null
 private fun save(c:Context,id:String,row:JSONObject){check(prefs(c).edit().putString(id,row.toString()).commit()){"无法保存上传进度"}}
 fun state(c:Context,id:String):JSONObject?=prefs(c).getString(id,null)?.let{runCatching{JSONObject(it)}.getOrNull()}
 fun active(c:Context,id:String)=state(c,id)?.optString("status") in listOf("queued","running","waiting")
 internal fun checkinPhase(c:Context,draft:UploadDraft):HomeworkUploadPhase? {
  if(draft.archivedSubmissionId!=null||draft.files.isEmpty())return null
  val row=state(c,draft.id)?:return null
  if(row.optString("owner")!=draft.memberId||row.optString("date")!=draft.date||
   row.optString("type")!=draft.type||row.optString("draftId")!=draft.id)return null
  return when(row.optString("status")){
   "queued","running","waiting"->if(row.optBoolean("allFilesReceived"))HomeworkUploadPhase.AwaitingArchive else HomeworkUploadPhase.Uploading
   "failed"->HomeworkUploadPhase.Failed
   "paused"->HomeworkUploadPhase.Paused
   else->null
  }
 }
 internal fun observe(c:Context,onChange:()->Unit):()->Unit {
  val p=prefs(c)
  val listener=SharedPreferences.OnSharedPreferenceChangeListener{_,_->onChange()}
  p.registerOnSharedPreferenceChangeListener(listener)
  return { p.unregisterOnSharedPreferenceChangeListener(listener) }
 }
 @Synchronized fun enqueue(c:Context,draft:UploadDraft){
  if(Build.VERSION.SDK_INT>=34&&active(c,draft.id)&&state(c,draft.id)?.optInt("jobId")?.let{c.getSystemService(JobScheduler::class.java).getPendingJob(it)}!=null)return
  val p=prefs(c);val old=state(c,draft.id);val jobId=old?.optInt("jobId")?.takeIf{it>0}?:p.getInt("nextJob",30000).also{p.edit().putInt("nextJob",it+1).commit()}
  val row=JSONObject().put("owner",draft.memberId).put("date",draft.date).put("type",draft.type).put("draftId",draft.id).put("status","queued").put("token",java.util.UUID.randomUUID().toString()).put("stage","等待网络，准备后台上传").put("jobId",jobId)
  save(c,draft.id,row)
  try{if(Build.VERSION.SDK_INT>=34){val info=JobInfo.Builder(jobId,ComponentName(c,HomeworkUploadJob::class.java)).setUserInitiated(true).setRequiredNetwork(NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()).setEstimatedNetworkBytes(1024*1024,draft.files.sumOf{it.bytes}).setExtras(PersistableBundle().apply{putString("draftId",draft.id)}).build();check(c.getSystemService(JobScheduler::class.java).schedule(info)==JobScheduler.RESULT_SUCCESS){"系统未接受后台上传，请重试"}}
   else {val request=OneTimeWorkRequestBuilder<HomeworkUploadWorker>().setInputData(workDataOf("draftId" to draft.id)).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,15,TimeUnit.SECONDS).addTag("homework-upload").build();WorkManager.getInstance(c).enqueueUniqueWork("homework-"+draft.id,ExistingWorkPolicy.KEEP,request)}
  }catch(e:Exception){save(c,draft.id,row.put("status","failed").put("stage",friendly(e)));throw e}
 }
 fun resume(c:Context,owner:String){for((_,value)in prefs(c).all){val row=(value as? String)?.let{runCatching{JSONObject(it)}.getOrNull()}?:continue;if(row.optString("owner")==owner&&row.optString("status") in listOf("queued","running","waiting")){runCatching{DraftStore(c).forTask(owner,row.getString("date"),row.getString("type"))?.takeIf{it.id==row.optString("draftId")}?.let{enqueue(c,it)}}}}}
 internal fun notification(c:Context,stage:String,ongoing:Boolean=true):Notification {
  val manager=c.getSystemService(NotificationManager::class.java);manager.createNotificationChannel(NotificationChannel(CHANNEL,"作业后台上传",NotificationManager.IMPORTANCE_LOW))
  val intent=PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  return Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("自在队 · 作业上传").setContentText(stage).setStyle(Notification.BigTextStyle().bigText(stage)).setContentIntent(intent).setOngoing(ongoing).build()
 }
 internal suspend fun run(c:Context,id:String,notify:(String)->Unit):Boolean {
  val row=state(c,id)?:return false
  fun update(stage:String,status:String="running"){if(state(c,id)?.optString("token")!=row.optString("token"))return;save(c,id,row.put("stage",stage).put("status",status));notify(stage)}
  try{
   update("正在准备后台上传")
   if(BuildConfig.DEBUG&&syntheticRunner!=null){syntheticRunner!!.invoke(c,row){update(it)};update("作业已归档","done");return false}
   val api=ArchiveApi(c);if(!api.hasStoredSession())throw ApiFailure(401,"LOGIN_REQUIRED","请登录后继续上传")
   val me=api.me();if(me.id!=row.getString("owner"))throw ApiFailure(403,"MEMBER_MISMATCH","账号已变化，暂停原账号上传")
   val store=DraftStore(c);val draft=store.forTask(me.id,row.getString("date"),row.getString("type"))?.takeIf{it.id==id}?:throw ApiFailure(404,"DRAFT_MISSING","本机素材已变更，请重新提交")
   val sid=MobileSubmissionGateway(api,
    onTransfer={t->update(t.stage.label+(t.fraction?.let{" ${(it*100).toInt()}%"}?:"")+" · 可切到后台")},
    onAllFilesReceived={row.put("allFilesReceived",true);update("已上传、待归档")},
   ).submit(draft){_,_->}
   store.markArchived(draft,sid)
   runCatching{api.call("/mobile/submissions/$sid/sync-group","POST",JSONObject())}
   update("作业已归档，可查看转写和文字整理进度","done");return false
  }catch(e:CancellationException){update("上传已暂停，已传分片保留","waiting");throw e}
   catch(e:Exception){val retry=e is java.io.IOException||(e is ApiFailure&&(e.status>=500||e.status in setOf(408,429)));update(if(retry)"网络暂不可用，等待恢复后继续上传" else friendly(e),if(retry)"waiting"else"failed");return retry}
 }
 fun cancelAll(c:Context){val scheduler=c.getSystemService(JobScheduler::class.java);for((id,value)in prefs(c).all){val row=(value as? String)?.let{runCatching{JSONObject(it)}.getOrNull()}?:continue;if(row.optString("status") in listOf("queued","running","waiting")){scheduler.cancel(row.optInt("jobId"));save(c,id,row.put("status","paused").put("stage","已退出账号，上传暂停"))}};WorkManager.getInstance(c).cancelAllWorkByTag("homework-upload")}
}
class HomeworkUploadJob:JobService(){
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO);private val jobs=mutableMapOf<Int,Job>()
 override fun onStartJob(params:JobParameters):Boolean{
  if(Build.VERSION.SDK_INT<34)return false
  setNotification(params,params.jobId,HomeworkUploads.notification(this,"准备后台上传"),JOB_END_NOTIFICATION_POLICY_DETACH)
  jobs[params.jobId]=scope.launch{val retry=try{HomeworkUploads.run(applicationContext,params.extras.getString("draftId").orEmpty()){stage->getSystemService(NotificationManager::class.java).notify(params.jobId,HomeworkUploads.notification(applicationContext,stage))}}catch(_:CancellationException){return@launch};withContext(Dispatchers.Main){val state=HomeworkUploads.state(applicationContext,params.extras.getString("draftId").orEmpty());if(state?.optString("status")=="failed")getSystemService(NotificationManager::class.java).notify(params.jobId,HomeworkUploads.notification(applicationContext,state.optString("stage"),false))else getSystemService(NotificationManager::class.java).cancel(params.jobId);jobFinished(params,retry);jobs.remove(params.jobId)}}
  return true
 }
 override fun onStopJob(params:JobParameters):Boolean{jobs.remove(params.jobId)?.cancel();return params.stopReason!=JobParameters.STOP_REASON_USER}
 override fun onDestroy(){scope.cancel();super.onDestroy()}
}
class HomeworkUploadWorker(c:Context,p:WorkerParameters):CoroutineWorker(c,p){
 override suspend fun doWork():Result{val id=inputData.getString("draftId")?:return Result.failure();val nid=(id.hashCode()and 0x3fffffff)+1;setForeground(ForegroundInfo(nid,HomeworkUploads.notification(applicationContext,"准备后台上传"),if(Build.VERSION.SDK_INT>=29)ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0));return if(HomeworkUploads.run(applicationContext,id){s->applicationContext.getSystemService(NotificationManager::class.java).notify(nid,HomeworkUploads.notification(applicationContext,s))}&&runAttemptCount<8)Result.retry()else Result.success()}
}
