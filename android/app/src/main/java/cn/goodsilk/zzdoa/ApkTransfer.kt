package cn.goodsilk.zzdoa

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

internal suspend fun downloadApk(
    client: OkHttpClient,
    release: AppRelease,
    part: File,
    onProgress: (Int) -> Unit,
) {
    if (part.length() > release.bytes) part.delete()
    if (part.length() == release.bytes) return

    val start = part.length()
    val request = Request.Builder().url(release.url).header("Accept-Encoding", "identity")
    if (start > 0L) {
        request.header("Range", "bytes=$start-")
        request.header("If-Range", "\"${release.sha}\"")
    }

    try {
        client.newCall(request.build()).execute().use { response ->
            if (response.code in 500..599 || response.code == 429) {
                throw IOException("安装包下载暂时失败，请重试")
            }
            val resuming = start > 0 && response.code == 206
            check(response.code == 200 || resuming) { "安装包下载失败，请重试" }
            if (resuming) {
                check(response.header("Content-Range") == "bytes $start-${release.bytes - 1}/${release.bytes}") {
                    "续传位置不符，请重新下载"
                }
            }

            val body = response.body ?: error("安装包为空")
            var total = if (resuming) start else 0L
            if (body.contentLength() >= 0) {
                check(body.contentLength() == release.bytes - total) { "安装包大小不符" }
            }
            onProgress((total * 100 / release.bytes).toInt())
            body.byteStream().use { input ->
                FileOutputStream(part, resuming).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        check(total <= release.bytes) { "安装包大小不符" }
                        output.write(buffer, 0, count)
                        onProgress((total * 100 / release.bytes).toInt())
                    }
                }
            }
            if (total != release.bytes) throw IOException("下载中断，请重试")
        }
    } catch (failure: IllegalStateException) {
        part.delete()
        throw failure
    }
}
