package cn.goodsilk.zzdoa
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
/** Synthetic menu/cache verification only; no production requests or messages. */
class ChatRecallAcceptanceTest:InstrumentationTestCase(){
 private var activity:MainActivity?=null
 private fun tree(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap{n.getChild(it)?.let(::tree).orEmpty()}
 private fun nodes():List<AccessibilityNodeInfo>{if(Build.VERSION.SDK_INT>=33)instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.rootInActiveWindow?.let(::tree).orEmpty().filter{it.isVisibleToUser}}
 private fun render(allowed:Boolean){val c=instrumentation.targetContext;ArchiveApi(c).clearSession();activity=instrumentation.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity;instrumentation.runOnMainSync{activity!!.setContent{ZzdTheme{ChatMessageActionMenu({},{},canRecall=allowed)}}};instrumentation.waitForIdleSync();for(n in 0 until 100){if(nodes().any{it.contentDescription?.toString()=="消息操作菜单"})break;SystemClock.sleep(100)};assertTrue("Menu never appeared",nodes().any{it.contentDescription?.toString()=="消息操作菜单"})}
 fun testRecallAppearsOnlyForEligibleOwnMessage(){render(true);val f=File(instrumentation.targetContext.getExternalFilesDir(null),"test-evidence/recall-menu.png");f.parentFile!!.mkdirs();f.outputStream().use{instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};assertTrue("Visible nodes: "+nodes().joinToString{it.text?.toString().orEmpty()+it.contentDescription?.toString().orEmpty()},nodes().any{it.text?.toString()=="撤回"})}
 fun testRecallIsHiddenForOtherPeopleAndExpiredMessages(){render(false);assertFalse(nodes().any{it.text?.toString()=="撤回"})}
 fun testCachedMediaAndQuotedTextAreRemovedEvenOutsideTheLatestWindow(){val source=JSONObject().put("messageId","one").put("senderName","合成队友").put("text","旧原文").put("attachments",JSONArray().put(JSONObject().put("id","file"))).put("financeExpense",JSONObject().put("amount",100));val quoted=JSONObject().put("messageId","two").put("text","合成回复").put("reply",JSONObject().put("messageId","one").put("text","旧原文"));val rows=applyChatRecalls(listOf(source,quoted),JSONArray().put(JSONObject().put("messageId","one").put("recalledAt","2026-10-21T13:00:00Z")));assertEquals(2,rows.size);assertEquals(0,rows[0].getJSONArray("attachments").length());assertTrue(rows[0].isNull("financeExpense"));assertEquals("原消息已撤回",rows[1].getJSONObject("reply").getString("text"));assertFalse(rows[0].toString().contains("旧原文"));assertEquals("旧原文",source.getString("text"))}
 override fun tearDown(){activity?.finish();super.tearDown()}
}
