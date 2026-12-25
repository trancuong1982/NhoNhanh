package vn.tomtom.nhonhanh

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.ui.*

@RunWith(AndroidJUnit4::class)
class ChamLuuTest {
    // Chạm đúng lúc nút đang trượt, ở 14 thời điểm khác nhau. Chạm hụt vì nút vừa dời chỗ là chuyện của tọa độ; trúng nút mà không lưu mới là lỗi của app.
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private fun chay(that: Boolean) {
        var nhap by mutableStateOf(""); val ghi = java.util.Collections.synchronizedList(ArrayList<String>())
        fun nut(): Pair<Int, Int> { val v = ui.activity.window.decorView; val i = ViewCompat.getRootWindowInsets(v)!!; val d = v.resources.displayMetrics.density
            val b = v.height - maxOf(i.getInsets(WindowInsetsCompat.Type.ime()).bottom, i.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom) - (12 * d).toInt(); return (b - 56 * d).toInt() to b }
        ui.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(ui.activity.window, false) }
        ui.moManThat { NhoTheme { Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.type == PointerEventType.Press || e.type == PointerEventType.Release) ghi += "${if (e.type == PointerEventType.Press) "XUONG" else "LEN"} y=${e.changes[0].position.y.toInt()} nut=${nut()}" } } }) { if (nhap.isNotEmpty()) key(nhap) { Editor(app, nhap, onSaved = {}, onClose = {}) } } } }
        var truot = 0; var trungMat = 0; var an = 0; var bi = 0; var hong = 0
        for (i in 0 until 28) try {
            ui.runOnUiThread { WindowCompat.getInsetsController(ui.activity.window, ui.activity.window.decorView).hide(WindowInsetsCompat.Type.ime()) }; Thread.sleep(500)
            val d = runBlocking { app.repo.newDraft() }; nhap = d; ui.waitUntil(15_000) { ui.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            ui.onNode(hasSetTextAction()).performTextInput("lần $i"); val tre = (i % 14) * 45L; Thread.sleep(tre); ghi.clear()
            if (!that) ui.onNodeWithText("Lưu").performClick() else {
                val b = ui.onNodeWithText("Lưu").fetchSemanticsNode().boundsInWindow.center; val t = SystemClock.uptimeMillis()
                fun ban(a: Int, k: Long) = runCatching { ins.sendPointerSync(MotionEvent.obtain(t, SystemClock.uptimeMillis(), a, b.x, b.y, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }) }.onFailure { e -> ghi += "KHONG GUI DUOC ${e.javaClass.simpleName}: ${e.message?.take(90)} tieu diem app=${ui.activity.hasWindowFocus()} cua so tren cung=${ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("dumpsys window")).use { String(it.readBytes()) }.lines().firstOrNull { "mCurrentFocus" in it }?.trim()}" }.also { Thread.sleep(k) }
                ban(MotionEvent.ACTION_DOWN, 60); ban(MotionEvent.ACTION_UP, 0)
            }
            val t0 = SystemClock.uptimeMillis(); var ok = false
            while (!ok && SystemClock.uptimeMillis() - t0 < 1500) { ok = app.saves.value[d] != null || runBlocking { app.repo.dao.get(d)?.note?.state != "draft" }; Thread.sleep(15) }
            Thread.sleep(150); val l = ghi.toList()
            val chan = l.any { "KHONG GUI" in it }; val trong = !chan && l.isNotEmpty() && l.all { s -> val y = Regex("y=(\\d+)").find(s)!!.groupValues[1].toInt(); val (a, b) = Regex("nut=\\((\\d+), (\\d+)\\)").find(s)!!.destructured; y in a.toInt()..b.toInt() } && l.size == 2
            if (ok) an++ else if (chan) bi++ else if (trong) trungMat++ else truot++
            if (!ok) Log.i("NNDO", "CHAM ${if (that) "he thong" else "khung thu"} tre=$tre ${if (trong) "TRUNG NUT MA MAT" else "truot ngoai nut"} $l")
            runBlocking { app.saves.value = emptyMap(); app.repo.purge(d) }
        } catch (e: IllegalArgumentException) {
            // Khung thử đọc cây giao diện từ luồng của bài thử trong lúc luồng chính đang vẽ, hiếm khi đụng nhau (đo được 3 lần trong khoảng 250 lượt chạy bài này).
            // Chỉ bỏ đúng loại này, đúng luồng này: app không vẽ trên luồng Instr. Có đếm, và quá hai lần thì bài thử hỏng.
            if ("Detected multithreaded access" !in e.message.orEmpty() || "name=Instr" !in e.message.orEmpty()) throw e
            hong++; Log.i("NNDO", "CHAM bỏ lượt $i: khung thử tự đụng luồng"); org.junit.Assert.assertTrue("khung thử hỏng $hong lần", hong <= 2)
        }
        Log.i("NNDO", "CHAM TONG ${if (that) "he thong" else "khung thu"}: an=$an, truot ngoai nut=$truot, trung nut ma mat=$trungMat, may ao chan khong toi app=$bi")
        org.junit.Assert.assertEquals("trúng nút Lưu mà app không lưu", 0, trungMat); org.junit.Assert.assertTrue("quá ít cú chạm tới được app: $an", an >= 14)
    }
    @Test fun trungNutLaPhaiLuu() = chay(false)
}
