package cn.goodsilk.zzdoa

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.huawei.hms.aaid.HmsInstanceId
import com.huawei.hms.push.HmsMessageService
import com.huawei.hms.common.ApiException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.security.SecureRandom
import java.util.UUID
import androidx.work.*

class PushStore(context:Context) {
 private val prefs=context.getSharedPreferences("push_installation",Context.MODE_PRIVATE)
 val installationId:String get()=synchronized(PushStore::class.java){prefs.getString("installation",null)?:UUID.randomUUID().toString().also{check(prefs.edit().putString("installation",it).commit())}}
 val secret:String get()=synchronized(PushStore::class.java){prefs.getString("proof",null)?:ByteArray(32).also{SecureRandom().nextBytes(it)}.hex().also{check(prefs.edit().putString("proof",it).commit())}}
 fun proof()=JSONObject().put("installationId",installationId).put("installationSecret",secret)
 fun saveTarget(target:PushTarget){prefs.edit().putString("target",JSONObject().put("member",target.memberId).put("conversation",target.conversationId).put("message",target.messageId).put("notice",target.noticeId).toString()).commit()}
 fun target():PushTarget?=runCatching{JSONObject(prefs.getString("target",null)?:return null).let{PushTarget.parse(it.optString("member"),it.optString("conversation"),it.optString("message"),it.optString("notice"))}}.getOrNull()
 fun clearTarget(noticeId:String?=null){if(noticeId==null||target()?.noticeId==noticeId)prefs.edit().remove("target").commit()}
 fun rememberToken(token:String){prefs.edit().putString("token",token).commit();tokenChanged.value=token}
 fun token()=prefs.getString("token","").orEmpty()
 fun wantsNotifications()=prefs.getBoolean("wanted",false)
 fun wantNotifications(value:Boolean){prefs.edit().putBoolean("wanted",value).commit()}
 fun prompted()=prefs.getBoolean("prompted",false)
 fun markPrompted(){prefs.edit().putBoolean("prompted",true).commit()}
 fun queueRevocation(){prefs.edit().putString("revoke_binding",bindingRevision()).putBoolean("revoke",true).putBoolean("wanted",false).commit()}
 fun revokeProof()=proof().put("bindingRevision",prefs.getString("revoke_binding","").orEmpty())
 fun currentProof()=proof().put("bindingRevision",bindingRevision())
 fun mustRevoke()=prefs.getBoolean("revoke",false)
 fun revoked(revision:String){if(prefs.getString("revoke_binding","")==revision)prefs.edit().putBoolean("revoke",false).commit()}
 fun bindingRevision()=prefs.getString("binding","").orEmpty()
 fun bind(revision:String,memberId:String=""){prefs.edit().putString("binding",revision).putString("registered_member",memberId).commit();registrationChanged.value++}
 fun registeredFor(memberId:String)=bindingRevision().isNotBlank()&&prefs.getString("registered_member","")==memberId
 fun syncStatus()=prefs.getString("sync_status","").orEmpty()
 fun syncStatus(value:String){prefs.edit().putString("sync_status",value).commit()}
 companion object { internal val tokenChanged=MutableStateFlow("");internal val registrationChanged=MutableStateFlow(0) }
}

class HuaweiMessageService:HmsMessageService() {
 override fun onNewToken(token:String){if(token.isNotBlank()){PushStore(this).rememberToken(token);enqueuePushSync(this)}}
 override fun onTokenError(e:Exception){PushStore(this).syncStatus(pushRegistrationFailure("取得华为推送令牌",pushFailureCode(e)))}
 // Notification messages are displayed by the Huawei system channel even without our process.
 // We deliberately do not create a second local notification from a data callback.
}

fun pushTarget(intent:Intent?):PushTarget? {
 if(intent?.action!=PushTarget.ACTION)return null
 return runCatching{PushTarget.parse(intent.getStringExtra("zzdMember"),intent.getStringExtra("zzdConversation"),intent.getStringExtra("zzdMessage"),intent.getStringExtra("zzdNotice"))}.getOrNull()
}

