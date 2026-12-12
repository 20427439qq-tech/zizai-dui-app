package cn.goodsilk.zzdoa

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.UUID

internal fun uploadDiagnosticKind(file: DraftFile): String? = when {
    file.name.substringAfterLast('.', "").lowercase() in setOf("m4a", "mp3", "wav", "aac", "amr", "ogg", "opus", "flac") -> "audio"
    file.name.substringAfterLast('.', "").lowercase() in setOf("mp4", "mov", "m4v", "webm") -> "video"
    file.mime.startsWith("audio/") -> "audio"
    localMediaKind(file) == "video" -> "video"
    else -> null
}

internal class MediaUploadDiagnostic(
    private val context: Context,
    private val owner: String,
    private val lane: String,
    private val mediaKind: String,
    sourceBytes: Long,
) {
    private var stage = "prepare"
    private var started = SystemClock.elapsedRealtime()
    private val startedAt = System.currentTimeMillis().coerceAtLeast(0)
    private val network = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = manager?.getNetworkCapabilities(manager.activeNetwork)
        when {
            capabilities == null -> "offline"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            else -> "other"
        }
    }.getOrDefault("unknown")
    private val stages = JSONObject()
    var attachmentId: String? = null
    var bytes = sourceBytes

    fun phase(next: String) {
        if (stage == next) return
        recordPhase()
        stage = next
    }

    private fun recordPhase() {
        val now = SystemClock.elapsedRealtime()
        stages.put(stage, (stages.optLong(stage) + now - started).coerceIn(0, 86_400_000))
        started = now
    }

    fun finish(error: Throwable?) {
        runCatching {
            recordPhase()
            val result = when (error) {
                null -> "ok"
                is TimeoutCancellationException, is SocketTimeoutException -> "timeout"
                is CancellationException -> "cancelled"
                is FileNotFoundException -> "local_error"
                is IOException -> "network"
                is ApiFailure -> if (error.status in 400..599) "http_${error.status}" else "local_error"
                else -> "local_error"
            }
            val report = JSONObject().put("id", UUID.randomUUID().toString())
                .put("attachmentId", attachmentId ?: JSONObject.NULL)
                .put("lane", lane).put("build", BuildConfig.VERSION_CODE)
                .put("mediaKind", mediaKind)
                .put("bytes", bytes.coerceIn(0, 536_870_912))
                .put("result", result).put("stages", stages)
                .put("startedAt", startedAt).put("network", network)
            val work = OneTimeWorkRequestBuilder<VideoUploadDiagnosticWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf("owner" to owner, "report" to report.toString()))
                .build()
            WorkManager.getInstance(context.applicationContext).enqueue(work)
        }
    }
}

internal suspend fun <T> traceMediaUpload(
    diagnostic: MediaUploadDiagnostic?,
    upload: suspend () -> T,
): T {
    var error: Throwable? = null
    try {
        return upload()
    } catch (failure: Throwable) {
        error = failure
        throw failure
    } finally {
        diagnostic?.finish(error)
    }
}

// Keep this class name for work enqueued by earlier releases.
class VideoUploadDiagnosticWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val owner = inputData.getString("owner") ?: return Result.failure()
        val report = inputData.getString("report") ?: return Result.failure()
        val api = ArchiveApi(applicationContext)
        if (!api.hasStoredSession()) return Result.success()
        return try {
            if (api.me().id != owner) return Result.success()
            val ack = api.call("/mobile/video-upload-diagnostics", "POST", JSONObject(report))
            if (ack.optBoolean("ok")) Result.success() else Result.failure()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val retryable = error is IOException ||
                error is ApiFailure && (error.status in 500..599 || error.status in setOf(408, 429))
            if (retryable && runAttemptCount < 6) Result.retry() else Result.failure()
        }
    }
}
