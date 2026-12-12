package cn.goodsilk.zzdoa

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.content.FileProvider
import java.io.File
import org.json.JSONObject

/** Catches upload actions clipped by system bars in the full-screen steps dialog. */
class StepsPhotoInsetsAcceptanceTest : InstrumentationTestCase() {
 private val context get() = instrumentation.targetContext
 private var activity: MainActivity? = null
 private var originalFontScale = 1f
 override fun setUp() {
  super.setUp()
  originalFontScale = android.provider.Settings.System.getFloat(context.contentResolver, "font_scale", 1f)
 }
 private fun setFontScale(scale: Float) {
  android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("settings put system font_scale $scale")).use { it.readBytes() }
  SystemClock.sleep(500)
 }
 private fun descendants(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
  listOf(node) + (0 until node.childCount).flatMap { node.getChild(it)?.let(::descendants).orEmpty() }
 private fun nodes(): List<AccessibilityNodeInfo> {
  if (Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.clearCache()
  return instrumentation.uiAutomation.rootInActiveWindow?.let(::descendants).orEmpty()
 }
 private fun await(label: String): AccessibilityNodeInfo {
  repeat(100) {
   nodes().lastOrNull { it.text?.toString() == label && it.isVisibleToUser }?.let { return it }
   SystemClock.sleep(100)
  }
  throw AssertionError("Missing action: $label")
 }
 private fun exercise(qualified: Boolean, fontScale: Float, selectedPhoto: Boolean = false) {
  setFontScale(fontScale)
  val owner = Member("synthetic-step-insets", "98", "合成布局验收", true)
  if (selectedPhoto) {
   val photo = File(context.filesDir, "captures/step-insets-fixture.png").apply { parentFile!!.mkdirs() }
   val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
   photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
   DraftStore(context).attach(owner.id, "2026-12-09", "steps", FileProvider.getUriForFile(context, context.packageName + ".files", photo))
  }
  activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
   .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
  instrumentation.runOnMainSync {
   activity!!.setContent {
    ZzdTheme {
      StepsPhotoPage(ArchiveApi(context), owner, "2026-12-09", false,
       readRecord = { JSONObject().put("qualified", qualified).put("steps", 11376).put("items", org.json.JSONArray()) }) {}
    }
   }
  }
  val label = if (selectedPhoto) "保存照片" else if (qualified) "补充照片" else "上传照片"
  assertEquals(fontScale, activity!!.resources.configuration.fontScale, 0.01f)
  await(label); SystemClock.sleep(400)
  var action: AccessibilityNodeInfo = await(label)
  while (!action.isClickable && action.parent != null) action = action.parent
  val rect = Rect().also(action::getBoundsInScreen)
  var safeBottom = 0
  var safeTop = 0
  instrumentation.runOnMainSync {
   val view = activity!!.window.decorView
   val bars = ViewCompat.getRootWindowInsets(view)!!.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars())
   safeBottom = view.height - bars.bottom
   safeTop = bars.top
  }
  val out = File(context.getExternalFilesDir(null), "steps-insets-evidence").apply { mkdirs() }
  val name = "steps-${if(selectedPhoto) "save" else if(qualified) "qualified" else "upload"}-$fontScale"
  File(out, "$name.png").outputStream().use {
   instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
  }
  File(out, "$name.json").writeText(JSONObject().put("button", rect.toShortString())
   .put("safeTop", safeTop).put("safeBottom", safeBottom).put("fontScale", fontScale)
   .put("density", context.resources.displayMetrics.density).toString())
  assertTrue("$label enabled", action.isEnabled)
  assertTrue("$label above system navigation: $rect / $safeBottom", rect.bottom <= safeBottom)
  assertTrue("$label minimum touch height: $rect", rect.height() >= 48 * context.resources.displayMetrics.density - 1)
  val back = Rect().also(await("返回")::getBoundsInScreen)
  assertTrue("Back action below status bar: $back / $safeTop", back.top >= safeTop)
 }
 fun testQualifiedNormalFont() = exercise(true, 1f)
 fun testQualifiedLargeFont() = exercise(true, 1.5f)
 fun testUploadLargeFont() = exercise(false, 2f)
 fun testSaveLargeFont() = exercise(false, 2f, true)
 override fun tearDown() {
  activity?.let { a -> instrumentation.runOnMainSync { a.finish() } }
  val store = DraftStore(context)
  store.forTask("synthetic-step-insets", "2026-12-09", "steps")?.let(store::discard)
  File(context.filesDir, "captures/step-insets-fixture.png").delete()
  setFontScale(originalFontScale)
  super.tearDown()
 }
}
