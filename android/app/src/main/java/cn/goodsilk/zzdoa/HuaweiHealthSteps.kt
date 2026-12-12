package cn.goodsilk.zzdoa

import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.huawei.hmf.tasks.Task
import com.huawei.hms.common.ApiException
import com.huawei.hms.hihealth.HuaweiHiHealth
import com.huawei.hms.hihealth.data.DataType
import com.huawei.hms.hihealth.data.Field
import com.huawei.hms.hihealth.data.Scopes
import com.huawei.hms.hihealth.options.ReadOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal val huaweiHealthPhone: Boolean
    get() = Build.MANUFACTURER.equals("HUAWEI", ignoreCase = true)

private const val SOURCE = "huawei_health"
private const val ROUTE = "/checkins/health-steps"
private const val HEALTH_TAG = "ZzdHuaweiHealth"
internal const val HEALTH_STEP_GOAL = 10_000

internal data class HuaweiStepReading(val date: String, val count: Int, val localOnly: Boolean)

private fun healthAuthorizationError(code: Int?): String {
    val message = when (code) {
        50033, 50034, 50038 -> "请打开华为运动健康，登录华为账号并确认运动健康已更新。"
        50037 -> "请在华为运动健康「我的 → 隐私管理」中开启「华为运动健康服务」，再回来同步。"
        6003, 907135702 -> "华为未通过应用签名校验，请联系管理员。"
        6004, 6005, 907135701, 50010 -> "华为未开放此应用的步数读取权限，请联系管理员。"
        50030, 907135704 -> "华为授权网络连接失败，请检查网络后重试。"
        null -> "未收到华为授权结果。请先打开运动健康并登录，然后重试。"
        else -> "华为运动健康授权未完成，请重试。"
    }
    return if (code == null) message else "$message（$code）"
}

private fun localDisplayWindow(checkins: JSONObject): JSONObject? {
    val date = LocalDate.parse(checkins.getString("date"))
    val zoneId = checkins.optJSONObject("assignmentClock")?.optString("zoneId", "Asia/Shanghai") ?: "Asia/Shanghai"
    val start = date.atStartOfDay(ZoneId.of(zoneId)).toInstant()
    val now = Instant.parse(checkins.getString("serverTime"))
    if (now <= start) return null
    return JSONObject().put("date", date.toString()).put("startAt", start.toString()).put("throughAt", now.toString())
}

private suspend fun <T> Task<T>.awaitHealth(): T = suspendCancellableCoroutine { result ->
    addOnSuccessListener { if (result.isActive) result.resume(it) }
    addOnFailureListener { if (result.isActive) result.resumeWithException(it) }
}

internal class HuaweiHealthSync(
    val available: Boolean,
    val busy: Boolean,
    val error: String,
    val reading: HuaweiStepReading? = null,
    val request: () -> Unit,
)

