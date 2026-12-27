package vn.tomtom.nhonhanh

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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

/** Trải nghiệm 0.6: hướng dẫn, Tổng quan, bộ lọc đầy đủ, tìm trong PDF, nhiều ảnh, nhắc lại. Dữ liệu giả. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class TraiNghiemTest {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private val r get() = app.repo
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    private fun chup(ten: String) { ui.waitForIdle(); Thread.sleep(500); sh("screencap -p /sdcard/nnshot/$ten.png") }
    private fun co(s: String) = ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun cho(s: String) = try { ui.waitUntil(15_000) { co(s) } } catch (e: Throwable) {
        throw AssertionError("chờ '$s' không thấy; đang có: " + ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }) }
    private fun het(s: String) = ui.waitUntil(8000) { !co(s) }
    private fun tep(ten: String, b: ByteArray): Uri = FileProvider.getUriForFile(app, "${app.packageName}.files", File(File(app.cacheDir, "cam").apply { mkdirs() }, ten).apply { writeBytes(b) })
    private fun anh(vararg dong: String) = java.io.ByteArrayOutputStream().also { o -> Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(Color.rgb(250, 248, 240)); dong.forEachIndexed { i, s -> drawText(s, 40f, 120f + i * 70, Paint().apply { textSize = 40f; isAntiAlias = true }) } } }.compress(Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()
    private fun pdf(vararg trang: String) = java.io.ByteArrayOutputStream().also { o -> PdfDocument().apply { trang.forEachIndexed { i, s -> val p = startPage(PdfDocument.PageInfo.Builder(300, 400, i + 1).create()); p.canvas.drawText(s, 30f, 80f, Paint().apply { textSize = 18f }); finishPage(p) }; writeTo(o); close() } }.toByteArray()
    private suspend fun ghi(t: String, b: String = "", tags: String? = null, nguon: String = "") = r.newDraft(source = nguon).also { r.save(it, t, b, tags) }
    private fun man(route: String?) = ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf(route) }) } }

    @Before fun sach() = runBlocking {
        (r.dao.active().first() + r.dao.drafts().first() + r.dao.trash().first() + r.dao.archived().first()).forEach { r.purge(it.note.id) }; r.dao.dossiers().forEach { r.removeDossier(it.id) }
        app.prefs.run { setPins(null); setQuick(Prefs.QUICK); setKeepSearch(true); setSearches(emptyList()); setShowSeen(true); folded.value.forEach { fold(it, false) }; hidden.value.forEach { hide(it, false) } }; sh("mkdir -p /sdcard/nnshot"); Unit
    }
    @After fun don() { sach() }

    @Test fun huongDanKhongTaoDuLieuVaMoDuocManSoan() {
        man("guide"); cho("Lưu trong vài giây"); listOf("1. Chụp hóa đơn, bấm Lưu", "2. Khi cần, gõ số serial", "3. App mở đúng ảnh, đúng trang PDF", "Lưu từ app khác").forEach { ui.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
        assertTrue("xem hướng dẫn không tạo gì", runBlocking { r.dao.active().first().isEmpty() && r.dao.drafts().first().isEmpty() })
        ui.onNodeWithText("Tạo ghi nhớ mới").performClick(); cho("Nội dung, mô tả"); ui.onNodeWithContentDescription("Đóng").performClick(); cho("Bạn muốn tìm lại"); ui.waitForIdle(); assertTrue(runBlocking { r.dao.drafts().first().isEmpty() })
        ui.onNodeWithText("Xem hướng dẫn").performScrollTo().performClick(); cho("Lưu trong vài giây"); ui.onNodeWithText("Đóng").performClick(); cho("Chưa có ghi nhớ nào")
    }
    @Test fun tongQuanThuGonVaAnMucDuocNho() {
        runBlocking { val a = ghi("Ghi nhớ vừa xem"); r.dao.viewed(a, System.currentTimeMillis()); ghi("Ghi nhớ mới tinh") }
        man(null); cho("Ghi nhớ mới tinh"); cho("Ghi nhớ vừa xem"); ui.onNodeWithText("Mới lưu").performScrollTo().performClick(); het("Ghi nhớ mới tinh"); assertTrue("mục khác vẫn mở", co("Ghi nhớ vừa xem"))
        assertEquals("nhớ qua lần mở sau", setOf("new"), Prefs(app).folded.value); ui.onNodeWithText("Mới lưu").performClick(); cho("Ghi nhớ mới tinh")
        ui.onNodeWithContentDescription("Cài đặt").performScrollTo().performClick(); cho("Các mục trên Tổng quan"); ui.onNodeWithText("Các mục trên Tổng quan").performScrollTo().performClick(); cho("Bỏ chọn để ẩn"); ui.onNodeWithText("Mới lưu").performClick(); ui.onNodeWithText("Xong").performClick()
        cho("Đang ẩn: Mới lưu"); ui.onNodeWithContentDescription("Quay lại").performClick(); cho("Vừa xem"); assertFalse(co("Mới lưu")); assertEquals(setOf("new"), Prefs(app).hidden.value)
    }
    /** Lỗi cụ thể của 0.5: chỉ chọn được 20 hồ sơ, 20 tag, 15 nguồn đầu tiên. */
    @Test fun boLocChonDuocMoiTagHoSoNguon() {
        runBlocking {
            repeat(35) { i -> ghi("Ghi nhớ số $i", "", "Tag${"%02d".format(i)}", "Nguồn${"%02d".format(i % 30)}") }
            repeat(25) { i -> r.addDossier("Hồ sơ ${"%02d".format(i)}", "") }; val d = r.dao.dossiers().first { it.name == "Hồ sơ 00" }.id; r.link(d, listOf(r.dao.active().first().first { it.name == "Ghi nhớ số 7" }.note.id))
        }
        man("do:find"); cho("Bộ lọc")
        fun loc(muc: String, tong: Int, tim: String, chon: String) {
            ui.onAllNodesWithText("Bộ lọc", substring = true)[0].performClick(); cho("Loại nội dung"); ui.onNodeWithText("Xem tất cả ($tong)").performScrollTo().performClick(); cho("Tìm trong $tong mục"); chup("80-loc-$tong")
            ui.onAllNodes(hasSetTextAction()).onLast().performTextInput(tim); ui.waitForIdle(); ui.onAllNodesWithText(chon).onLast().performClick(); cho("Đang có 1 kết quả"); ui.onNodeWithText("Xem kết quả").performClick(); cho("Bộ lọc (1)"); assertNotNull(muc)
        }
        loc("Tag", r.let { runBlocking { it.dao.allTags().first().size } }, "tag34", "#Tag34"); cho("Ghi nhớ số 34"); ui.onNodeWithContentDescription("Bỏ lọc #Tag34", useUnmergedTree = true).performClick(); het("Ghi nhớ số 34")
        loc("Hồ sơ", 25, "so 00", "Hồ sơ 00"); cho("Ghi nhớ số 7"); assertEquals(30, runBlocking { r.dao.sources().first().size })
    }
    @Test fun thuVienLocTheoTagNgayVaBoLoc() {
        runBlocking { ghi("Lốp xe mới", "", "Xe"); val b = ghi("Lốp xe cũ", "", "Xe"); r.edit(b) { it.copy(createdAt = System.currentTimeMillis() - 100 * 86_400_000L) }; ghi("Thực đơn", "", "Ăn") }
        man("lib"); cho("Tag ▾"); ui.onNodeWithText("Tag ▾").performScrollTo().performClick(); cho("Lọc theo tag"); ui.onAllNodesWithText("#Xe").onLast().performClick(); het("Thực đơn"); cho("Lốp xe cũ")
        ui.onNodeWithText("Mọi lúc ▾").performScrollTo().performClick(); ui.onNodeWithText("30 ngày").performClick(); het("Lốp xe cũ"); cho("Lốp xe mới"); chup("81-thu-vien-loc"); ui.onNodeWithContentDescription("Bỏ lọc").performScrollTo().performClick(); cho("Thực đơn"); cho("Lốp xe cũ")
    }
    @Test fun timTrongPdfVaToiDungTrang() {
        val id = runBlocking { r.newDraft().also { r.attach(it, tep("hd.pdf", pdf("Mo dau", "Dieu khoan mot", "Gia thue nha", "Dieu khoan hai", "Ket thuc"))).getOrThrow(); r.save(it, "Hợp đồng thuê nhà", ""); app.reader.drain() } }; val f = runBlocking { r.dao.get(id)!!.files[0] }
        man("view:$id:${f.id}:0:0:"); cho("Trang 1 trên 5"); ui.waitUntil(20_000) { ui.onAllNodesWithContentDescription("Tìm trong PDF").fetchSemanticsNodes().isNotEmpty() }; ui.onNodeWithContentDescription("Tìm trong PDF").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("điều khoản"); cho("Có ở 2 trang"); cho("Trang 2 trên 5"); chup("82-tim-trong-pdf"); ui.onNodeWithText("Sau").performClick(); cho("Trang 4 trên 5"); ui.onNodeWithText("Sau").performClick(); cho("Trang 2 trên 5")
        ui.onNode(hasSetTextAction()).performTextReplacement("khong co"); cho("Không thấy trong phần đã đọc"); ui.onNodeWithText("Trang 2 trên 5").performClick(); cho("Tới trang"); ui.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("5"); ui.onNodeWithText("Tới").performClick(); cho("Trang 5 trên 5")
    }
    @Test fun nhieuAnhVuotQuaVaChuTheoDungAnh() {
        val id = runBlocking { r.newDraft().also { listOf("a", "b", "c").forEach { t -> r.attach(it, tep("$t.png", anh("anh $t"))).getOrThrow() }; r.save(it, "Ba ảnh", ""); app.reader.drain(); r.dao.get(it)!!.files.forEachIndexed { i, a -> r.machineText(a.id, 0, "ocr", "chữ của ảnh thứ ${i + 1}", null) } } }
        man("note:$id"); cho("Ảnh 1 trên 3"); cho("chữ của ảnh thứ 1"); ui.onNodeWithText("Ảnh sau").performScrollTo().performClick(); cho("Ảnh 2 trên 3"); cho("chữ của ảnh thứ 2"); assertFalse(co("chữ của ảnh thứ 1")); chup("83-nhieu-anh")
        ui.onNodeWithContentDescription("Ảnh 2, b.png").performScrollTo().performClick(); cho("2 trên 3")
    }
    @Test fun hoSoVaNhacDatNgayKhiSoan() {
        runBlocking { r.addDossier("Xe nhà", "") }; val id = runBlocking { r.newDraft(body = "Thay nhớt") }; man("edit:$id:"); cho("Thêm thông tin"); ui.onNodeWithText("Thêm thông tin").performScrollTo().performClick(); ui.onNodeWithText("Hồ sơ").performScrollTo().performClick(); cho("Thêm vào hồ sơ"); ui.onNodeWithText("Xe nhà").performClick(); ui.waitUntil(5000) { runBlocking { r.dao.dossiersOf(id).size == 1 } }; ui.onNodeWithText("Xong").performClick()
        ui.onNodeWithText("Nhắc lại").performScrollTo().performClick(); cho("Sáng mai 9:00"); ui.onNodeWithText("Sáng mai 9:00").performClick(); ui.onNodeWithText("Lưu nhắc").performClick(); cho("Nhắc: Ngày mai"); assertFalse("chưa lưu thì chưa hẹn báo thức", app.remind.scheduled(id)); chup("84-soan-them-thong-tin")
        ui.onNodeWithText("Thu gọn thông tin").performScrollTo().performClick(); cho("Lưu vào hồ sơ Xe nhà"); ui.chamKhiYen("Lưu"); ui.waitUntil(8000) { runBlocking { r.dao.get(id)!!.note.state == "saved" } }; ui.waitUntil(8000) { app.remind.scheduled(id) }
    }
    @Test fun huyNhacVaHoanTacGiuDungLich() {
        val t = System.currentTimeMillis() + 5 * 86_400_000L; val id = runBlocking { ghi("Đổi bảo hiểm xe").also { r.remind(it, Plan(t, Repeat.YEAR, t)) } }
        man("do:due"); cho("Sắp tới"); ui.onNodeWithContentDescription("Tùy chọn nhắc của Đổi bảo hiểm xe").performClick(); chup("85-nhac-tuy-chon"); ui.onNodeWithText("Hủy nhắc").performClick(); cho("Đã hủy nhắc"); ui.waitUntil(5000) { runBlocking { r.dao.get(id)!!.reminder == null } }; assertFalse(app.remind.scheduled(id))
        ui.onNodeWithText("Hoàn tác").performClick(); ui.waitUntil(5000) { runBlocking { r.dao.get(id)!!.reminder?.plan?.let { it.at == t && it.repeat == Repeat.YEAR } == true } }; ui.waitUntil(5000) { app.remind.scheduled(id) }
    }
    @Test fun boKhoiHoSoHoanTacDuoc() {
        val d = runBlocking { val a = ghi("Báo giá lốp"); r.addDossier("Xe", "").also { r.link(it, listOf(a)) } }; man("dos:$d"); cho("Báo giá lốp"); ui.onNodeWithContentDescription("Bỏ Báo giá lốp khỏi hồ sơ").performClick(); cho("Hồ sơ chưa có gì"); ui.onNodeWithText("Hoàn tác").performClick(); cho("Báo giá lốp"); assertEquals(1, runBlocking { r.dao.inDossier(d).size })
    }

    // ---- Mọi màn chính, sáng và tối, 360 / 384 / 412 / 432dp, chữ 100 / 130 / 200% ----

    private data class Co(val w: Int, val chu: Float, val toi: Boolean)
    private val moi = listOf(360, 384, 412, 432).flatMap { w -> listOf(1f, 1.3f, 2f).flatMap { f -> listOf(false, true).map { Co(w, f, it) } } }
    private fun duLieu(): String = runBlocking {
        val nhom = r.dao.collections().first(); val now = System.currentTimeMillis()
        val a = r.newDraft(source = "Zalo"); r.attach(a, tep("Screenshot_gia.png", anh("Bao gia mam lop", "Mam 18 inch: 7.000.000", "Lop 265/60R18"))).getOrThrow(); r.save(a, "Bảng giá mâm lốp Pajero Sport", "", "Xe"); r.move(listOf(a), nhom[3].id)
        val b = r.newDraft(); r.attach(b, tep("hop-dong.pdf", pdf("HOP DONG THUE NHA", "Trang hai", "Trang ba"))).getOrThrow(); r.save(b, "Hợp đồng thuê nhà 2026", "Chủ nhà hẹn ký lại tháng 3", "Nhà"); r.edit(b) { it.copy(pinned = true) }
        val c = ghi("Bảo hành máy lạnh phòng khách có tên rất dài để thử xuống dòng", "Gọi 0903 123 456\nHạn bảo hành: 25/12/2030\nSerial QX778899", "Máy lạnh"); r.dao.viewed(c, now)
        ghi("Đồ đi Đà Lạt", "☑ áo ấm\n☐ sạc dự phòng", "Du lịch"); ghi("Công thức phở bò", "https://example.com/pho-bo"); val d = r.addDossier("Xe Pajero Sport", "Giấy tờ, bảo dưỡng"); r.link(d, listOf(a)); r.pinDossier(d, true)
        r.saveFired(a, Plan(now - 1000, Repeat.NONE, null, due = true, dueAt = now - 1000)); r.remind(b, Plan(now + 3 * 86_400_000L, Repeat.MONTH, now + 3 * 86_400_000L)); app.reader.drain(); app.prefs.searched("bảo hành"); app.prefs.searched("0903"); a
    }
    private fun moiCo(ten: String, thay: String, noi: @Composable () -> Unit) {
        var co by mutableStateOf(moi[0]); var d = 1f
        ui.moManThat { DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(co.w.dp, 760.dp)) then DeviceConfigurationOverride.FontScale(co.chu) then DeviceConfigurationOverride.DarkMode(co.toi)) { d = androidx.compose.ui.platform.LocalDensity.current.density; NhoTheme(noi) } }
        moi.forEach { c -> co = c; ui.waitForIdle(); cho(thay)
            ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes().filter { it.boundsInRoot.height > 0 && it.boundsInRoot.width > 0 }.forEach { n ->
                val nhan = "${n.config.getOrNull(SemanticsProperties.Text)} ${n.config.getOrNull(SemanticsProperties.ContentDescription)}"
                assertFalse("$ten $c: nút không nhãn", n.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty() && n.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty() && n.config.getOrNull(SemanticsProperties.EditableText) == null)
                assertTrue("$ten $c: $nhan cao ${n.touchBoundsInRoot.height / d}dp", n.touchBoundsInRoot.height >= 47.5f * d || n.boundsInRoot.bottom >= 760 * d - 1 || n.boundsInRoot.height < n.size.height - 1); assertTrue("$ten $c: $nhan tràn trái", n.boundsInRoot.left >= -1)
            }
            if (c.chu == 1f && (c.w == 360 && !c.toi || c.w == 412 && c.toi) || c == Co(360, 2f, false)) chup("$ten-${c.w}-${(c.chu * 100).toInt()}-${if (c.toi) "toi" else "sang"}") }
    }
    @Test fun anhTongQuan() { duLieu(); moiCo("90-tong-quan", "Vừa xem") { Main(app, remember { mutableStateOf(null) }) } }
    @Test fun anhThuVien() { duLieu(); moiCo("91-thu-vien", "Mọi loại") { Main(app, remember { mutableStateOf("lib") }) } }
    @Test fun anhTimKiem() { duLieu(); moiCo("92-tim-kiem", "Tìm gần đây") { Main(app, remember { mutableStateOf("find") }) } }
    @Test fun anhNhacLai() { duLieu(); moiCo("93-nhac-lai", "Đến hạn") { Main(app, remember { mutableStateOf("due") }) } }
    @Test fun anhChiTietAnh() { val a = duLieu(); moiCo("94-chi-tiet-anh", "Bảng giá mâm") { Main(app, remember { mutableStateOf("note:$a") }) } }
    @Test fun anhChiTietChu() { duLieu(); val c = runBlocking { r.dao.active().first().first { it.name.startsWith("Bảo hành") }.note.id }; moiCo("95-chi-tiet-chu", "Thông tin nhận ra") { Main(app, remember { mutableStateOf("note:$c") }) } }
    @Test fun anhCaiDat() { moiCo("96-cai-dat", "Nút ghi nhanh") { Main(app, remember { mutableStateOf("settings") }) } }
    @Test fun anhHuongDan() { moiCo("97-huong-dan", "Lưu trong vài giây") { androidx.compose.material3.Surface { Guide(true, {}, {}) } } }
    @Test fun anhSoan() { duLieu(); val id = runBlocking { r.newDraft().also { r.attach(it, tep("hoa-don.png", anh("HOA DON BAN HANG", "May loc nuoc A8", "Serial QX778899"))).getOrThrow(); app.reader.drain() } }; moiCo("98-soan", "Thêm thông tin") { Editor(app, id, shared = true, onSaved = {}, onClose = {}) } }
    @Test fun anhGhiAm() { app.rec.value = Rec(RecPhase.RECORDING, "gia", 134_000, List(40) { it * 700 }); try { moiCo("99-ghi-am", "Đang ghi âm") { androidx.compose.material3.Surface { RecordScreen(app, "gia", {}, {}) } } } finally { app.rec.value = Rec() } }
}
