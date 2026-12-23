package vn.tomtom.nhonhanh

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.core.*
import vn.tomtom.nhonhanh.ui.*

@RunWith(AndroidJUnit4::class)
class GiaoDienTest {
    // Mặc định khung thử chạy tiếp việc giao diện ngay trên luồng nền; app thật luôn chạy trên luồng chính. Dùng bộ điều phối có hàng đợi để giống app.
    @OptIn(ExperimentalTestApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>(kotlinx.coroutines.test.StandardTestDispatcher())
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private fun chup(ten: String) { ui.waitForIdle(); Thread.sleep(500); ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("screencap -p /sdcard/nnshot/$ten.png")).use { it.readBytes() } }
    private data class Co(val w: Int, val chu: Float, val toi: Boolean)
    private val moi = listOf(360, 384, 412).flatMap { w -> listOf(1f, 1.3f, 2f).flatMap { f -> listOf(false, true).map { Co(w, f, it) } } }

    /** Mọi nút phải có nhãn cho TalkBack; nút chính phải nhìn thấy trọn và đủ lớn. */
    private fun kiem(co: Co, nut: String) {
        ui.onNodeWithText(nut).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        val khongNhan = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes().filter { n ->
            n.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty() && n.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty() && n.config.getOrNull(SemanticsProperties.EditableText) == null }
        assertTrue("$co: nút không nhãn $khongNhan", khongNhan.isEmpty())
    }
    private fun khung(noi: @Composable () -> Unit): (Co) -> Unit {
        var co by mutableStateOf(moi[0])
        ui.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(co.w.dp, 640.dp)) then DeviceConfigurationOverride.FontScale(co.chu) then DeviceConfigurationOverride.DarkMode(co.toi)) { NhoTheme(noi) }
        }
        return { co = it; ui.waitForIdle() }
    }
    @Test fun nutLuuKhongBiCheOMoiCo() {
        val id = runBlocking { app.repo.newDraft(body = "Bảng giá mâm lốp Pajero rất dài để thử xuống dòng nhiều lần trên màn hình hẹp") }
        val dat = khung { Editor(app, id, onSaved = {}, onClose = {}) }
        moi.forEach { co -> dat(co); ui.waitUntil(10_000) { ui.onAllNodesWithText("Lưu").fetchSemanticsNodes().isNotEmpty() }; kiem(co, "Lưu"); if (co == Co(360, 2f, true)) chup("20-soan-360-chu-200") }
        runBlocking { app.repo.discard(id) }
    }
    @Test fun nutDungKhongBiCheOMoiCo() {
        app.rec.value = Rec(RecPhase.RECORDING, "gia", 134_000, List(40) { it * 700 })
        try { val dat = khung { RecordScreen(app, "gia", {}, {}) }; moi.forEach { co -> dat(co); kiem(co, "Dừng"); if (co == Co(360, 2f, false)) chup("21-ghi-am-360-chu-200") } } finally { app.rec.value = Rec() }
    }
    @Test fun manSaoLuuOMoiCo() { val dat = khung { BackupScreen(app) {} }; moi.forEach { co -> dat(co); ui.onNodeWithText("Khôi phục từ tệp").performScrollTo(); kiem(co, "Khôi phục từ tệp"); if (co == Co(384, 1f, false)) chup("22-sao-luu") } }
    @Test fun checklistMotDongBamDuoc() {
        val id = runBlocking { app.repo.newDraft().also { app.repo.save(it, "", "☐ Mua sữa") } }
        ui.setContent { NhoTheme { Detail(app, id, {}, {}) } }
        ui.waitUntil(5000) { ui.onAllNodes(isToggleableOrCheckbox()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(isToggleableOrCheckbox()).performClick(); ui.waitUntil(5000) { runBlocking { app.repo.dao.get(id)!!.note.body == "☑ Mua sữa" } }
        ui.waitForIdle(); ui.onNode(isToggleableOrCheckbox()).assertIsDisplayed().performClick(); ui.waitUntil(5000) { runBlocking { app.repo.dao.get(id)!!.note.body == "☐ Mua sữa" } }
        assertEquals("Mua sữa", runBlocking { app.repo.dao.get(id)!!.name }); runBlocking { app.repo.purge(id) }
    }
    private fun isToggleableOrCheckbox() = SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Checkbox) and hasClickAction()

    /** Gõ xong bị kéo sang màn khác ngay, chưa kịp 400 ms tự lưu. */
    @Test fun moThongBaoKhiDangGoKhongMatChu() {
        val (a, id) = runBlocking { app.repo.newDraft().also { app.repo.save(it, "", "ghi nhớ được nhắc") } to app.repo.newDraft() }
        val mo = mutableStateOf<String?>("edit:$id:")
        ui.setContent { NhoTheme { Main(app, mo) } }
        ui.waitUntil(10_000) { ui.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        ui.mainClock.autoAdvance = false
        ui.onNode(hasSetTextAction()).performTextInput("chữ vừa gõ xong"); ui.runOnUiThread { mo.value = "note:$a" }; repeat(6) { ui.mainClock.advanceTimeByFrame() }
        assertEquals("chữ vừa gõ xong", runBlocking { app.repo.dao.get(id)!!.note.body })
        ui.mainClock.autoAdvance = true; ui.waitUntil(5000) { ui.onAllNodesWithText("ghi nhớ được nhắc").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Quay lại").performClick(); ui.waitUntil(5000) { ui.onAllNodesWithText("chữ vừa gõ xong").fetchSemanticsNodes().isNotEmpty() }
        runBlocking { app.repo.purge(a); app.repo.discard(id) }
    }
    @Test fun daGhimXemTatCaVaGiuBoLoc() {
        val ids = runBlocking { List(5) { i -> app.repo.newDraft().also { app.repo.save(it, "Ghim $i", "x"); app.repo.edit(it) { n -> n.copy(pinned = true) } } } + app.repo.newDraft().also { app.repo.save(it, "Không ghim", "y") } }
        ui.setContent { NhoTheme { Main(app, remember { mutableStateOf("do:pin") }) } }
        ui.waitUntil(8000) { ui.onAllNodesWithText("Ghim 4").fetchSemanticsNodes().isNotEmpty() }; ui.onNodeWithText("Không ghim").assertDoesNotExist()
        ui.onNodeWithText("Ghim 4").performClick(); ui.waitUntil(5000) { ui.onAllNodesWithText("Chia sẻ").fetchSemanticsNodes().isNotEmpty() }; ui.onNodeWithContentDescription("Quay lại").performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithText("Ghim 3").fetchSemanticsNodes().isNotEmpty() }; ui.onNodeWithText("Không ghim").assertDoesNotExist(); chup("23-da-ghim")
        runBlocking { ids.forEach { app.repo.purge(it) } }
    }
    @Test fun khoaCheNoiDung() {
        app.lock.locked.value = true
        try { ui.setContent { NhoTheme { Gate(app, auto = false) { androidx.compose.material3.Text("bí mật") } } }; ui.onNodeWithText("bí mật").assertDoesNotExist(); ui.runOnIdle { app.lock.unlocked() }; ui.onNodeWithText("bí mật").assertIsDisplayed() } finally { app.lock.unlocked() }
    }

    private fun chu(v: View): List<String> = if (v is ViewGroup) (0 until v.childCount).flatMap { chu(v.getChildAt(it)) } else listOfNotNull((v as? TextView)?.takeIf { it.visibility == View.VISIBLE }?.text?.toString())
    @Test fun namWidgetRiengTuVaDungMuc() {
        val a = runBlocking { app.repo.newDraft().also { app.repo.save(it, "Lương tháng này", "z"); app.repo.edit(it) { n -> n.copy(pinned = true) }; val t = System.currentTimeMillis() + 3_600_000; app.repo.remind(it, Plan(t, Repeat.NONE, t)) } }
        val b = runBlocking { app.repo.newDraft().also { app.repo.save(it, "Riêng tư tuyệt đối", "z"); app.repo.edit(it) { n -> n.copy(pinned = true, isPrivate = true) } } }
        fun ve(id: Int, k: Class<*>, h: Int = 160) = runBlocking { Widgets.build(app, id, k.name, h) }.let { rv -> var v: View? = null; ui.runOnUiThread { v = rv.apply(app, FrameLayout(app)) }; v!! }
        val lop = listOf(RecentWidget::class.java, PinWidget::class.java, DueWidget::class.java)
        try {
            lop.forEach { k -> val t = chu(ve(901, k)); assertTrue("$k $t", t.any { "đang ẩn" in it }); assertTrue(t.none { "Lương" in it || "tuyệt đối" in it }) }
            WidgetConf(app, 902).show = true
            lop.forEach { k -> val t = chu(ve(902, k)); assertTrue("$k $t", t.any { "Lương" in it }); assertTrue(t.none { "tuyệt đối" in it }) }
            assertTrue("cấu hình từng widget độc lập", chu(ve(901, lop[0])).none { "Lương" in it })
            assertTrue("thấp thì bớt dòng", chu(ve(902, lop[0], 80)).count { it.contains("/") } < chu(ve(902, lop[0], 220)).count { it.contains("/") } || chu(ve(902, lop[0], 80)).count { it.contains("/") } == 1)
            ui.runOnUiThread { app.lock.set(true) }; assertTrue("khóa app thì ẩn hết", chu(ve(902, lop[0])).none { "Lương" in it }); ui.runOnUiThread { app.lock.set(false) }
            ve(901, QuickWidget::class.java); ve(901, BarWidget::class.java)
        } finally { ui.runOnUiThread { app.lock.set(false) }; WidgetConf(app, 902).clear(); runBlocking { app.repo.purge(a); app.repo.purge(b) } }
    }
    @Test fun widgetThatTuDoiTheoNgay() {
        val ngay = 86_400_000L; val now = System.currentTimeMillis(); val id = runBlocking { app.repo.newDraft().also { app.repo.save(it, "Hạn sau tám ngày", "z"); app.repo.remind(it, Plan(now + 8 * ngay, Repeat.NONE, now + 8 * ngay)) } }
        WidgetConf(app, 903).show = true
        fun ve(t: Long) = runBlocking { Widgets.build(app, 903, DueWidget::class.java.name, 200, t) }.let { rv -> var v: View? = null; ui.runOnUiThread { v = rv.apply(app, FrameLayout(app)) }; chu(v!!) }
        try { assertTrue(ve(now).none { "tám ngày" in it }); val hen = Widgets.nextTick(runBlocking { app.repo.dao.remindTimes() }, now)!!; assertEquals(now + ngay, hen); assertTrue("đúng giờ hẹn là phải hiện", ve(hen + 1000).any { "tám ngày" in it }); assertNull(Widgets.nextTick(listOf(now + ngay), now)) }
        finally { WidgetConf(app, 903).clear(); runBlocking { app.repo.purge(id) } }
    }
    @Test fun soDongTheoChieuCaoVaCoChu() { assertEquals(1, Widgets.rows(60, true, 2f)); assertEquals(3, Widgets.rows(160, false, 1f)); assertTrue(Widgets.rows(160, false, 2f) < 3); for (h in 100..400 step 20) for (f in listOf(1f, 1.3f, 2f)) { val n = Widgets.rows(h, false, f); assertTrue(n == 1 || 54 + n * maxOf(34f, 14 * f * 1.45f + 8) <= h) } }
    /** Đặt widget qua hệ thống AppWidget thật: hai widget cùng loại, cấu hình khác nhau, tự cập nhật khi dữ liệu và khóa đổi. */
    @Test fun haiWidgetCungLoaiQuaHeThongThat() {
        ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("appwidget grantbind --package ${app.packageName} --user 0")).use { it.readBytes() }
        val m = AppWidgetManager.getInstance(app); val chu = android.appwidget.AppWidgetHost(app, 77); val ten = android.content.ComponentName(app, RecentWidget::class.java); val hai = List(2) { chu.allocateAppWidgetId() }
        val id = runBlocking { app.repo.newDraft().also { app.repo.save(it, "Mã két sắt", "z") } }
        try {
            hai.forEach { assertTrue(m.bindAppWidgetIdIfAllowed(it, ten)) }; WidgetConf(app, hai[1]).show = true
            val khung = ArrayList<android.appwidget.AppWidgetHostView>(); ui.activityRule.scenario.onActivity { a -> val l = android.widget.LinearLayout(a).apply { orientation = 1 }; hai.forEach { i -> khung += chu.createView(a, i, m.getAppWidgetInfo(i)).also { v -> l.addView(v, 900, 500) } }; a.setContentView(l); chu.startListening() }
            Widgets.refresh(app, 0); fun thay(i: Int) = khung[i].let { v -> var t = emptyList<String>(); ui.runOnUiThread { t = this.chu(v) }; t }
            fun cho(dk: () -> Boolean) { val het = System.currentTimeMillis() + 10_000; while (!dk()) { assertTrue("${thay(0)} | ${thay(1)}", System.currentTimeMillis() < het); Thread.sleep(200) } }
            cho { thay(1).any { "két sắt" in it } && thay(0).any { "đang ẩn" in it } }; assertTrue(thay(0).none { "két" in it }); chup("24-hai-widget")
            ui.runOnUiThread { app.lock.set(true) }; cho { thay(1).none { "két" in it } }; ui.runOnUiThread { app.lock.set(false) }; cho { thay(1).any { "két" in it } }
            runBlocking { app.repo.purge(id) }; cho { thay(1).none { "két" in it } }
        } finally { ui.runOnUiThread { app.lock.set(false) }; chu.deleteHost(); runBlocking { app.repo.purge(id) } }
    }
    @Test fun khoaMaMayKhongCoKhoaManHinhThiKhongMo() {
        org.junit.Assume.assumeFalse(app.lock.available()); app.lock.locked.value = true
        try { ui.setContent { NhoTheme { Gate(app) { androidx.compose.material3.Text("bí mật") } } }; Thread.sleep(1500); ui.onNodeWithText("bí mật").assertDoesNotExist(); ui.onNodeWithText("Mở cài đặt bảo mật").assertIsDisplayed(); assertTrue(app.lock.locked.value) } finally { app.lock.unlocked() }
    }
    @Test fun chiaSeKhiKhoaKhongLoNhomCu() {
        val g = runBlocking { app.repo.addCollection("Nhóm rất riêng", 99); app.repo.newDraft(title = "mới", body = "nội dung nhận được") }; ui.runOnUiThread { app.lock.set(true) }
        try { ui.setContent { NhoTheme { Editor(app, g, shared = true, onSaved = {}, onClose = {}) } }; ui.waitUntil(8000) { ui.onAllNodesWithText("đang bật khóa", substring = true).fetchSemanticsNodes().isNotEmpty() }; ui.onNodeWithText("Nhóm rất riêng").assertDoesNotExist() }
        finally { ui.runOnUiThread { app.lock.set(false) }; runBlocking { app.repo.discard(g); app.repo.dao.collections().let { f -> runBlocking { f.first() } }.filter { it.name == "Nhóm rất riêng" }.forEach { app.repo.removeCollection(it.id, null) } } }
    }
    @Test fun ngangManHinhNutVanBam() {
        val id = runBlocking { app.repo.newDraft(body = "ngang") }
        ui.setContent { DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(740.dp, 360.dp)) then DeviceConfigurationOverride.FontScale(1.3f)) { NhoTheme { Editor(app, id, onSaved = {}, onClose = {}) } } }
        ui.waitUntil(8000) { ui.onAllNodesWithText("Lưu").fetchSemanticsNodes().isNotEmpty() }; ui.onNodeWithText("Lưu").assertIsDisplayed().assertHeightIsAtLeast(48.dp); runBlocking { app.repo.discard(id) }
    }
    @Test fun moGhiNhoDaXoaKhongMoNham() {
        ui.setContent { NhoTheme { Main(app, remember { mutableStateOf("note:khong-ton-tai") }) } }
        ui.waitUntil(8000) { ui.onAllNodesWithText("Không còn ghi nhớ này").fetchSemanticsNodes().isNotEmpty() }
    }
}