@Composable
internal fun rememberHuaweiHealthSync(api: ArchiveApi, owner: String, enabled: Boolean, active: Boolean, onSynced: () -> Unit): HuaweiHealthSync {
    val context = LocalContext.current
    val host = context.hostActivity()
    val scope = rememberCoroutineScope()
    val notifySynced by rememberUpdatedState(onSynced)
    val available = enabled && huaweiHealthPhone && host != null
    val prefs = remember { context.getSharedPreferences("step-read-consent", 0) }
    var connected by remember(owner) { mutableStateOf(prefs.getBoolean(owner, false)) }
    var busy by remember(owner) { mutableStateOf(false) }
    var authorizing by rememberSaveable(owner) { mutableStateOf(false) }
    var error by rememberSaveable(owner) { mutableStateOf("") }
    var reading by remember(owner) { mutableStateOf<HuaweiStepReading?>(null) }

    suspend fun sync(manual: Boolean) {
        if (!available || busy) return
        busy = true
        try {
            val (settings, localOnly) = try {
                api.call("$ROUTE?source=$SOURCE") to false
            } catch (error: ApiFailure) {
                if (error.status != 404) throw error
                JSONObject().put("displayWindow", localDisplayWindow(api.call("/checkins"))) to true
            }
            val controller = HuaweiHiHealth.getDataController(requireNotNull(host))
            suspend fun readSteps(window: JSONObject): Int? {
                val start = Instant.parse(window.getString("startAt")).toEpochMilli()
                val end = Instant.parse(window.getString("throughAt")).toEpochMilli()
                val request = ReadOptions.Builder()
                    .setTimeRange(start, end, TimeUnit.MILLISECONDS)
                    .polymerize(DataType.DT_CONTINUOUS_STEPS_DELTA, DataType.DT_CONTINUOUS_STEPS_TOTAL)
                    .groupByTime(1, TimeUnit.DAYS)
                    .build()
                val reply = controller.read(request).awaitHealth()
                val points = reply.groups.flatMap { group -> group.sampleSets.flatMap { it.samplePoints } }
                return points.singleOrNull()?.getFieldValue(Field.FIELD_STEPS)
                    ?.takeIf { it.isSet }?.asIntValue()?.takeIf { it in 0..1_000_000 }
            }
            val display = settings.optJSONObject("displayWindow")
            val displayedSteps = display?.let { readSteps(it) }
            coroutineContext.ensureActive()
            if (api.member?.id != owner) return
            reading = if (display != null && displayedSteps != null) {
                HuaweiStepReading(display.getString("date"), displayedSteps, localOnly)
            } else null
            val linkedSource = settings.optString("linkedSource", "")
            val windows = if (manual || settings.isNull("linkedSource") || linkedSource == SOURCE) {
                jsonRows(settings.optJSONArray("windows"))
            } else emptyList()
            var synced = false
            for (w in windows) {
                val isDisplayWindow = display != null && w.getString("date") == display.getString("date") &&
                    w.getString("throughAt") == display.getString("throughAt")
                val steps = (if (isDisplayWindow) displayedSteps else readSteps(w)) ?: continue
                coroutineContext.ensureActive()
                if (api.member?.id != owner) return
                api.call(ROUTE, "POST", JSONObject()
                    .put("source", SOURCE).put("date", w.getString("date"))
                    .put("startAt", w.getString("startAt")).put("throughAt", w.getString("throughAt"))
                    .put("steps", steps))
                synced = true
            }
            if ((synced || displayedSteps != null) && !connected) {
                prefs.edit().putBoolean(owner, true).apply()
                connected = true
            }
            error = if (display != null && displayedSteps == null) "请检查运动健康中的步数权限和云同步。" else ""
            if (synced) notifySynced()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = when (e) {
                is ApiFailure -> friendly(e)
                is ApiException -> healthAuthorizationError(e.statusCode)
                else -> "无法读取运动健康步数，请检查华为账号和步数授权。"
            }
        } finally {
            busy = false
        }
    }

    val signIn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        authorizing = false
        val authorization = result.data?.let { data ->
            runCatching { HuaweiHiHealth.getSettingController(requireNotNull(host))
                .parseHealthKitAuthResultFromIntent(data) }.getOrNull()
        }
        if (authorization?.isSuccess == true) {
            error = ""
            scope.launch { sync(true) }
        } else {
            val code = authorization?.errorCode
            Log.w(HEALTH_TAG, "Authorization incomplete: activityResult=${result.resultCode}, healthCode=$code")
            error = healthAuthorizationError(code)
        }
    }

    suspend fun hasHealthAuthorization(): Boolean {
        return try {
            HuaweiHiHealth.getSettingController(requireNotNull(host)).getHealthAppAuthorization().awaitHealth() == true
        } catch (e: ApiException) {
            if (e.statusCode == 50037) false else throw e
        }
    }
    LaunchedEffect(owner, available, active, connected) {
        if (available && active && connected) {
            while (true) {
                sync(false)
                kotlinx.coroutines.delay(60_000)
            }
        }
    }
    return HuaweiHealthSync(available, busy || authorizing, error, reading) {
        if (available && !busy && !authorizing) {
            if (BuildConfig.HUAWEI_APP_ID.isBlank()) {
                error = "此安装包未配置华为运动健康应用"
            } else {
                scope.launch {
                    authorizing = true
                    error = ""
                    var awaitingResult = false
                    try {
                        val settings = HuaweiHiHealth.getSettingController(requireNotNull(host))
                        val authorized = connected && hasHealthAuthorization()
                        if (authorized) sync(true)
                        else {
                            signIn.launch(settings.requestAuthorizationIntent(arrayOf(Scopes.HEALTHKIT_STEP_READ), true))
                            awaitingResult = true
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ApiFailure) {
                        error = friendly(e)
                    } catch (e: ApiException) {
                        Log.w(HEALTH_TAG, "Authorization could not start: healthCode=${e.statusCode}")
                        error = healthAuthorizationError(e.statusCode)
                    } catch (_: Exception) {
                        error = "无法打开华为授权，请确认已安装 HMS Core 和运动健康"
                    } finally {
                        if (!awaitingResult) authorizing = false
                    }
                }
            }
        }
    }
}
