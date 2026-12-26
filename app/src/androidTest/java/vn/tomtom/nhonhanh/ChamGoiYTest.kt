package vn.tomtom.nhonhanh

import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.core.Form
import vn.tomtom.nhonhanh.ui.*

/** Chạm gợi ý của một ô ngay lúc bàn phím đang mở. Chạm trúng gợi ý mà ô không được điền mới là lỗi của app; chạm ra ngoài vì gợi ý vừa dời chỗ thì chỉ đếm. */
@RunWith(AndroidJUnit4::class)
class ChamGoiYTest {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App
    private val lan = InstrumentationRegistry.getArguments().getString("lap")?.toInt() ?: 14
    /** Chỗ của gợi ý đúng tại lúc cú chạm tới, đọc trên luồng chính. */
    private fun cho(v: View): String { fun goc(x: View): List<RootForTest> = (if (x is RootForTest) listOf(x) else emptyList()) + (if (x is ViewGroup) (0 until x.childCount).flatMap { goc(x.getChildAt(it)) } else emptyList())
        return goc(v).flatMap { it.semanticsOwner.getAllSemanticsNodes(true) }.firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { "Gợi ý: QW778899" in it.text } == true }?.boundsInRoot?.let { "${it.top.toInt()}..${it.bottom.toInt()}" } ?: "khong con" }

    @Test fun chamTrungGoiYLaPhaiDien() {
        var nhap by mutableStateOf(""); val ghi = java.util.Collections.synchronizedList(ArrayList<Pair<Int, String>>())
        ui.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(ui.activity.window, false) }
        ui.moManThat { NhoTheme { Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Press || e.type == PointerEventType.Release) ghi += e.changes[0].position.y.toInt() to cho(ui.activity.window.decorView) } } }) { if (nhap.isNotEmpty()) key(nhap) { Editor(app, nhap, onSaved = {}, onClose = {}) } } } }
        var an = 0; var truot = 0; var mat = 0
        for (i in 0 until lan) {
            ui.runOnUiThread { WindowCompat.getInsetsController(ui.activity.window, ui.activity.window.decorView).hide(WindowInsetsCompat.Type.ime()) }; Thread.sleep(400)
            val d = runBlocking { app.repo.newDraft(body = "Phiếu bảo hành, serial QW778899").also { app.repo.form(it, Form.WARRANTY) } }; nhap = d
            ui.waitUntil(15_000) { ui.onAllNodesWithText("Gợi ý: QW778899").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Thiết bị").performScrollTo().performTextInput("lần $i"); Thread.sleep((i % 14) * 45L); ghi.clear(); ui.onNodeWithText("Gợi ý: QW778899").performScrollTo().performClick()
            val het = System.currentTimeMillis() + 2000; var ok = false; while (!ok && System.currentTimeMillis() < het) { ok = runBlocking { app.repo.dao.fields(d).any { it.key == "serial" && it.value == "QW778899" } }; Thread.sleep(20) }
            // "0..0" nghĩa là gợi ý đang bị bàn phím che hẳn: cú chạm không hề trúng nó.
            val l = ghi.toList(); val trung = l.size == 2 && l.all { (y, b) -> Regex("(-?\\d+)\\.\\.(-?\\d+)").matchEntire(b)?.let { val (t, d2) = it.destructured; d2.toInt() > t.toInt() && y in t.toInt()..d2.toInt() } == true }
            if (ok) an++ else if (trung) mat++ else truot++
            if (!ok) Log.i("NNDO", "CHAM GOI Y lan $i ${if (trung) "TRUNG MA MAT" else "truot"} $l")
            runBlocking { app.repo.purge(d) }
        }
        Log.i("NNDO", "CHAM GOI Y TONG: an=$an, truot=$truot, trung ma mat=$mat"); Assert.assertEquals("trúng gợi ý mà ô không được điền", 0, mat); Assert.assertTrue("quá ít cú chạm trúng: $an", an >= lan / 2)
    }
}
