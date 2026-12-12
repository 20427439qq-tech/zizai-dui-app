package cn.goodsilk.zzdoa

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApkTransferTest {
    @get:Rule val files = TemporaryFolder()
    private val client = OkHttpClient()

    @Test fun interruptedDownloadResumesFromSavedOffset() {
        MockWebServer().use { server ->
            val payload = "x".repeat(64 * 1024)
            val part = files.newFile()
            val release = release(server, payload)
            server.enqueue(MockResponse().setBody(payload).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
            assertThrows(IOException::class.java) { transfer(release, part) }
            val offset = part.length().toInt()
            check(offset in 1 until payload.length)
            server.takeRequest()
            server.enqueue(MockResponse().setResponseCode(206)
                .setHeader("Content-Range", "bytes $offset-${payload.lastIndex}/${payload.length}")
                .setBody(payload.substring(offset)))
            transfer(release, part)
            val request = server.takeRequest()
            assertEquals("bytes=$offset-", request.getHeader("Range"))
            assertEquals("\"${release.sha}\"", request.getHeader("If-Range"))
            assertEquals(payload, part.readText())
        }
    }

    @Test fun fullResponseReplacesPartialFileAndIncorrectRangeClearsIt() {
        MockWebServer().use { server ->
            val part = files.newFile().apply { writeText("old") }
            val release = release(server, "original")
            server.enqueue(MockResponse().setBody("original"))
            transfer(release, part)
            assertEquals("original", part.readText())

            part.writeText("ori")
            server.enqueue(MockResponse().setResponseCode(206)
                .setHeader("Content-Range", "bytes 4-7/8").setBody("inal"))
            assertThrows(IllegalStateException::class.java) { transfer(release, part) }
            assertEquals(false, part.exists())
        }
    }

    private fun transfer(release: AppRelease, part: File) = runBlocking {
        downloadApk(client, release, part) {}
    }

    private fun release(server: MockWebServer, data: String) =
        AppRelease(109, "0.10.54", emptyList(), data.length.toLong(),
            UpdatePolicy.digest(data.toByteArray()), server.url("/apk").toString(), "")
}
