package vn.tomtom.nhonhanh

import android.graphics.*
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.core.*
import vn.tomtom.nhonhanh.data.*
import vn.tomtom.nhonhanh.ui.*
import java.io.File

/** Đợt hoàn thiện giao diện 0.6.2. Dữ liệu giả. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class HoanThien062Test {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private val r get() = app.repo
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    private fun chup(ten: String) { ui.waitForIdle(); Thread.sleep(500); sh("screencap -p /sdcard/nnshot/$ten.png") }
    private fun dem(s: String) = ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().size
    private fun co(s: String) = dem(s) > 0
    private fun cho(s: String) = try { ui.waitUntil(15_000) { co(s) } } catch (e: Throwable) {
        throw AssertionError("chờ '$s' không thấy; đang có: " + ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }) }
    private fun het(s: String) = ui.waitUntil(8000) { !co(s) }
    private fun tren(s: String) = ui.onNodeWithText(s).fetchSemanticsNode().positionInRoot.y
    private fun anh(ten: String, vararg dong: String): Uri { val o = java.io.ByteArrayOutputStream(); Bitmap.createBitmap(700, 500, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(Color.WHITE); dong.forEachIndexed { i, s -> drawText(s, 40f, 120f + i * 90, Paint().apply { textSize = 54f; isAntiAlias = true }) } } }.compress(Bitmap.CompressFormat.PNG, 100, o)
        return FileProvider.getUriForFile(app, "${app.packageName}.files", File(File(app.cacheDir, "cam").apply { mkdirs() }, ten).apply { writeBytes(o.toByteArray()) }) }
    private suspend fun ghi(t: String, b: String = "", temp: Boolean = false) = r.newDraft().also { r.save(it, t, b, null, temp = temp) }
    private fun man(route: String?) = ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf(route) }) } }

    @Before fun sach() = runBlocking {
        (r.dao.active().first() + r.dao.drafts().first() + r.dao.trash().first() + r.dao.archived().first()).forEach { r.purge(it.note.id) }; r.dao.dossiers().forEach { r.removeDossier(it.id) }
        app.prefs.run { setPins(null); setQuick(Prefs.QUICK); setKeepSearch(true); setSearches(emptyList()); setShowSeen(true); folded.value.forEach { fold(it, false) }; hidden.value.forEach { hide(it, false) } }; sh("mkdir -p /sdcard/nnshot"); Unit
    }
    @After fun don() { sach() }

    @Test fun vuaXemMoThemDuocVaKhongTrungMoiLuu() {
        runBlocking { val l = List(6) { ghi("Mục số $it") }; val t = System.currentTimeMillis(); l.take(5).forEachIndexed { i, id -> r.dao.viewed(id, t - i * 1000L) } }
        man(null); cho("Xem thêm"); val dau = (0..5).count { co("Mục số $it") }; (0..5).forEach { assertTrue("Mục số $it chỉ hiện một lần", dem("Mục số $it") <= 1) }
        ui.onNodeWithText("Xem thêm").performClick(); cho("Thu bớt"); (0..4).forEach { cho("Mục số $it"); assertEquals("Mục số $it chỉ hiện một lần", 1, dem("Mục số $it")) }
        assertTrue(tren("Mục số 4") < tren("Mới lưu")); ui.onNodeWithText("Thu bớt").performClick(); cho("Xem thêm"); assertEquals(dau, (0..5).count { co("Mục số $it") })
    }
    @Test fun viecCanXuLyDungTruocMoiLuuKhiCo() {
        val a = runBlocking { ghi("Xem rồi").also { r.dao.viewed(it, System.currentTimeMillis()) } }; runBlocking { ghi("Chưa xem") }
        man(null); cho("Mới lưu"); assertFalse("không có việc thì không hiện", co("Cần xử lý")); val b = runBlocking { ghi("Trả sách", "", true) }
        cho("1 ghi nhớ tạm cần hoàn thành"); assertTrue(tren("Vừa xem") < tren("Cần xử lý")); assertTrue(tren("Cần xử lý") < tren("Mới lưu")); chup("80-tong-quan-can-xu-ly")
        runBlocking { r.finish(b) }; het("Cần xử lý"); assertNotNull(a)
    }
    @Test fun viDuTimKiemChiGoThuKhongTaoDuLieu() {
        man("do:find"); cho("Chạm để thử"); listOf("máy lọc nước", "QX778899", "tổng tiền").forEach { ui.onNodeWithText(it).performScrollTo().assertHasClickAction() }; chup("81-vi-du-tim-kiem")
        ui.onNodeWithText("QX778899").performClick(); cho("Không có kết quả"); cho("Thử một từ ngắn hơn"); ui.onNode(hasSetTextAction()).assertTextContains("QX778899")
        assertTrue(runBlocking { r.dao.active().first().isEmpty() && r.dao.drafts().first().isEmpty() }); assertTrue("chưa mở kết quả thì không ghi vào Tìm gần đây", app.prefs.searches.value.isEmpty())
        runBlocking { ghi("Phiếu mua", "Serial QX778899") }; cho("Phiếu mua"); ui.onNodeWithContentDescription("Xóa từ khóa").performClick(); cho("Chạm để thử")
    }
    @Test fun ketQuaCoNhanGanDungVaNguonKhop() {
        runBlocking { val a = r.newDraft(); r.attach(a, anh("hd.png", "Serial ABX 778899")).getOrThrow(); r.save(a, "Hóa đơn quạt", ""); ghi("Pajero 2019"); app.reader.drain() }
        man("do:find"); cho("Chạm để thử"); ui.onNode(hasSetTextAction()).performTextInput("778899"); cho("Chữ trong ảnh"); assertFalse("khớp đúng thì không gắn nhãn", co("Gần đúng"))
        ui.onNode(hasSetTextAction()).performTextReplacement("pajreo"); cho("Pajero 2019"); cho("Gần đúng"); chup("82-nhan-gan-dung")
        ui.onNodeWithText("Bộ lọc").performClick(); cho("Xem kết quả"); ui.onNodeWithText("Mới nhất trước").performScrollTo().performClick(); ui.onNodeWithText("Xem kết quả").performClick(); het("Xem kết quả"); cho("Bộ lọc (1)")
        ui.onNodeWithContentDescription("Bỏ lọc Mới nhất trước").performClick(); het("Bộ lọc (1)"); cho("Pajero 2019")
    }
    @Test fun xemThuAnhTruocKhiLuuKhongMatGi() {
        val id = runBlocking { r.newDraft().also { r.attach(it, anh("hoa-don.png", "HOA DON", "Serial ABX 778899")).getOrThrow(); app.reader.drain() } }
        man("edit:$id:"); cho("hoa-don.png"); cho("Đã đọc chữ"); assertFalse("không lẫn chép tệp với đọc chữ", co("Đã chép")); ui.onNode(hasSetTextAction()).performTextInput("quạt phòng khách")
        ui.onNodeWithContentDescription("Xem hoa-don.png").performClick(); cho("1 trên 1"); chup("83-xem-thu-anh"); ui.onNodeWithContentDescription("Quay lại").performClick()
        cho("quạt phòng khách"); cho("Lưu & nhắc"); assertTrue("xem thử nháp không tính là đã xem", runBlocking { r.dao.get(id)!!.note.viewedAt == null })
        ui.onNodeWithText("Lưu").performClick(); cho("Đã lưu"); val f = runBlocking { r.dao.active().first().single() }; assertEquals("quạt phòng khách", f.note.body); assertEquals(1, f.files.size)
    }
    @Test fun gioDangChonSangLenTrenNut() {
        val id = runBlocking { r.newDraft(body = "gọi thợ") }; man("edit:$id:"); ui.waitUntil(15_000) { ui.onAllNodes(hasText("Lưu & nhắc") and hasClickAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty() }; ui.onNodeWithText("Lưu & nhắc").performClick(); cho("Nhắc lúc nào?")
        assertTrue(tren("Sau 1 giờ") < tren("Chế độ lưu")); assertTrue(tren("Chế độ lưu") < tren("Lặp lại")); listOf("Sau 1 giờ", "Sáng mai 9:00", "Chọn ngày giờ").forEach { ui.onNodeWithText(it).assertIsNotSelected() }
        ui.onNodeWithText("Sau 1 giờ").performClick().assertIsSelected(); ui.onNodeWithText("Sáng mai 9:00").performClick().assertIsSelected(); ui.onNodeWithText("Sau 1 giờ").assertIsNotSelected(); ui.onNodeWithText("Chọn ngày giờ").assertIsNotSelected(); chup("84-gio-dang-chon")
        ui.onAllNodesWithText("Lưu & nhắc").onLast().performClick(); cho("Đã lưu, sẽ nhắc"); val f = runBlocking { r.dao.active().first().single() }; assertFalse("mặc định lưu lâu dài", f.note.temp); assertNotNull(f.reminder?.plan?.next)
    }
    @Test fun thuVienGonVaLoiThoatKhiLocTrong() {
        runBlocking { ghi("Mật khẩu wifi", "nhà bà ngoại dán sau modem"); val b = ghi("Phiếu gửi xe"); r.move(listOf(b), r.dao.collections().first().first { it.name == "Cá nhân" }.id); r.edit(b) { it.copy(pinned = true) } }
        man("lib"); cho("Mật khẩu wifi"); cho("nhà bà ngoại dán sau modem"); cho("Cá nhân"); assertFalse("chưa xếp nhóm thì không ghi gì", co("Hộp đến")); chup("85-thu-vien-gon")
        ui.onNodeWithText("Mọi loại ▾").performClick(); ui.onNodeWithText("Âm thanh").performClick(); cho("Không có ghi nhớ nào khớp"); ui.onNodeWithText("Xem tất cả").performClick(); cho("Mật khẩu wifi")
        ui.onNodeWithContentDescription("Xem dạng lưới").performClick(); cho("Phiếu gửi xe"); ui.onNodeWithContentDescription("Đã ghim").assertExists(); ui.onNodeWithContentDescription("Xem dạng danh sách").performClick()
    }
    /** Màn thấp như khi xoay ngang hoặc bàn phím đang mở: nút Lưu vẫn bấm được ở mọi cỡ chữ, chữ đang gõ còn nguyên. */
    @Test fun manThapVanLuuDuoc() {
        val id = runBlocking { r.newDraft(body = "chữ đang gõ") }; var co by mutableStateOf(DpSize(360.dp, 420.dp) to 1f)
        ui.moManThat { DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(co.first) then DeviceConfigurationOverride.FontScale(co.second)) { NhoTheme { Editor(app, id, onSaved = {}, onClose = {}) } } }; cho("chữ đang gõ")
        for (s in listOf(DpSize(360.dp, 420.dp), DpSize(432.dp, 480.dp), DpSize(760.dp, 360.dp))) for (f in listOf(1f, 1.3f, 2f)) { co = s to f; ui.waitForIdle(); cho("chữ đang gõ"); listOf("Lưu", "Lưu & nhắc").forEach { ui.onNodeWithText(it).assertIsDisplayed().assertHeightIsAtLeast(48.dp) } }
    }
}
