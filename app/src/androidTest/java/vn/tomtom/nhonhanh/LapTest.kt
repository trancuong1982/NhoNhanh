package vn.tomtom.nhonhanh

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** App thật, không qua khung kiểm thử Compose: gõ dở rồi bị thông báo kéo sang ghi nhớ khác, đóng app, lặp nhiều lần. Chạy riêng với -e lap N. */
@RunWith(AndroidJUnit4::class)
class LapTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app get() = ins.targetContext.applicationContext as App
    private fun tim(n: AccessibilityNodeInfo?, f: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? { if (n == null) return null; if (f(n)) return n; for (i in 0 until n.childCount) tim(n.getChild(i), f)?.let { return it }; return null }
    private fun cho(ten: String, f: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo { val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < 20_000) { tim(ins.uiAutomation.tren(), f)?.let { return it }; Thread.sleep(30) }; throw AssertionError("chờ $ten không thấy; trên cùng ${chu(ins.uiAutomation.rootInActiveWindow).take(14)}; cửa sổ ${ins.uiAutomation.rootInActiveWindow?.packageName}; lưu ${app.saves.value.keys}; nháp ${runBlocking { app.repo.dao.drafts().first().map { it.note.body } }}; luồng chính ${(1..12).map { Thread.sleep(120); android.os.Looper.getMainLooper().thread.stackTrace.filter { e -> e.className.startsWith("vn.") || e.className.startsWith("androidx.compose.runtime") || e.className.contains("coroutines") || e.methodName == "nativePollOnce" }.take(3).joinToString("<") { it.className.substringAfterLast('.') + "." + it.methodName + ":" + it.lineNumber } }.groupingBy { it }.eachCount()} ${android.os.Looper.getMainLooper().thread.stackTrace.take(9).joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName + ":" + it.lineNumber }}") }
    private fun chu(n: AccessibilityNodeInfo?): List<String> = if (n == null) emptyList() else listOfNotNull((n.text ?: n.contentDescription)?.toString()) + (0 until n.childCount).flatMap { chu(n.getChild(it)) }
    private fun y(u: String) = Intent(Intent.ACTION_VIEW, Uri.parse(u), app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    @Test fun goDoRoiBiKeoSangManKhac() {
        val n = InstrumentationRegistry.getArguments().getString("lap")?.toInt() ?: 0; Assume.assumeTrue(n > 0)
        val a = runBlocking { app.repo.newDraft().also { app.repo.save(it, "", "ghi nhớ được nhắc") } }
        repeat(n) { i ->
            ActivityScenario.launch<MainActivity>(y("nhonhanh://lam/note")).use { s ->
                val o = cho("ô nhập $i") { it.isEditable }; Thread.sleep(150)
                assertTrue(o.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "chữ dở $i") }))
                Thread.sleep((i % 9) * 15L)
                s.onActivity { it.startActivity(y("nhonhanh://note/$a")) }
                cho("ghi nhớ $i") { it.text?.contains("ghi nhớ được nhắc") == true }
                val t = System.currentTimeMillis(); while (runBlocking { app.repo.dao.drafts().first() }.none { it.note.body == "chữ dở $i" }) { if (System.currentTimeMillis() - t > 5000) fail("mất chữ dở lần $i"); Thread.sleep(20) }
            }
            runBlocking { app.repo.dao.drafts().first().forEach { app.repo.discard(it.note.id) } }
        }
        runBlocking { app.repo.purge(a) }
        android.util.Log.i("NNDO", "LAP APP THAT $n lan: dat")
    }
}