fun createMentionChannel(context:Context) {
 val channel=NotificationChannel("zzd_mentions_v1","群聊@提醒",NotificationManager.IMPORTANCE_HIGH).apply{
  description="自在队全员群有人@你时提醒";enableVibration(true);lockscreenVisibility=android.app.Notification.VISIBILITY_PRIVATE
 }
 context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
}
fun notificationAllowed(context:Context):Boolean {
 val manager=context.getSystemService(NotificationManager::class.java)
 return NotificationManagerCompat.from(context).areNotificationsEnabled() && (manager.getNotificationChannel("zzd_mentions_v1")?.importance?:NotificationManager.IMPORTANCE_HIGH)!=NotificationManager.IMPORTANCE_NONE
}
suspend fun revokePush(api:ArchiveApi) {
 val store=PushStore(api.context);store.queueRevocation()
 enqueuePushSync(api.context)
 flushPushRevocation(api,store)
}
private suspend fun flushPushRevocation(api:ArchiveApi,store:PushStore){val proof=store.revokeProof();api.call("/push/devices/revoke","POST",proof);store.revoked(proof.getString("bindingRevision"))}
fun enqueuePushSync(context:Context) {
 val work=OneTimeWorkRequestBuilder<PushSyncWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
 WorkManager.getInstance(context).enqueueUniqueWork("zzd-push-device-sync",ExistingWorkPolicy.REPLACE,work)
}
class PushSyncWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
 override suspend fun doWork():Result {
  val store=PushStore(applicationContext);val api=ArchiveApi(applicationContext)
  return try {
   if(store.mustRevoke()){flushPushRevocation(api,store);return Result.success()}
   if(!store.wantsNotifications())return Result.success()
   if(!notificationAllowed(applicationContext)){if(store.bindingRevision().isNotBlank())api.call("/push/devices/revoke","POST",store.currentProof());store.syncStatus("通知权限已关闭，请到系统设置开启");return Result.success()}
   if(!pushSyncNeedsRegistration(true,true,store.bindingRevision())&&store.token().isNotBlank()){
    try{api.call("/push/devices/token","POST",store.proof().put("bindingRevision",store.bindingRevision()).put("token",store.token()));return Result.success()}
    catch(e:ApiFailure){if(e.status!=403)throw e}
   }
   if(!api.hasStoredSession()){store.syncStatus("请先打开自在队OA登录，才能完成推送登记");return Result.success()}
   val me=api.me()
   val registered=registerPushInstallation(api,me.id,store){store.syncStatus(it)}
   if(registered)Result.success()else if(retryPushRegistration(runAttemptCount))Result.retry()else Result.failure()
  }catch(e:CancellationException){throw e}catch(e:Exception){store.syncStatus(pushRegistrationFailure("后台推送登记",pushFailureCode(e)));if(e is ApiFailure&&e.status in listOf(400,401,403,409))Result.failure()else if(retryPushRegistration(runAttemptCount))Result.retry()else Result.failure()}
 }
}

private fun pushFailureCode(e:Exception)=when(e){is ApiException->e.statusCode.toString();is ApiFailure->e.code;else->e.javaClass.simpleName.uppercase().take(60)}
private suspend fun registerPushInstallation(api:ArchiveApi,memberId:String,store:PushStore,status:(String)->Unit):Boolean {
 if(!store.wantsNotifications()||!notificationAllowed(api.context))return false
 status("正在取得华为推送令牌")
 val completed=completePushRegistration(store::token,{withContext(Dispatchers.IO){HmsInstanceId.getInstance(api.context).getToken(BuildConfig.HUAWEI_APP_ID,"HCM")}.orEmpty()},{store.wantsNotifications()&&notificationAllowed(api.context)&&api.member?.id==memberId}){token->
 status("正在向服务器登记手机通知")
 val config=api.call("/push/status")
 if(!config.optBoolean("configured")||BuildConfig.HUAWEI_APP_ID.isBlank()||config.optString("appId")!=BuildConfig.HUAWEI_APP_ID)throw ApiFailure(409,"PUSH_CONFIGURATION_MISMATCH","推送应用配置不一致")
 val registered=api.call("/push/devices","POST",store.proof().put("provider","huawei").put("token",token).put("appId",BuildConfig.HUAWEI_APP_ID).put("notificationsAllowed",true))
 if(!store.wantsNotifications()||!notificationAllowed(api.context)){
  api.call("/push/devices/revoke","POST",store.proof().put("bindingRevision",registered.getString("bindingRevision")));return@completePushRegistration
 }
 store.bind(registered.getString("bindingRevision"),memberId);store.rememberToken(token)
 status("系统通知已登记 · 送达以手机实际接收为准")
 }
 if(!completed)status("正在等待华为推送令牌，后台将重试；尚未接通手机通知")
 return completed
}

