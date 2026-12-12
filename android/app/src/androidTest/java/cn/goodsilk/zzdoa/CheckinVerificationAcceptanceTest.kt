package cn.goodsilk.zzdoa

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.*
import java.io.File

class CheckinVerificationAcceptanceTest: InstrumentationTestCase() {
    private var activity: MainActivity? = null
    private fun tree(n: AccessibilityNodeInfo): List<AccessibilityNodeInfo> = listOf(n) + (0 until n.childCount).flatMap { n.getChild(it)?.let(::tree).orEmpty() }
    private fun nodes(): List<AccessibilityNodeInfo> { instrumentation.uiAutomation.clearCache(); return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter { it.isVisibleToUser } }
    fun testUploadedQualifiedInvalidAndPendingRemainDistinct() {
        val c = instrumentation.targetContext
        val types = listOf("work_plan", "steps", "scripture_copy", "video_diary", "chant_audio")
        val data = JSONObject().put("date", "2026-11-19").put("serverTime", "2026-11-19T10:00:00Z").put("deadline", "2026-11-19T14:00:00Z")
            .put("items", JSONArray(types.map { type ->
                val state = if (type in listOf("steps", "video_diary")) "failed" else if(type == "scripture_copy") "processing" else "passed"
                JSONObject().put("type", type).put("status", if(state == "failed") "invalid" else if(state == "processing") "pending" else "on_time")
                    .put("canWithdraw",true).put("withdrawRevision","a".repeat(64))
                    .put("submissionId", "synthetic-assignment").put("verification", JSONObject().put("status",state).put("reason", if(type == "steps") "截图显示 9,999 步，未达到 10,000 步" else if(type == "video_diary") "视频转写文字与本人此前的视频日记高度重复，请上传新的日记" else "当日日期与本人信息核验通过"))
            }))
        val client = ArchiveApi(c)
        ArchiveApi::class.java.getDeclaredField("client").apply { isAccessible = true }.set(client, OkHttpClient.Builder().addInterceptor { chain ->
            check(chain.request().url.encodedPath == "/api/v1/checkins") { "Unexpected network call in synthetic UI test" }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(data.toString().toResponseBody("application/json".toMediaType())).build()
        }.build())
        activity = instrumentation.startActivitySync(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
        val catalog=Catalog(emptyList(),Rules.types,java.time.LocalDate.parse("2026-11-19"))
        instrumentation.runOnMainSync { activity!!.setContent { ZzdTheme { CheckinHome(client,Member("synthetic-verification","09","合成队员",true),catalog,false,Capabilities(),{}, {}) } } }
        repeat(100) { if(nodes().none{it.text?.toString()=="合格 2 / 5 · 待更正 2 项"})SystemClock.sleep(100) }
        assertTrue(nodes().any { it.text?.toString()=="合格 2 / 5 · 待更正 2 项" })
        assertTrue(nodes().any { it.contentDescription?.toString()=="核验通过" })
        assertTrue(nodes().any { it.contentDescription?.toString()=="核验未通过" })
        assertTrue(nodes().any { it.text?.toString()=="重交" })
        assertTrue(nodes().any { it.text?.toString()=="撤回" })
        val folder=File(c.getExternalFilesDir(null),"checkin-verification-evidence").apply { mkdirs() }
        File(folder,"screen.png").outputStream().use { instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it) }
        File(folder,"nodes.txt").writeText(nodes().joinToString("\n"){"${it.text}|${it.contentDescription}"})
    }
    override fun tearDown() { activity?.let { instrumentation.runOnMainSync { it.finish() } }; super.tearDown() }
}
