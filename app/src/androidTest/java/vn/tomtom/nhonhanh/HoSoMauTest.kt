package vn.tomtom.nhonhanh

import android.app.Instrumentation
import android.content.ClipboardManager
import android.content.Intent
import android.content.IntentFilter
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
import java.io.ByteArrayOutputStream
import java.io.File

/** Chặng 2 của 0.5.0: hồ sơ, mẫu, gợi ý nhắc, nâng cấp và sao lưu cho các phần này. Dữ liệu giả. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class HoSoMauTest {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private val r get() = app.repo
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    private fun chup(ten: String) { ui.waitForIdle(); Thread.sleep(600); sh("screencap -p /sdcard/nnshot/$ten.png") }
    private fun cho(s: String) = try { ui.waitUntil(15_000) { ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) {
        throw AssertionError("chờ '$s' không thấy; đang có: " + ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }) }
    private fun tep(ten: String, vararg dong: String): Uri {
        val b = Bitmap.createBitmap(1000, 1200, Bitmap.Config.ARGB_8888); Canvas(b).apply { drawColor(Color.WHITE); dong.forEachIndexed { i, s -> drawText(s, 50f, 160f + i * 120, Paint().apply { textSize = 54f; isAntiAlias = true }) } }
        val f = File(File(app.cacheDir, "cam").apply { mkdirs() }, ten); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return FileProvider.getUriForFile(app, "${app.packageName}.files", f)
    }
    private suspend fun ghi(t: String, b: String = "", tags: String? = null) = r.newDraft().also { r.save(it, t, b, tags) }
    private suspend fun tim(q: String) = r.search(q).hits.map { it.full.name }
    private fun nhan(s: String, file: String? = null) = Facts.of(listOf(Part(s, file)))

    @Before fun sach() = runBlocking { (r.dao.active().first() + r.dao.drafts().first() + r.dao.trash().first() + r.dao.archived().first()).forEach { r.purge(it.note.id) }; r.dao.dossiers().forEach { r.removeDossier(it.id) }; app.prefs.setShowSeen(true); app.prefs.setSearches(emptyList()); sh("mkdir -p /sdcard/nnshot"); Unit }
    @After fun don() { sach() }

    private suspend fun hoSo(t: String) = r.dao.dossiers().firstOrNull { it.name == t }?.id ?: r.addDossier(t)
    private suspend fun trong(d: String) = r.dao.watchInDossier(d).first().map { it.note.title }.toSet()
    private suspend fun mau(f: Form, t: String, vararg o: Pair<String, String>) = r.newDraft().also { r.form(it, f); r.save(it, t, "", null, o.toMap()) }

    // ---- Dữ liệu ----

    @Test fun motGhiNhoNhieuHoSoXoaHoSoVanConGhiNhoVaTep() = runBlocking {
        val a = r.newDraft(); r.attach(a, tep("mam.png", "Mam 18")).getOrThrow(); r.save(a, "Giá mâm", ""); val b = ghi("Lịch bảo dưỡng"); val xe = hoSo("Xe Pajero"); val nha = hoSo("Mua sắm lớn")
        assertEquals(listOf(a, b), r.link(xe, listOf(a, b))); assertEquals("thêm lần nữa thì không sinh thêm", emptyList<String>(), r.link(xe, listOf(a))); r.link(nha, listOf(a)); assertEquals(setOf(xe, nha), r.dao.dossiersOf(a).toSet())
        val f = r.dao.folders().first().associateBy { it.d.id }; assertEquals(2, f[xe]!!.n); assertEquals("bìa tự lấy ảnh đầu tiên", r.dao.get(a)!!.files[0].id, f[xe]!!.face); assertEquals("không nhân bản tệp", 1, r.dao.refs(r.dao.get(a)!!.files[0].sha256))
        r.trash(listOf(b)); assertEquals("trong thùng rác thì không đếm", 1, r.dao.folders().first().first { it.d.id == xe }.n); r.restore(b); assertEquals("khôi phục thì vẫn còn liên kết", setOf("Giá mâm", "Lịch bảo dưỡng"), trong(xe))
        val lai = r.removeDossier(xe); assertNull(r.dao.dossier(xe)); val x = r.dao.get(a)!!; assertTrue(r.files.file(x.files[0].sha256).exists()); assertNotNull(r.dao.get(b)); assertEquals(listOf(nha), r.dao.dossiersOf(a)); lai(); assertEquals("hoàn tác trả đủ liên kết", setOf("Giá mâm", "Lịch bảo dưỡng"), trong(xe))
        // Sửa ghi nhớ, tạo bản sao: liên kết giữ đúng.
        val e = r.startEdit(a)!!; assertEquals("bản đang sửa không lọt vào hồ sơ", 2, trong(xe).size); r.save(e, "Giá mâm mới", ""); assertTrue("Giá mâm mới" in trong(xe)); val c = r.duplicate(a)!!; assertEquals(setOf(xe, nha), r.dao.dossiersOf(c).toSet())
        r.purge(a); r.purge(b); r.purge(c); assertEquals(0, r.dao.folders().first().first { it.d.id == xe }.n)
    }
    @Test fun biaBiXoaThiHoSoVanMo() = runBlocking {
        val a = r.newDraft(); r.attach(a, tep("bia.png", "bia")).getOrThrow(); r.save(a, "Có bìa", ""); val d = hoSo("Thử bìa"); r.link(d, listOf(a)); val tepBia = r.dao.get(a)!!.files[0].id; r.editDossier(d) { it.copy(cover = tepBia) }; r.purge(a)
        r.dao.folders().first().single().let { assertNull(it.face); assertNull(it.d.cover); assertEquals(0, it.n) }
    }
    @Test fun timVaLocTrongHoSo() = runBlocking {
        val d = hoSo("Đà Lạt"); val a = ghi("Khách sạn Hoa Hồng"); val b = ghi("Vé xe đêm"); ghi("Khách sạn Vũng Tàu"); r.link(d, listOf(a, b))
        assertEquals(listOf("Khách sạn Hoa Hồng"), r.search("khach san", Filter(dossier = d)).hits.map { it.full.name }); assertEquals(setOf("Khách sạn Hoa Hồng", "Vé xe đêm"), tim("da lat").toSet()); assertEquals("Hồ sơ", r.search("da lat").hits[0].where); assertEquals(2, r.search("", Filter(dossier = d)).total)
        assertEquals("cùng hồ sơ là có liên quan", "Cùng hồ sơ Đà Lạt", r.related(a).single().why)
        assertTrue("chỉ cùng chữ khách sạn thì không phải liên quan", r.related(ghi("Khách sạn Nha Trang")).isEmpty())
    }
    @Test fun doiMauBoMauKhongMatGi() = runBlocking {
        val id = mau(Form.WARRANTY, "", "item" to "Tủ lạnh Hitachi", "serial" to "QW778899", "expires" to "25/12/2030", "support" to " ")
        r.dao.get(id)!!.let { assertEquals("không có tiêu đề thì lấy tên trong mẫu", "Tủ lạnh Hitachi", it.name); assertEquals("ô trống không lưu", 3, it.fields.size); assertEquals("Số serial", it.fields.first { f -> f.key == "serial" }.label) }
        r.search("qw778899").hits.single().let { assertEquals("Số serial", it.where) }
        val e = r.startEdit(id)!!; assertFalse("mở ra chưa đổi gì", r.changed(e)); r.form(e, Form.PURCHASE); assertTrue(r.changed(e))
        r.dao.fields(e).associate { it.key to (it.label to it.value) }.let { assertEquals("Tên món" to "Tủ lạnh Hitachi", it["item"]); assertEquals("serial không được thành mã hóa đơn", "Số serial" to "QW778899", it["serial"]); assertEquals("ô mẫu mới không có vẫn giữ nhãn cũ", "Ngày hết hạn" to "25/12/2030", it["expires"]) }
        assertEquals("chưa lưu thì bản gốc y nguyên", "warranty", r.dao.get(id)!!.note.template); r.form(e, null); r.save(e, "", ""); r.dao.get(id)!!.let { assertNull(it.note.template); assertEquals(setOf("Tủ lạnh Hitachi", "QW778899", "25/12/2030"), it.fields.map { f -> f.value }.toSet()) }; assertEquals(1, r.search("qw778899").total)
        // Bỏ sửa thì trả về nguyên trạng; bản sao có ô riêng.
        val s = r.startEdit(id)!!; r.typing(s, "", "", null, mapOf("item" to "khác")); r.discard(s); assertEquals(3, r.dao.fields(id).size); val c = r.duplicate(id)!!; assertEquals(3, r.dao.fields(c).size)
        assertNull("mẫu trống trơn thì không có gì để lưu", r.newDraft().let { r.form(it, Form.TRIP); r.save(it, "", "", null, mapOf("trip" to "  ")) })
    }
    @Test fun goiYNhacHetHanDungVaKhongLap() = runBlocking {
        val nay = java.time.LocalDate.of(2027, 1, 10); val a = mau(Form.WARRANTY, "Máy giặt", "expires" to "20/03/2027"); val b = ghi("Phiếu bảo hành quạt", "Hạn bảo hành: 01/02/2027"); val c = ghi("Bảo hành nồi", "Hạn bảo hành đến 15/03"); mau(Form.WARRANTY, "Đã quá hạn", "expires" to "01/01/2027"); ghi("Bảo hành là gì", "không có ngày"); mau(Form.PURCHASE, "Mua áo", "bought" to "20/03/2027")
        val l = r.expiring(nay); assertEquals("gần nhất trước, thiếu năm để cuối", listOf(b, a, c), l.map { it.full.note.id }); assertEquals(listOf(false, true, false), l.map { it.sure }); assertNull("thiếu năm thì không tự đoán", l[2].day)
        val t = System.currentTimeMillis() + 9_000_000; r.remind(a, Plan(t, Repeat.NONE, t)); assertFalse("đã có lời nhắc thì thôi", a in r.expiring(nay).map { it.full.note.id }); r.dao.put(Reminder.of(a, Plan(t, Repeat.NONE, null))); assertFalse("nhắc xong rồi cũng không gợi ý lại", a in r.expiring(nay).map { it.full.note.id })
        r.confirm(b, Facts.of(listOf(Part("Hạn bảo hành: 01/02/2027"))).single(), state = Known.HIDDEN); assertFalse("đã ẩn gợi ý ở ghi nhớ thì không gợi ý nhắc", b in r.expiring(nay).map { it.full.note.id }); r.trash(listOf(c)); assertTrue(r.expiring(nay).isEmpty())
    }
    @Test fun nangCapVaSaoLuuGiuHoSoVaMau() = runBlocking {
        val goc = File(app.cacheDir, "hs-${System.nanoTime()}").apply { mkdirs() }
        try {
            fun cho(n: String) = File(goc, n).let { d -> Place(File(d, "db/nn.db").also { it.parentFile!!.mkdirs() }, File(d, "blob"), File(d, "restore")) to d }
            val (p, d) = cho("a")
            // Sổ thật của 0.4.x nâng lên, rồi mới thêm hồ sơ và mẫu.
            Db.open(app, p.db.path).let { b -> val x = Repo(b, FileStore(app, d)); val i = x.newDraft(); x.attach(i, tep("cu.png", "x")).getOrThrow(); x.save(i, "Có từ bản cũ", "nội dung cũ", "Cũ"); x.startEdit(i); b.openHelper.writableDatabase.run { veSoCu(this); version = 4 }; b.close() }
            val db = Db.open(app, p.db.path); val x = Repo(db, FileStore(app, d)); val cu = x.dao.active().first().single(); assertEquals("Có từ bản cũ", cu.note.title); assertEquals(1, cu.files.size); assertEquals(1, cu.tags.size); assertNotNull(x.dao.copyOf(cu.note.id)); assertNull(cu.note.template)
            val hs = x.addDossier("Hồ sơ xe", "mô tả"); x.pinDossier(hs, true); x.link(hs, listOf(cu.note.id)); x.editDossier(hs) { it.copy(cover = cu.files[0].id) }; val m = x.newDraft(); x.form(m, Form.WARRANTY); x.save(m, "Phiếu", "", null, mapOf("serial" to "ZX112233")); x.link(hs, listOf(m))
            for (mk in listOf<String?>("mat-khau-gia", null)) {
                val goi = ByteArrayOutputStream().also { Backup(app, p).export(x, it, mk?.toCharArray()) }.toByteArray(); val (p2, d2) = cho("b${mk?.length}")
                Db.open(app, p2.db.path).let { b -> Repo(b, FileStore(app, d2)).run { save(newDraft(), "Sổ cũ", "") }; b.openHelper.writableDatabase.run { veSoCu(this); version = 4 }; b.close() }
                val bk = Backup(app, p2); val mf = bk.prepare(goi.inputStream(), mk?.toCharArray()); assertEquals("ba liên kết: hai ghi nhớ và một nháp đang sửa của ghi nhớ thứ nhất", listOf(1, 3, 1), listOf("dossiers", "links", "fields").map { mf.count(it) }); bk.commit(mf); assertNull(bk.swap.resume())
                Db.open(app, p2.db.path).let { b -> val y = Repo(b, FileStore(app, d2)); y.dao.folders().first().single().let { assertEquals("Hồ sơ xe", it.d.name); assertTrue(it.d.pinned); assertEquals(2, it.n); assertEquals(cu.files[0].id, it.d.cover) }; assertEquals(1, y.search("zx112233", Filter(dossier = hs)).total); assertEquals("warranty", y.dao.get(m)!!.note.template); b.close() }
                bk.undo(); assertNull(bk.swap.resume()); Db.open(app, p2.db.path).let { b -> assertEquals("Sổ cũ", Repo(b, FileStore(app, d2)).dao.active().first().single().note.title); b.close() }
            }
            db.close()
        } finally { goc.deleteRecursively() }
    }

    // ---- Màn hình ----

    @Test fun taoHoSoThemCoSanTaoMoiRoiXoa() {
        val a = runBlocking { ghi("Báo giá lốp"); ghi("Lịch bảo dưỡng"); ghi("Chuyện khác") }; ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("lib") }) } }
        cho("Báo giá lốp"); ui.onNodeWithText("Hồ sơ").performClick(); cho("Chưa có hồ sơ"); chup("68-ho-so-trong"); ui.onNodeWithText("Tạo hồ sơ").performClick(); cho("Tên hồ sơ"); ui.onNodeWithText("Tên hồ sơ").performTextInput("Xe Pajero"); ui.onNodeWithText("Lưu").performClick(); cho("Hồ sơ chưa có gì")
        ui.onNodeWithText("Thêm có sẵn").performClick(); cho("Tìm ghi nhớ để thêm"); ui.onNodeWithText("Báo giá lốp").performClick(); ui.onNodeWithText("Lịch bảo dưỡng").performClick(); cho("Đã chọn 2"); chup("69-chon-them"); ui.onNodeWithText("Thêm 2 ghi nhớ").performClick(); cho("2 ghi nhớ, cập nhật")
        ui.onNodeWithText("Ghi nhớ mới").performClick(); cho("Lưu vào hồ sơ Xe Pajero"); ui.onNodeWithText("Nội dung, mô tả hoặc link").performTextInput("Thay dầu lần tới"); ui.chamKhiYen("Lưu"); cho("3 ghi nhớ, cập nhật"); chup("70-ho-so")
        ui.onNodeWithText("Tìm trong hồ sơ").performTextInput("thay dau"); ui.waitUntil(8000) { ui.onAllNodesWithText("Báo giá lốp").fetchSemanticsNodes().isEmpty() }; cho("Thay dầu lần tới"); ui.onNodeWithContentDescription("Xóa từ khóa").performClick(); cho("Báo giá lốp")
        ui.onNodeWithContentDescription("Bỏ Báo giá lốp khỏi hồ sơ").performClick(); cho("2 ghi nhớ, cập nhật"); assertNotNull(runBlocking { r.dao.active().first().firstOrNull { it.name == "Báo giá lốp" } })
        ui.onNodeWithContentDescription("Tùy chọn hồ sơ").performClick(); ui.onNodeWithText("Xóa hồ sơ").performClick(); cho("vẫn giữ nguyên trong Thư viện"); ui.onAllNodesWithText("Xóa hồ sơ").onLast().performClick(); cho("Đã xóa hồ sơ"); assertEquals(4, runBlocking { r.dao.active().first().size }); ui.onNodeWithText("Hoàn tác").performClick(); cho("Xe Pajero"); assertEquals(2, runBlocking { r.dao.folders().first().single().n }); assertNotNull(a)
    }
    @Test fun dienMauGoiYVaNhacTruocHan() {
        val id = runBlocking { r.newDraft(body = "Phiếu bảo hành tủ lạnh, serial QW778899, hạn bảo hành 25/12/2035") }; ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("edit:$id:") }) } }
        cho("Gợi ý mẫu: Bảo hành"); assertNull("chưa chạm thì không tự áp mẫu", runBlocking { r.dao.get(id)!!.note.template }); ui.onNodeWithText("Gợi ý mẫu: Bảo hành").performScrollTo().performClick(); cho("Bảo hành: điền ô nào cũng được"); cho("Gợi ý: QW778899"); cho("Gợi ý: 25/12/2035"); assertTrue("gợi ý không tự điền", runBlocking { r.dao.fields(id).isEmpty() })
        ui.onNodeWithText("Thiết bị").performScrollTo().performTextInput("Tủ lạnh bếp"); 
        // Ghi rõ mất ở bước nào: lúc chạm gợi ý, lúc đổi mẫu, hay lúc lưu.
        fun o(buoc: String, v: String) = try { ui.waitUntil(5000) { ui.onAllNodes(hasSetTextAction() and hasText(v)).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) { throw AssertionError("$buoc: ô không còn '$v'; trong nháp: ${runBlocking { r.dao.fields(id).map { it.key to it.value } }}") }
        ui.cuonRoiCham("Gợi ý: QW778899"); o("sau khi chạm gợi ý serial", "QW778899"); ui.cuonRoiCham("Gợi ý: 25/12/2035"); o("sau khi chạm gợi ý ngày", "25/12/2035"); o("sau khi chạm gợi ý ngày", "QW778899"); ui.waitForIdle(); chup("71-mau-bao-hanh")
        // Vừa điền xong đổi mẫu ngay: không ô nào được mất.
        ui.onNodeWithText("Thêm thông tin").performScrollTo().performClick(); cho("Thu gọn thông tin")
        ui.onNodeWithText("Mẫu: Bảo hành", substring = true).performScrollTo().performClick(); ui.onNodeWithText("Hóa đơn, mua sắm").performClick(); cho("Thông tin từ mẫu trước"); o("sau khi đổi sang mẫu khác", "QW778899"); o("sau khi đổi sang mẫu khác", "25/12/2035"); ui.onNodeWithText("Mẫu: Hóa đơn", substring = true).performScrollTo().performClick(); ui.onNodeWithText("Bảo hành").performClick(); cho("Bảo hành: điền"); o("sau khi đổi lại mẫu cũ", "QW778899")
        ui.chamKhiYen("Lưu"); ui.waitUntil(8000) { runBlocking { r.dao.get(id)!!.note.state == "saved" } }; assertEquals(mapOf("item" to "Tủ lạnh bếp", "serial" to "QW778899", "expires" to "25/12/2035"), runBlocking { r.dao.fields(id).associate { it.key to it.value } })
        cho("Đã lưu"); ui.waitUntil(8000) { ui.onAllNodesWithText("Xem").fetchSemanticsNodes().size == 1 }; ui.onNodeWithText("Xem").performClick(); cho("Tủ lạnh bếp"); cho("Tạo nhắc"); chup("72-chi-tiet-mau"); ui.onNodeWithText("Tạo nhắc").performScrollTo().performClick(); cho("Xác nhận và tạo nhắc"); ui.onNodeWithText("Lưu nhắc").assertDoesNotExist(); ui.onNodeWithText("Xác nhận và tạo nhắc").performClick(); cho("Hết hạn ngày 25/12/2035"); cho("Trước 30 ngày"); chup("73-nhac-truoc-han"); assertNull(runBlocking { r.dao.get(id)!!.reminder }); ui.onNodeWithText("Lưu nhắc").performClick(); ui.waitUntil(5000) { runBlocking { r.dao.get(id)!!.reminder != null } }
        assertEquals("mặc định nhắc trước 7 ngày", java.time.LocalDate.of(2035, 12, 18), java.time.Instant.ofEpochMilli(runBlocking { r.dao.get(id)!!.reminder!!.at!! }).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
    }
    @Test fun nhacLaiMucNenXemLai() {
        val id = runBlocking { ghi("Phiếu bảo hành quạt", "Hạn bảo hành: 01/02/2035"); mau(Form.WARRANTY, "Máy giặt", "expires" to "20/03/2034") }; ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("do:due") }) } }
        cho("Nên xem lại"); cho("Hết hạn 20/03/2034"); cho("chưa xác nhận"); chup("74-nen-xem-lai"); ui.onAllNodesWithText("Bỏ qua")[1].performScrollTo().performClick(); ui.waitUntil(5000) { ui.onAllNodesWithText("Phiếu bảo hành quạt").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithText("Tạo nhắc").performScrollTo().performClick(); cho("Lưu nhắc"); ui.onNodeWithText("Đúng ngày").performClick(); ui.onNodeWithText("Lưu nhắc").performClick(); cho("Sắp tới"); ui.waitUntil(5000) { ui.onAllNodesWithText("Tạo nhắc").fetchSemanticsNodes().isEmpty() }; assertNotNull(runBlocking { r.dao.get(id)!!.reminder })
    }
    @Test fun themNhieuGhiNhoVaoHoSoTuThuVien() {
        val d = runBlocking { ghi("Một"); ghi("Hai"); hoSo("Gom lại") }; ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("lib") }) } }; cho("Hai"); ui.onNodeWithText("Hai").nhanGiu(ui); cho("Đã chọn 1"); ui.onNodeWithText("Chọn tất cả").performClick(); ui.onNodeWithText("Thêm vào hồ sơ").performScrollTo().performClick(); cho("Gom lại"); ui.onNodeWithText("Gom lại").performClick()
        cho("Đã thêm 2 ghi nhớ vào hồ sơ Gom lại"); assertEquals(setOf("Một", "Hai"), runBlocking { trong(d) }); ui.onNodeWithText("Hoàn tác").performClick(); ui.waitUntil(5000) { runBlocking { trong(d).isEmpty() } }
    }

    private data class Co(val w: Int, val chu: Float, val toi: Boolean)
    @Test fun hoSoVaMauOMoiCo() {
        val moi = listOf(360, 384, 412).flatMap { w -> listOf(1f, 1.3f, 2f).flatMap { f -> listOf(false, true).map { Co(w, f, it) } } }
        val (d, nhap) = runBlocking { val d = hoSo("Xe Pajero gia đình"); r.editDossier(d) { it.copy(about = "Phụ tùng, báo giá và lịch bảo dưỡng") }; r.pinDossier(d, true); val a = r.newDraft(); r.attach(a, tep("mam.png", "Mam 18")).getOrThrow(); r.save(a, "Giá mâm Pajero Sport", ""); r.link(d, listOf(a, ghi("Lịch bảo dưỡng 40.000 km"), mau(Form.WARRANTY, "Bình ắc quy", "expires" to "20/03/2034", "support" to "0903123456")))
            d to r.newDraft().also { r.form(it, Form.PURCHASE); r.typing(it, "", "", null, mapOf("item" to "Lốp xe", "bought" to "20/03")) } }
        var co by mutableStateOf(moi[0]); var man by mutableStateOf(0)
        ui.moManThat { DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(co.w.dp, 640.dp)) then DeviceConfigurationOverride.FontScale(co.chu) then DeviceConfigurationOverride.DarkMode(co.toi)) { NhoTheme { key(man) { when (man) { 0 -> Main(app, remember { mutableStateOf("dos:$d") }); 1 -> Editor(app, nhap, onSaved = {}, onClose = {}); 2 -> Main(app, remember { mutableStateOf("lib:dos") }); else -> Main(app, remember { mutableStateOf("do:home") }) } } } } }
        for (m in 0..3) { man = m; moi.forEach { c -> co = c; ui.waitForIdle(); cho(listOf("Thêm có sẵn", "Chưa đủ ngày/tháng/năm", "Tạo hồ sơ", "Hồ sơ đã ghim")[m])
            when (m) { 0 -> listOf("Thêm có sẵn", "Ghi nhớ mới").forEach { ui.onNodeWithText(it).assertIsDisplayed().assertHeightIsAtLeast(48.dp) }; 1 -> { ui.onNodeWithText("Tên món").performScrollTo(); ui.onNodeWithText("Lưu").assertIsDisplayed().assertHeightIsAtLeast(48.dp) }; 2 -> ui.onNodeWithText("Hồ sơ").assertIsDisplayed().assertHeightIsAtLeast(48.dp); else -> ui.onNodeWithText("Tất cả hồ sơ").performScrollTo().assertIsDisplayed() }
            if (c in listOf(Co(384, 1f, false), Co(384, 1f, true), Co(360, 2f, false))) chup("7${5 + m}-${listOf("ho-so", "mau", "ds-ho-so", "tong-quan")[m]}-${c.w}-${(c.chu * 100).toInt()}${if (c.toi) "-toi" else ""}") } }
        runBlocking { r.discard(nhap) }
    }
}