/** Runs only for the current authenticated member. HMS token refresh is rebound on next foreground. */
class PushModel:androidx.lifecycle.ViewModel() {
 private val mutableStatus=MutableStateFlow("正在读取通知配置")
 val status=mutableStatus.asStateFlow()
 var configured by mutableStateOf(false);private set
 private val registrationLock=kotlinx.coroutines.sync.Mutex()
 fun readBackgroundStatus(context:Context){PushStore(context).syncStatus().takeIf{it.isNotBlank()}?.let{mutableStatus.value=it}}
 suspend fun refresh(api:ArchiveApi,memberId:String,allowed:Boolean) {
  if(!registrationLock.tryLock())return
  val store=PushStore(api.context)
  try {
   if(store.mustRevoke()){flushPushRevocation(api,store)}
   val config=api.call("/push/status");configured=config.optBoolean("configured")
   if(!configured||BuildConfig.HUAWEI_APP_ID.isBlank()){mutableStatus.value="华为系统推送：待配置";return}
   if(config.optString("appId")!=BuildConfig.HUAWEI_APP_ID){configured=false;mutableStatus.value="推送应用配置不一致，请更新安装包";return}
   if(!store.wantsNotifications()){mutableStatus.value="尚未开启系统通知";return}
   if(!allowed){api.call("/push/devices/revoke","POST",store.currentProof());mutableStatus.value="通知权限已关闭，请到系统设置开启";return}
   val registered=registerPushInstallation(api,memberId,store){mutableStatus.value=it;store.syncStatus(it)}
   if(!registered&&store.wantsNotifications())enqueuePushSync(api.context)
  }catch(e:CancellationException){throw e}catch(e:Exception){mutableStatus.value=pushRegistrationFailure(mutableStatus.value.takeIf{it.startsWith("正在")}?.removePrefix("正在")?:"推送登记",pushFailureCode(e));store.syncStatus(mutableStatus.value);if(store.wantsNotifications())enqueuePushSync(api.context)}finally{registrationLock.unlock()}
 }
}

@Composable fun PushPermissionPrompt(api:ArchiveApi,me:Member,model:PushModel) {
 val context=LocalContext.current;val store=remember{PushStore(context)};var open by remember{mutableStateOf(false)};val scope=rememberCoroutineScope()
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(granted)store.wantNotifications(true)else{store.queueRevocation();enqueuePushSync(context)};scope.launch{model.refresh(api,me.id,notificationAllowed(context))}}
 LaunchedEffect(model.configured){if(model.configured&&BuildConfig.HUAWEI_APP_ID.isNotBlank()&&!store.prompted()){open=true;store.markPrompted()}}
 if(open)AlertDialog(onDismissRequest={open=false},title={Text("开启群聊@提醒")},text={Text("允许后，锁屏或离开 APP 时也能收到“有人@我”；点击通知可定位到对应消息。")},confirmButton={TextButton({open=false;if(Build.VERSION.SDK_INT>=33&&androidx.core.content.ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)permission.launch(Manifest.permission.POST_NOTIFICATIONS)else{store.wantNotifications(true);scope.launch{model.refresh(api,me.id,notificationAllowed(context))}}}){Text("开启通知")}},dismissButton={TextButton({open=false}){Text("稍后")}})
}

@Composable fun PushPermissionControl(api:ArchiveApi,me:Member,model:PushModel) {
 val context=LocalContext.current;val active=foreground();var refresh by remember{mutableIntStateOf(0)};val scope=rememberCoroutineScope()
 val status by model.status.collectAsState()
 val token by PushStore.tokenChanged.collectAsState()
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(granted)PushStore(context).wantNotifications(true)else{PushStore(context).queueRevocation();enqueuePushSync(context)};refresh++}
 LaunchedEffect(active,refresh,token,me.id){if(active){createMentionChannel(context);model.refresh(api,me.id,notificationAllowed(context))}}
 LaunchedEffect(active,me.id){if(active)while(true){delay(1000);if(PushStore(context).wantsNotifications()&&notificationAllowed(context))model.readBackgroundStatus(context)}}
 PageCard("消息通知"){
  Text(status)
  Text("群聊@提醒与订阅的版本更新会通过系统通知提醒；须完成手机登记才能接收。")
  Button({
   createMentionChannel(context)
   if(Build.VERSION.SDK_INT>=33&&androidx.core.content.ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)permission.launch(Manifest.permission.POST_NOTIFICATIONS)
   else{PushStore(context).wantNotifications(true);refresh++}
  },enabled=model.configured&&BuildConfig.HUAWEI_APP_ID.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("开启系统通知")}
  OutlinedButton({scope.launch{model.refresh(api,me.id,notificationAllowed(context))}},modifier=Modifier.fillMaxWidth()){Text("重试登记")}
  OutlinedButton({
   createMentionChannel(context)
   val notice=androidx.core.app.NotificationCompat.Builder(context,"zzd_mentions_v1").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("自在队OA · 本机通知测试").setContentText("仅检查系统显示权限，不代表云端推送已接通。").setAutoCancel(true).build()
   if(notificationAllowed(context))NotificationManagerCompat.from(context).notify(90222,notice)
  },modifier=Modifier.fillMaxWidth()){Text("测试本机通知")}
  OutlinedButton({context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,context.packageName))},modifier=Modifier.fillMaxWidth()){Text("系统通知设置")}
  OutlinedButton({scope.launch{try{revokePush(api)}catch(e:CancellationException){throw e}catch(_:Exception){}finally{refresh++}}},modifier=Modifier.fillMaxWidth()){Text("关闭本机推送")}
 }
}
