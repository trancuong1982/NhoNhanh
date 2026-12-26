package vn.tomtom.nhonhanh

import android.database.sqlite.SQLiteDatabase
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Các lỗi của 0.6.0-rc1: hồ sơ khi sửa ghi nhớ cũ, tag thừa từ ô tìm, lọc ngày qua nửa đêm, nhãn ảnh. Dữ liệu giả. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SuaRc060Test {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private val r get() = app.repo
    private val gio = Clock.now
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    private fun chup(ten: String) { ui.waitForIdle(); Thread.sleep(500); sh("screencap -p /sdcard/nnshot/$ten.png") }
    private fun co(s: String) = ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun cho(s: String, ms: Long = 15_000) = try { ui.waitUntil(ms) { co(s) } } catch (e: Throwable) {
        throw AssertionError("chờ '$s' không thấy; đang có: " + ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }) }
    private fun het(s: String, ms: Long = 8000) = try { ui.waitUntil(ms) { !co(s) } } catch (e: Throwable) { throw AssertionError("'$s' vẫn còn trên màn") }
    private fun tep(ten: String, b: ByteArray): Uri = FileProvider.getUriForFile(app, "${app.packageName}.files", File(File(app.cacheDir, "cam").apply { mkdirs() }, ten).apply { writeBytes(b) })
    private fun anh(s: String) = ByteArrayOutputStream().also { o -> Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(Color.WHITE); drawText(s, 40f, 120f, Paint().apply { textSize = 40f; isAntiAlias = true }) } }.compress(Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()
    private fun pdf(vararg trang: String) = ByteArrayOutputStream().also { o -> PdfDocument().apply { trang.forEachIndexed { i, s -> val p = startPage(PdfDocument.PageInfo.Builder(400, 500, i + 1).create()); p.canvas.drawText(s, 30f, 90f, Paint().apply { textSize = 26f; isAntiAlias = true }); finishPage(p) }; writeTo(o); close() } }.toByteArray()
    private suspend fun ghi(t: String, b: String = "", tags: String? = null) = r.newDraft().also { r.save(it, t, b, tags) }
    private fun man(route: String?) = ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf(route) }) } }
    private suspend fun hs(id: String, x: Repo = r) = x.dao.dossiersOf(id).toSet()

    @Before fun sach() = runBlocking {
        Clock.now = gio; (r.dao.active().first() + r.dao.drafts().first() + r.dao.trash().first() + r.dao.archived().first()).forEach { r.purge(it.note.id) }; r.dao.dossiers().forEach { r.removeDossier(it.id) }
        app.labels.clear(); app.prefs.run { setPins(null); setQuick(Prefs.QUICK); setShowSeen(true); folded.value.forEach { fold(it, false) }; hidden.value.forEach { hide(it, false) } }; sh("mkdir -p /sdcard/nnshot"); Unit
    }
    @After fun don() { sach() }

    // ---- P1: hồ sơ khi sửa ghi nhớ cũ ----

    @Test fun suaThemBotHoSoLuuCungNoiDung() = runBlocking {
        val (xe, bd, giay, nha) = listOf("Xe", "Bảo dưỡng", "Giấy tờ", "Nhà").map { r.addDossier(it) }; val a = ghi("Thay nhớt", "cũ", "Xe"); r.link(xe, listOf(a)); val vao = r.dao.links(a).single().addedAt; Thread.sleep(5)
        // Thêm một.
        var c = r.startEdit(a)!!; assertEquals("nháp thấy đúng hồ sơ gốc", setOf(xe), hs(c)); assertFalse("chưa đổi gì", r.changed(c)); r.link(bd, listOf(c)); assertTrue("chỉ đổi hồ sơ cũng là có thay đổi", r.changed(c)); assertEquals("chưa Lưu thì bản gốc chưa đổi", setOf(xe), hs(a))
        assertEquals(a, r.save(c, "Thay nhớt", "cũ", "Xe")); assertEquals(setOf(xe, bd), hs(a)); assertEquals("liên kết cũ giữ nguyên thời điểm", vao, r.dao.links(a).first { it.dossierId == xe }.addedAt); assertNull(r.dao.get(c)); assertEquals("cũ", r.dao.get(a)!!.note.body)
        // Bớt một, thêm hai, đổi cả chữ.
        c = r.startEdit(a)!!; r.unlink(xe, listOf(c)); r.link(giay, listOf(c)); r.link(nha, listOf(c)); r.save(c, "Thay nhớt", "mới", "Xe"); assertEquals(setOf(bd, giay, nha), hs(a)); assertEquals("mới", r.dao.get(a)!!.note.body)
        // Bớt hết.
        c = r.startEdit(a)!!; listOf(bd, giay, nha).forEach { r.unlink(it, listOf(c)) }; r.save(c, "Thay nhớt", "mới", "Xe"); assertEquals(emptySet<String>(), hs(a)); assertEquals("hồ sơ không mất theo", 4, r.dao.dossiers().size)
        // Không đổi hồ sơ, chỉ đổi chữ.
        r.link(xe, listOf(a)); c = r.startEdit(a)!!; r.save(c, "Thay nhớt", "lần ba", "Xe"); assertEquals(setOf(xe), hs(a)); assertEquals("nháp không làm sai số đếm", 1, r.dao.folders().first().first { it.d.id == xe }.n)
    }
    @Test fun boNhapGiuNguyenLienKetGoc() = runBlocking {
        val xe = r.addDossier("Xe"); val bd = r.addDossier("Bảo dưỡng"); val a = ghi("Ghi nhớ A"); r.link(xe, listOf(a)); val truoc = r.dao.links(a) to r.dao.dossiers().associate { it.id to it.updatedAt }; Thread.sleep(5)
        val c = r.startEdit(a)!!; r.link(bd, listOf(c)); r.unlink(xe, listOf(c)); r.discard(c); assertEquals("kể cả ngày cập nhật của hồ sơ", truoc, r.dao.links(a) to r.dao.dossiers().associate { it.id to it.updatedAt })
    }
    @Test fun giuNhapMoLaiConLuaChonHoSo() = runBlocking {
        val xe = r.addDossier("Xe"); val bd = r.addDossier("Bảo dưỡng"); val a = ghi("Ghi nhớ A"); r.link(xe, listOf(a)); val c = r.startEdit(a)!!; r.link(bd, listOf(c)); r.unlink(xe, listOf(c))
        assertEquals("mở lại đúng nháp cũ", c, r.startEdit(a)); assertEquals(setOf(bd), hs(c)); assertEquals(setOf(xe), hs(a)); r.save(c, "Ghi nhớ A", ""); assertEquals(setOf(bd), hs(a))
    }
    /** Đang có nháp mà đổi hồ sơ từ Thư viện hoặc màn Hồ sơ: lưu nháp sau đó không được đảo ngược. */
    @Test fun doiHoSoTuNoiKhacKhiDangCoNhap() = runBlocking {
        val (xe, bd, nha) = listOf("Xe", "Bảo dưỡng", "Nhà").map { r.addDossier(it) }; val a = ghi("Ghi nhớ A"); r.link(xe, listOf(a)); val c = r.startEdit(a)!!; r.link(nha, listOf(c))
        r.link(bd, listOf(a)); r.unlink(xe, listOf(a)); r.save(c, "Ghi nhớ A", ""); assertEquals(setOf(bd, nha), hs(a))
    }
    /** Nháp sửa dở của 0.5.0 và rc1 không mang hồ sơ của bản gốc. Cài đè hoặc khôi phục bản sao lưu cũ rồi lưu nháp đó: không được rời hồ sơ. */
    @Test fun nhapCuCuaBanTruocKhongLamRoiHoSo() = runBlocking {
        val goc = File(app.cacheDir, "hs8-${System.nanoTime()}").apply { mkdirs() }
        try {
            fun cho(n: String) = File(goc, n).let { d -> Place(File(d, "db/nn.db").also { it.parentFile!!.mkdirs() }, File(d, "blob"), File(d, "restore")) to d }
            val (p, d) = cho("a"); val db = Db.open(app, p.db.path); val x = Repo(db, FileStore(app, d)); val xe = x.addDossier("Xe"); val bd = x.addDossier("Bảo dưỡng"); val a = x.newDraft(); x.save(a, "Ghi nhớ A", "cũ"); x.link(xe, listOf(a)); val c = x.startEdit(a)!!
            // Đúng trạng thái rc1 để lại: nháp chỉ có hồ sơ vừa chọn thêm, thiếu hồ sơ gốc.
            db.openHelper.writableDatabase.run { execSQL("DELETE FROM dossier_note WHERE noteId='$c'"); execSQL("INSERT INTO dossier_note VALUES('$bd','$c',1)"); version = 7 }
            val goi = ByteArrayOutputStream().also { Backup(app, p).export(x, it, "mat-khau-gia".toCharArray()) }.toByteArray(); db.close()
            suspend fun kiem(ten: String, f: File, thu: File) = Db.open(app, f.path).let { b -> val y = Repo(b, FileStore(app, thu)); assertEquals("$ten: nâng cấu trúc", 8, b.openHelper.writableDatabase.version); assertEquals(ten, setOf(xe, bd), hs(c, y)); assertEquals(ten, setOf(xe), hs(a, y)); y.save(c, "Ghi nhớ A", "mới"); assertEquals(ten, setOf(xe, bd), hs(a, y)); assertEquals("mới", y.dao.get(a)!!.note.body); b.close() }
            assertEquals(7, SQLiteDatabase.openDatabase(p.db.path, null, 0).use { it.version }); kiem("cài đè", p.db, d)
            val (p2, d2) = cho("b"); Db.open(app, p2.db.path).let { b -> Repo(b, FileStore(app, d2)).run { save(newDraft(), "Sổ khác", "") }; b.close() }; val bk = Backup(app, p2); bk.commit(bk.prepare(goi.inputStream(), "mat-khau-gia".toCharArray())); assertNull(bk.swap.resume()); kiem("khôi phục", p2.db, d2)
        } finally { goc.deleteRecursively() }
    }
    /** Đúng các bước người dùng báo: mở A, Sửa, Thêm thông tin, Hồ sơ, chọn Bảo dưỡng, Lưu. */
    @Test fun suaHoSoTrenManHinh() {
        val (a, xe, bd) = runBlocking { val x = r.addDossier("Xe"); val b = r.addDossier("Bảo dưỡng"); val a = ghi("Thay nhớt định kỳ"); r.link(x, listOf(a)); Triple(a, x, b) }
        man("note:$a"); cho("Thay nhớt định kỳ"); ui.onNodeWithText("Sửa").performClick(); cho("Lưu vào hồ sơ Xe"); if (!co("Thu gọn thông tin")) ui.onNodeWithText("Thêm thông tin").performScrollTo().performClick(); cho("Hồ sơ (1)"); ui.onNodeWithText("Hồ sơ (1)").performScrollTo().performClick(); cho("Thêm vào hồ sơ"); chup("86-sua-ho-so")
        ui.onNode(hasText("Bảo dưỡng") and hasClickAction()).performClick(); cho("Hồ sơ (2)"); ui.onNodeWithText("Xong").performClick(); ui.chamKhiYen("Lưu"); ui.waitUntil(8000) { runBlocking { hs(a) == setOf(xe, bd) } }; cho("Chia sẻ"); ui.waitUntil(8000) { runBlocking { r.dao.copyOf(a) == null } }
        // Sửa lần nữa, bỏ Xe rồi đóng: hỏi giữ hay bỏ dù chưa đổi chữ. Chọn Bỏ thì mọi thứ như cũ.
        ui.onNodeWithText("Sửa").performClick(); cho("Hồ sơ (2)"); ui.onNodeWithText("Hồ sơ (2)").performScrollTo().performClick(); cho("Thêm vào hồ sơ"); ui.onNode(hasText("Xe") and hasClickAction()).performClick(); cho("Hồ sơ (1)"); ui.onNodeWithText("Xong").performClick(); ui.onNodeWithContentDescription("Đóng").performClick(); cho("Giữ lại phần đang sửa?"); ui.onNodeWithText("Bỏ").performClick(); ui.waitUntil(8000) { runBlocking { r.dao.copyOf(a) == null } }; assertEquals(setOf(xe, bd), runBlocking { hs(a) })
    }

    // ---- P2: tag ----

    @Test fun tuKhoaTimTagKhongThanhTag() {
        val a = runBlocking { listOf("Bảo hành máy lạnh", "Xe", "Nhà", "Du lịch", "Hóa đơn", "Thuốc", "Trường học", "Ăn uống", "Quà").forEachIndexed { i, t -> ghi("Mẫu $i", "", t) }; ghi("Phiếu mới") }; fun tag() = runBlocking { r.dao.get(a)!!.tags.map { it.name } }
        fun mo() { ui.onNodeWithContentDescription("Tùy chọn khác").performClick(); ui.onNodeWithText("Thêm tag").performClick(); cho("Tìm tag đã dùng") }
        man("note:$a"); cho("Phiếu mới"); mo(); ui.onNode(hasSetTextAction()).performTextInput("bao han"); ui.waitForIdle(); ui.onNodeWithText("Thêm").assertIsNotEnabled(); ui.onNodeWithText("#Xe").assertDoesNotExist(); chup("87-tim-tag"); ui.onNodeWithText("#Bảo hành máy lạnh").performClick(); ui.onNodeWithText("Thêm").performClick()
        ui.waitUntil(5000) { tag().isNotEmpty() }; assertEquals(listOf("Bảo hành máy lạnh"), tag()); assertEquals("không sinh tag từ từ khóa", 9, runBlocking { r.dao.allTags().first().size })
        // Tạo tag mới là việc riêng; tên trùng tag cũ chỉ khác dấu thì dùng tag cũ.
        mo(); ui.onNodeWithText("Tạo tag mới").performScrollTo().performClick(); cho("Tên tag mới"); ui.onAllNodes(hasSetTextAction()).onLast().performTextInput("Tủ lạnh, hoa don"); chup("88-tao-tag"); ui.onNodeWithText("Thêm").performClick(); ui.waitUntil(5000) { tag().size == 3 }; assertEquals(setOf("Bảo hành máy lạnh", "Tủ lạnh", "Hóa đơn"), tag().toSet()); assertEquals(10, runBlocking { r.dao.allTags().first().size })
    }

    // ---- P2: ngày ----

    /** Màn để yên qua nửa đêm: bộ lọc và nhãn ngày tự đổi nhờ nhịp phút của Android, không cần chạm. Rồi đổi múi giờ, rồi quay lại app. */
    @Test fun locNgayTuDoiQuaNuaDemMuiGioVaQuayLai() {
        val hcm = ZoneId.of("Asia/Ho_Chi_Minh"); val nay = LocalDate.now(hcm); fun luc(d: LocalDate, h: Int) = d.atTime(h, 30).atZone(hcm).toInstant().toEpochMilli()
        runBlocking { val a = ghi("Lưu tối nay"); r.edit(a) { it.copy(createdAt = luc(nay, 23)) }; val b = ghi("Lưu sáu ngày trước"); r.edit(b) { it.copy(createdAt = luc(nay.minusDays(6), 9)) } }
        Clock.now = { nay to hcm }; man("lib"); cho("Lưu tối nay"); fun loc(tu: String, sang: String) { ui.onNodeWithText("$tu ▾").performScrollTo().performClick(); ui.onNode(hasText(sang) and hasAnyAncestor(isPopup())).performClick(); ui.waitForIdle() }
        loc("Mọi lúc", "Hôm nay"); het("Lưu sáu ngày trước"); cho("Lưu tối nay"); Clock.now = { nay.plusDays(1) to hcm }; het("Lưu tối nay", 75_000)
        // 7 ngày tính cả hôm nay: sang ngày mới thì mục sáu ngày trước rơi ra. Quay lại app thì tính lại ngay.
        loc("Hôm nay", "7 ngày"); cho("Lưu tối nay"); assertFalse(co("Lưu sáu ngày trước")); fun quayLai() { ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); ui.waitForIdle() }
        Clock.now = { nay to hcm }; quayLai(); cho("Lưu sáu ngày trước")
        // 23:30 ở TP.HCM đã là ngày hôm sau ở Auckland: cùng "hôm nay" là ngày hôm sau thì mục này nằm trong bộ lọc.
        loc("7 ngày", "Hôm nay"); Clock.now = { nay.plusDays(1) to hcm }; quayLai(); het("Lưu tối nay"); Clock.now = { nay.plusDays(1) to ZoneId.of("Pacific/Auckland") }; quayLai(); cho("Lưu tối nay")
    }

    // ---- Giao diện ----

    @Test fun nutGhiNhoKhongDeLenTheVaKhiChon() {
        runBlocking { repeat(12) { ghi("Thẻ số $it") } }; man("lib"); cho("Thẻ số 11"); val nut = ui.onNodeWithContentDescription("Ghi nhớ mới").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        ui.onAllNodesWithText("Thẻ số", substring = true).fetchSemanticsNodes().forEach { assertFalse("nút đè lên thẻ", it.boundsInRoot.overlaps(nut)) }
        ui.onNodeWithText("Thẻ số 11").nhanGiu(ui); cho("Đã chọn 1"); ui.onNodeWithContentDescription("Ghi nhớ mới").assertDoesNotExist(); ui.onNodeWithContentDescription("Bỏ chọn").performClick(); ui.onNodeWithContentDescription("Ghi nhớ mới").performClick(); cho("Nội dung, mô tả")
    }
    @Test fun anhChuaDatTenHienNhanTuChuTrongAnh() {
        val (a, b, c) = runBlocking {
            fun suspendAnh(t: String) = tep("$t.png", anh(t)); val l = listOf("Hóa đơn tiền điện", "Đơn thuốc An Bình", "").map { t -> r.newDraft().also { r.attach(it, suspendAnh(t.ifEmpty { "trong" })).getOrThrow(); r.save(it, "", "") } }
            app.reader.drain(); l.forEachIndexed { i, id -> r.machineText(r.dao.get(id)!!.files[0].id, 0, "ocr", listOf("9:41 4G\nHóa đơn tiền điện tháng 11", "Đơn thuốc phòng khám An Bình", "")[i], null) }; Triple(l[0], l[1], l[2]) }
        man("lib"); cho("Ảnh “Hóa đơn tiền điện tháng 11”"); cho("Ảnh “Đơn thuốc phòng khám An Bình”"); cho("Ảnh chưa đặt tên"); chup("89-nhan-anh")
        listOf(a, b, c).forEach { assertEquals("không ghi vào tiêu đề", "", runBlocking { r.dao.get(it)!!.note.title }) }
        ui.onNodeWithText("Ảnh “Hóa đơn tiền điện tháng 11”").performClick(); cho("Nhãn gợi ý từ chữ trong ảnh"); ui.onNodeWithContentDescription("Quay lại").performClick(); cho("Đơn thuốc")
        // Người dùng đặt tên thì dùng đúng tên đó; sửa chữ trong ảnh thì nhãn đổi theo.
        runBlocking { val e = r.startEdit(a)!!; r.save(e, "Tiền điện nhà", ""); r.userText(r.dao.get(b)!!.files[0].id, 0, "Toa thuốc mẹ") }; cho("Tiền điện nhà"); cho("Ảnh “Toa thuốc mẹ”"); assertFalse(co("Hóa đơn tiền điện tháng 11"))
    }
    /** Ba PDF không tiêu đề, không tag, serial chỉ ở trang 2 và gần giống nhau. */
    @Test fun timSerialTrangHaiGiuaCacPdfGanGiong() {
        runBlocking { listOf("QX778891", "QX778819", "QX7788914").forEachIndexed { i, s -> r.newDraft().also { r.attach(it, tep("hoa-don-${i + 1}.pdf", pdf("HOA DON BAN HANG", "Serial $s", "Cam on quy khach"))).getOrThrow(); r.save(it, "", "") } }; app.reader.drain() }
        man("do:find"); cho("Bộ lọc"); ui.onNode(hasSetTextAction()).performTextInput("QX778891"); cho("1 kết quả khớp đủ, 1 chỉ trùng một phần"); cho("Chỉ trùng một phần số, mã"); assertFalse("serial đảo số không được lẫn vào", co("hoa-don-2.pdf")); chup("79-serial-gan-giong")
        ui.onNodeWithText("hoa-don-1.pdf").performClick(); cho("Trang 2 trên 3"); ui.onNodeWithContentDescription("Quay lại").performClick(); cho("1 kết quả khớp đủ"); ui.onNode(hasSetTextAction()).performTextReplacement("QX778819"); cho("1 kết quả"); ui.onNodeWithText("hoa-don-2.pdf").performClick(); cho("Trang 2 trên 3")
    }
}
