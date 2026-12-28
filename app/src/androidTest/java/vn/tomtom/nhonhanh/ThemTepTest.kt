package vn.tomtom.nhonhanh

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.data.*
import vn.tomtom.nhonhanh.ui.*

/** Bấm Thêm tệp phải phản hồi ngay, và một nơi chứa tệp bị treo không được kéo cả app theo. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ThemTepTest {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private val r get() = app.repo
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    private fun chup(ten: String) { Thread.sleep(300); sh("screencap -p /sdcard/nnshot/$ten.png") }
    private fun co(s: String) = ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun cho(s: String, ms: Long = 15_000) = try { ui.waitUntil(ms) { co(s) } } catch (e: Throwable) {
        throw AssertionError("chờ '$s' không thấy; đang có: " + ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }) }
    private fun u(loai: String, ten: String) = Uri.parse("content://vn.tomtom.nhonhanh.nguontreo/$loai/$ten")
    private fun doi(ms: Long, f: suspend () -> Boolean): Boolean { val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < ms) { if (runBlocking { f() }) return true; Thread.sleep(200) }; return false }
    private suspend fun ten(id: String) = r.dao.get(id)!!.files.map { it.name }

    @Before fun sach() = runBlocking { (r.dao.active().first() + r.dao.drafts().first() + r.dao.trash().first()).forEach { r.purge(it.note.id) }; sh("mkdir -p /sdcard/nnshot"); Unit }
    @After fun don() { r.quietMs = 5_000; r.stallMs = 90_000; sach() }

    @Test fun tepTreoKhongGiuChanTepSau() {
        val id = runBlocking { r.newDraft() }; r.quietMs = 1500; r.stallMs = 8000
        app.import(id, listOf(u("tot", "mot.txt"), u("treo", "ket.txt"), u("tot", "hai.txt")))
        assertTrue("tệp lành phải vào dù có tệp kẹt: ${runBlocking { ten(id) }}", doi(6000) { ten(id) == listOf("mot.txt", "hai.txt") })
        // Lần chọn sau cũng không bị kẹt theo.
        app.import(id, listOf(u("tot", "ba.txt"))); assertTrue(doi(5000) { "ba.txt" in ten(id) })
        assertTrue("quá hạn thì báo thiếu", doi(15_000) { r.dao.intakeOf(id).any { it.name == "ket.txt" && it.state == Intake.FAILED && "không phản hồi" in it.error!! } })
        runBlocking { assertEquals(3, r.dao.get(id)!!.files.size); assertEquals(0, r.dao.waitingCount()) }
    }
    @Test fun hoiTenKhongTraLoiCungKhongKet() {
        val id = runBlocking { r.newDraft() }; r.quietMs = 1000; r.stallMs = 5000
        app.import(id, listOf(u("treoten", "x.txt"), u("tot", "y.txt")))
        assertTrue(doi(8000) { ten(id) == listOf("y.txt") }); assertTrue(doi(12_000) { r.dao.intakeOf(id).any { it.state == Intake.FAILED } })
    }
    @Test fun nhieuTepVanDungThuTuDaChon() { val id = runBlocking { r.newDraft() }; val l = List(12) { "t%02d.txt".format(it) }; app.import(id, l.map { u("tot", it) }); assertTrue(doi(20_000) { ten(id) == l }) }

    /** Trình chọn giả: ghi lại lời gọi, trả lời khi bài thử muốn. */
    private inner class Gia(val thieu: Set<String> = emptySet()) : ActivityResultRegistry() {
        val goi = ArrayList<String>(); var ma = 0
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            val i = contract.createIntent(app, input); if (i.action in thieu) throw ActivityNotFoundException(); goi += i.action!!; ma = requestCode
        }
        fun tra(vararg l: Uri) = ui.runOnUiThread { dispatchResult(ma, if (l.isEmpty()) Activity.RESULT_CANCELED else Activity.RESULT_OK, l.firstOrNull()?.let { Intent().setData(it) }) }
    }
    private fun soan(g: Gia): String {
        val id = runBlocking { r.newDraft() }; val chu = object : ActivityResultRegistryOwner { override val activityResultRegistry = g }
        ui.moManThat { CompositionLocalProvider(LocalActivityResultRegistryOwner provides chu) { NhoTheme { Editor(app, id, onSaved = {}, onClose = {}) } } }; cho("Thêm tệp"); return id
    }
    private val mo = Intent.ACTION_OPEN_DOCUMENT; private val khac = Intent.ACTION_GET_CONTENT

    @Test fun moChamThiBaoNgayVaKhongMoChong() {
        val g = Gia(); val id = soan(g); ui.onNodeWithText("Thêm tệp").performClick(); cho("Đang mở nơi chọn", 2000); chup("84-dang-mo-toi")
        ui.onNodeWithText("Thêm tệp").performClick(); ui.onNodeWithText("Thêm tệp").performClick(); assertEquals(listOf(mo), g.goi)
        cho("hơi lâu", 8000); cho("Thử cách khác", 1000); chup("84-mo-lau")
        g.tra(u("tot", "a.txt")); cho("a.txt"); assertFalse(co("nơi chọn")); assertFalse(co("Thử cách khác")); assertTrue(doi(5000) { ten(id) == listOf("a.txt") })
    }
    @Test fun khongLayDuocTepThiCoDuongKhac() {
        val g = Gia(); val id = soan(g); assertFalse(co("Thử cách khác")); ui.onNodeWithText("Thêm tệp").performClick(); g.tra(); cho("Thử cách khác"); chup("84-cach-khac")
        ui.onNodeWithText("Thử cách khác", substring = true).performScrollTo().performClick(); ui.waitUntil(5000) { g.goi.size == 2 }; assertEquals(listOf(mo, khac), g.goi)
        g.tra(u("tot", "b.txt")); cho("b.txt"); assertTrue(doi(5000) { ten(id) == listOf("b.txt") }); ui.waitUntil(5000) { !co("Thử cách khác") }
    }
    @Test fun mayThieuTrinhChonThiTuDoiDuong() { val g = Gia(setOf(mo)); val id = soan(g); ui.onNodeWithText("Thêm tệp").performClick(); ui.waitUntil(5000) { g.goi == listOf(khac) }; g.tra(u("tot", "c.txt")); assertTrue(doi(8000) { ten(id) == listOf("c.txt") }) }
    @Test fun mayKhongCoGiDeChonThiKhongDung() { val g = Gia(setOf(mo, khac)); soan(g); ui.onNodeWithText("Thêm tệp").performClick(); Thread.sleep(500); ui.waitUntil(5000) { !co("nơi chọn") }; ui.onNodeWithText("Thêm tệp").assertIsDisplayed() }
}
