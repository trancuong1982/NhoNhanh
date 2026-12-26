package vn.tomtom.nhonhanh

import android.app.Instrumentation
import android.content.ClipboardManager
import android.content.Intent
import android.content.IntentFilter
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

/** Đưa sổ về đúng cấu trúc phiên bản 6 (0.5.0-rc1): ô của mẫu dùng chung key, chưa có nguồn. */
fun veSo6(d: androidx.sqlite.db.SupportSQLiteDatabase) {
    d.execSQL("DROP TABLE field"); d.execSQL("CREATE TABLE field (noteId TEXT NOT NULL, `key` TEXT NOT NULL, label TEXT NOT NULL, value TEXT NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(noteId, `key`), FOREIGN KEY(noteId) REFERENCES note(id) ON UPDATE NO ACTION ON DELETE CASCADE )")
    d.execSQL("CREATE TABLE f6 (id TEXT NOT NULL, noteId TEXT NOT NULL, kind TEXT NOT NULL, label TEXT NOT NULL, value TEXT NOT NULL, raw TEXT NOT NULL, attachmentId TEXT, page INTEGER NOT NULL, state TEXT NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(noteId) REFERENCES note(id) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(attachmentId) REFERENCES attachment(id) ON UPDATE NO ACTION ON DELETE SET NULL )")
    d.execSQL("INSERT INTO f6 SELECT id,noteId,kind,label,value,raw,attachmentId,page,state,createdAt FROM fact"); d.execSQL("DROP TABLE fact"); d.execSQL("ALTER TABLE f6 RENAME TO fact"); d.execSQL("CREATE INDEX index_fact_noteId ON fact (noteId)"); d.execSQL("CREATE INDEX index_fact_attachmentId ON fact (attachmentId)"); boCot(d, "temp")
}

/** Các ca lỗi báo sau 0.5.0-rc1. Dữ liệu giả. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SuaRc2Test {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private val r get() = app.repo
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    private fun chup(ten: String) { ui.waitForIdle(); Thread.sleep(600); sh("screencap -p /sdcard/nnshot/$ten.png") }
    private fun cho(s: String) = try { ui.waitUntil(15_000) { ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) {
        throw AssertionError("chờ '$s' không thấy; đang có: " + ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }) }
    private fun gui(ten: String, b: ByteArray): Uri = FileProvider.getUriForFile(app, "${app.packageName}.files", File(File(app.cacheDir, "cam").apply { mkdirs() }, ten).apply { writeBytes(b) })
    private fun anh(ten: String, vararg dong: String): Uri { val b = Bitmap.createBitmap(1000, 1200, Bitmap.Config.ARGB_8888); Canvas(b).apply { drawColor(Color.WHITE); dong.forEachIndexed { i, s -> drawText(s, 50f, 160f + i * 120, Paint().apply { textSize = 54f; isAntiAlias = true }) } }; return gui(ten, ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()) }
    private fun pdf(ten: String, vararg trang: String): Uri { val d = PdfDocument(); trang.forEachIndexed { i, s -> val p = d.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create()); p.canvas.drawText(s, 60f, 120f, Paint().apply { textSize = 28f }); d.finishPage(p) }; return gui(ten, ByteArrayOutputStream().also { d.writeTo(it); d.close() }.toByteArray()) }
    private suspend fun ghi(t: String, b: String = "", tags: String? = null) = r.newDraft().also { r.save(it, t, b, tags) }
    private suspend fun mau(x: Repo, f: Form, t: String, o: Map<String, String>) = x.newDraft().also { x.form(it, f); x.save(it, t, "", null, o) }
    private suspend fun o(x: Repo, id: String) = x.dao.fields(id).associate { it.key to (it.label to it.value) }

    @Before fun sach() = runBlocking { (r.dao.active().first() + r.dao.drafts().first() + r.dao.trash().first() + r.dao.archived().first()).forEach { r.purge(it.note.id) }; r.dao.dossiers().forEach { r.removeDossier(it.id) }; app.prefs.setSearches(emptyList()); sh("mkdir -p /sdcard/nnshot"); Unit }
    @After fun don() { sach() }

    // ---- Đổi mẫu ----

    @Test fun baoHanhSangHoaDonVaCuocHopDungNghia() = runBlocking {
        val id = mau(r, Form.WARRANTY, "Tủ lạnh", mapOf("serial" to "QW778899", "bought" to "25/12/2026")); val e = r.startEdit(id)!!
        r.form(e, Form.PURCHASE); assertEquals("ngày mua đi theo, serial giữ nguyên nhãn", mapOf("bought" to ("Ngày mua" to "25/12/2026"), "serial" to ("Số serial" to "QW778899")), o(r, e))
        r.form(e, Form.MEETING); r.save(e, "Tủ lạnh", ""); assertEquals("ngày mua không được thành ngày họp", mapOf("bought" to ("Ngày mua" to "25/12/2026"), "serial" to ("Số serial" to "QW778899")), o(r, id)); assertEquals("meeting", r.dao.get(id)!!.note.template)
        assertEquals("tìm vẫn chỉ đúng loại số", "Số serial", r.search("qw778899").hits.single().where)
    }
    /** Cả 30 cặp mẫu: đổi đi, đổi về, lưu, sửa, rồi sao lưu và khôi phục có và không mật khẩu. Không ô nào đổi nghĩa, không giá trị nào mất. */
    @Test fun doiQuaLaiSauMauRoiSaoLuu() = runBlocking {
        val goc = File(app.cacheDir, "sm-${System.nanoTime()}").apply { mkdirs() }
        try {
            fun noi(n: String) = File(goc, n).let { d -> Place(File(d, "db/nn.db").also { it.parentFile!!.mkdirs() }, File(d, "blob"), File(d, "restore")) to d }
            val (p, d) = noi("a"); val db = Db.open(app, p.db.path); val x = Repo(db, FileStore(app, d)); val mong = LinkedHashMap<String, Map<String, Pair<String, String>>>()
            for (a in Form.entries) for (b in Form.entries) if (a != b) {
                val gia = a.slots.associate { it.key to "${a.code}-${it.key}" }; val id = mau(x, a, "$a sang $b", gia); val dau = a.slots.associate { it.key to (it.label to gia.getValue(it.key)) }; assertEquals(dau, o(x, id))
                val sau = a.slots.associate { s -> s.key to ((b.slot(s.key)?.label ?: s.label) to gia.getValue(s.key)) }
                val e = x.startEdit(id)!!; x.form(e, b); assertEquals("$a sang $b", sau, o(x, e)); x.form(e, a); assertEquals("$a sang $b rồi về", dau, o(x, e)); x.form(e, b)
                // Điền thêm một ô của mẫu mới, lưu, rồi mở sửa và lưu lần nữa.
                val them = b.slots.last { a.slot(it.key) == null }; x.save(e, "$a sang $b", "", null, gia + (them.key to "thêm")); val cuoi = sau + (them.key to (them.label to "thêm")); assertEquals(cuoi, o(x, id))
                x.save(x.startEdit(id)!!, "$a sang $b", "sửa chữ khác"); assertEquals(cuoi, o(x, id)); mong[id] = cuoi
            }
            for (mk in listOf<String?>("mat-khau-gia", null)) {
                val goi = ByteArrayOutputStream().also { Backup(app, p).export(x, it, mk?.toCharArray()) }.toByteArray(); val (p2, d2) = noi("b${mk?.length}"); Db.open(app, p2.db.path).let { b -> Repo(b, FileStore(app, d2)).run { save(newDraft(), "Sổ cũ", "") }; b.close() }
                val bk = Backup(app, p2); val m = bk.prepare(goi.inputStream(), mk?.toCharArray()); bk.commit(m); assertNull(bk.swap.resume())
                Db.open(app, p2.db.path).let { b -> val y = Repo(b, FileStore(app, d2)); mong.forEach { (id, v) -> assertEquals(v, o(y, id)) }; b.close() }
            }
            db.close()
        } finally { goc.deleteRecursively() }
    }
    /** Sổ thật của rc1: key dùng chung, có cả ô còn lại từ mẫu trước. Nhãn và giá trị đang thấy phải giữ nguyên. */
    @Test fun nangCapTuRc1GiuNhanVaGiaTri() = runBlocking {
        val ten = "nang-cap-7.db"; app.deleteDatabase(ten); val dir = File(app.cacheDir, "nc7").apply { mkdirs() }; val cu = LinkedHashMap<String, List<Triple<String, String, String>>>(); var anhId = ""; val chung = mapOf("person" to "name", "item" to "name", "topic" to "name", "paper" to "name", "trip" to "name", "serial" to "code", "order" to "code", "docno" to "code", "booking" to "code", "bought" to "date", "met" to "date", "issued" to "date", "depart" to "date", "shop" to "place", "spot" to "place", "address" to "place", "support" to "phone")
        Db.open(app, ten).let { db -> val x = Repo(db, FileStore(app, dir)); val sql = db.openHelper.writableDatabase
            val a = x.newDraft(); x.attach(a, anh("s.png", "x")).getOrThrow(); x.save(a, "Có thông tin", "gọi 0903123456"); anhId = x.dao.get(a)!!.files[0].id; x.confirm(a, Facts.of(listOf(Part("Serial QW778899", anhId))).single()); x.confirm(a, Facts.of(listOf(Part("gọi 0903123456"))).single())
            Form.entries.forEach { f -> val id = x.newDraft(); x.form(id, f); x.save(id, "Mẫu ${f.code}", "", null, mapOf(f.slots[0].key to "z")); cu[id] = f.slots.map { Triple(chung[it.key] ?: it.key, it.label, "${f.code} ${it.label}") } }
            // Đã đổi từ Bảo hành sang Cuộc họp ở rc1: ô hết hạn còn lại với nhãn cũ.
            val l = x.newDraft(); x.form(l, Form.MEETING); x.save(l, "Còn ô cũ", "", null, mapOf("topic" to "z")); cu[l] = listOf(Triple("name", "Chủ đề", "Họp"), Triple("expires", "Ngày hết hạn", "25/12/2030"), Triple("phone", "Số bảo hành", "19001234"))
            veSo6(sql); cu.forEach { (id, v) -> v.forEachIndexed { i, (k, n, g) -> sql.execSQL("INSERT INTO field VALUES(?,?,?,?,?)", arrayOf<Any>(id, k, n, g, i)) } }; sql.version = 6; db.close() }
        val db = Db.open(app, ten); val x = Repo(db, FileStore(app, dir))
        cu.forEach { (id, v) -> val l = x.dao.fields(id); assertEquals(v.map { it.second to it.third }, l.map { it.label to it.value }); val f = Form.of(x.dao.get(id)!!.note.template)!!; l.forEach { q -> assertTrue("${f.code}: ${q.label} thành ${q.key}", Form.entries.any { it.slot(q.key)?.label == q.label }); assertTrue(q.sure); assertNull(q.raw) } }
        x.dao.active().first().first { it.note.title == "Còn ô cũ" }.fields.associate { it.key to it.label }.let { assertEquals(mapOf("topic" to "Chủ đề", "expires" to "Ngày hết hạn", "support" to "Số bảo hành"), it) }
        x.dao.facts(x.dao.active().first().first { it.note.title == "Có thông tin" }.note.id).associate { it.value to (it.fromFile to it.attachmentId) }.let { assertEquals(mapOf("QW778899" to (true to anhId), "0903123456" to (false to null)), it) }
        assertEquals("ok", Book.one(android.database.sqlite.SQLiteDatabase.openDatabase(app.getDatabasePath(ten).path, null, 0), "PRAGMA integrity_check")); db.close(); app.deleteDatabase(ten); Unit
    }

    // ---- Tìm ----

    @Test fun ganDungXetTrongPhamViDangLoc() = runBlocking {
        val g = r.dao.collections().first().first { it.name == "Mua sắm" }.id; val xe = r.addDossier("Xe"); val trong = ghi("Pajero 2019", "mâm và lốp", "Ô tô"); r.link(xe, listOf(trong)); r.move(listOf(trong), g); r.attach(r.startEdit(trong)!!, anh("mam.png", "x")).getOrThrow(); r.save(r.dao.copyOf(trong)!!.note.id, "Pajero 2019", "mâm và lốp")
        ghi("Pajreo viết sai"); r.edit(trong) { it.copy(createdAt = it.createdAt - 100 * 86_400_000L) }; val moc = r.dao.get(trong)!!.note.createdAt
        r.search("pajreo").let { assertEquals("cả sổ có kết quả đúng", listOf("Pajreo viết sai"), it.hits.map { h -> h.full.name }); assertTrue(it.near.isEmpty()) }
        val loc = mapOf("hồ sơ" to Filter(dossier = xe), "nhóm" to Filter(collection = g), "loại" to Filter(kind = Kind.IMAGE), "tag" to Filter(tag = "o to"), "thời gian" to Filter(to = moc + 1000), "tất cả" to Filter(kind = Kind.IMAGE, collection = g, dossier = xe, tag = "o to", from = moc - 1000, to = moc + 1000))
        for ((ten, f) in loc) r.search("pajreo", f).let { assertEquals("lọc theo $ten", listOf("Pajero 2019"), it.hits.map { h -> h.full.name }); assertEquals("lọc theo $ten", listOf("pajero"), it.near); assertEquals(1, it.total) }
        // Trong phạm vi có kết quả đúng thì không chuyển sang gần đúng; từ gần giống chỉ có ngoài phạm vi thì không nhắc tới.
        r.search("pajero", Filter(dossier = xe)).let { assertEquals(1, it.total); assertTrue(it.near.isEmpty()) }; val rong = r.addDossier("Trống"); r.search("pajreo", Filter(dossier = rong)).let { assertEquals(0, it.total); assertTrue(it.near.isEmpty()) }; r.link(rong, listOf(ghi("Chuyện khác"))); r.search("pajreo", Filter(dossier = rong)).let { assertEquals(0, it.total); assertTrue(it.near.isEmpty()) }
        r.trash(listOf(trong)); assertEquals("trong thùng rác thì không tính là trong phạm vi", 0, r.search("pajreo", Filter(dossier = xe)).total)
    }
    @Test fun soKhopDuTachKhoiSoChiTrungMotPhan() = runBlocking {
        val d = r.addDossier("Kho"); val dai = ghi("Máy dài", "Serial 7788990"); Thread.sleep(5); val dung = ghi("Máy đúng", "Serial 778899"); ghi("Thợ", "LH 0903 123 456"); r.link(d, listOf(dai))
        r.edit(dung) { it.copy(createdAt = it.createdAt - 1_000_000) }
        for (f in listOf(Filter(), Filter(newest = true))) r.search("778899", f).let { assertEquals("khớp đủ luôn đứng trước, kể cả khi xếp mới nhất", listOf("Máy đúng" to false, "Máy dài" to true), it.hits.map { h -> h.full.name to h.part }); assertEquals(1, it.parts) }
        r.search("778899", Filter(dossier = d)).let { assertEquals("trong hồ sơ chỉ có số dài hơn", listOf(true), it.hits.map { h -> h.part }); assertEquals(it.total, it.parts) }
        for (q in listOf("0903123456", "0903 123 456")) assertEquals(q, 0, r.search(q).parts); for (q in listOf("0903123", "0903 123")) assertEquals(q, 1, r.search(q).parts); assertEquals("năm, giá ngắn thì không chia", 0, r.search("77889").parts)
        ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("do:find") }) } }; ui.onNode(hasSetTextAction()).performTextInput("778899"); cho("1 kết quả khớp đủ, 1 chỉ trùng một phần"); cho("Chỉ trùng một phần số, mã"); chup("33-so-mot-phan")
        ui.onNode(hasSetTextAction()).performTextReplacement("77889900"); cho("Không có kết quả"); ui.onNode(hasSetTextAction()).performTextReplacement("0903123"); cho("Không có số nào đúng trọn")
    }

    // ---- Nguồn ----

    private suspend fun dau(id: String): Map<String, Trace> { val f = r.dao.get(id)!!; val p = listOf(Part(f.note.title + "\n" + f.note.body)) + r.dao.pieces(id).map { Part(it.text, it.attachmentId, it.page) }
        return r.dao.facts(id).filter { it.state == Known.OK }.associate { it.value to Facts.trace(it.raw, it.fromFile, it.attachmentId, it.page, p).at } + f.fields.associate { it.value to Facts.trace(it.raw, it.fromFile, it.attachmentId, it.page, p).at } }
    @Test fun suaNguonHoacBoAnhThiDanhDauKhongTuXoa() = runBlocking {
        val id = r.newDraft(); r.attach(id, anh("a.png", "x")).getOrThrow(); r.attach(id, anh("b.png", "y")).getOrThrow(); app.reader.drain(); val (a, b) = r.dao.get(id)!!.files.map { it.id }; r.machineText(a, 0, "ocr", "Hotline 0903 123 456\nSTK 0071000123456", null); r.machineText(b, 0, "ocr", "Serial QW778899", null)
        r.form(id, Form.WARRANTY); val s = Facts.of(listOf(Part("Serial QW778899", b))).single(); r.save(id, "Tủ lạnh", "Bảo hành đến 25/12/2030", null, mapOf("serial" to s.value), mapOf("serial" to s))
        val f = Facts.of(listOf(Part("Tủ lạnh\nBảo hành đến 25/12/2030")) + r.dao.pieces(id).filter { it.attachmentId == a }.map { Part(it.text, it.attachmentId, it.page) }).associateBy { it.kind }
        r.confirm(id, f.getValue(FactKind.PHONE), "0903123499"); r.confirm(id, f.getValue(FactKind.ACCOUNT)); r.confirm(id, f.getValue(FactKind.DATE))
        assertEquals(mapOf("0903123499" to Trace.FILE, "0071000123456" to Trace.FILE, "25/12/2030" to Trace.TEXT, "QW778899" to Trace.FILE), dau(id))
        r.dao.fields(id).single().let { assertFalse("nhận gợi ý chưa phải là xác nhận", it.sure); assertEquals(b, it.attachmentId); assertTrue(it.fromFile) }
        // Sửa chữ đọc từ ảnh, sửa nội dung ghi chú.
        r.userText(a, 0, "Hotline 0903 123 457\nSTK 0071000123456"); r.save(r.startEdit(id)!!, "Tủ lạnh", "Bảo hành đến 25/12/2031"); assertEquals(mapOf("0903123499" to Trace.CHANGED, "0071000123456" to Trace.FILE, "25/12/2030" to Trace.CHANGED, "QW778899" to Trace.FILE), dau(id))
        // Bỏ cả hai ảnh: đánh dấu mất nguồn, giá trị người dùng đã sửa còn nguyên và vẫn tìm được.
        val e = r.startEdit(id)!!; r.dao.get(e)!!.files.forEach { r.detach(it) }; assertEquals("chưa lưu thì chưa đổi gì", Trace.FILE, dau(id)["QW778899"]); r.save(e, "Tủ lạnh", "Bảo hành đến 25/12/2031")
        assertEquals(mapOf("0903123499" to Trace.GONE, "0071000123456" to Trace.GONE, "25/12/2030" to Trace.CHANGED, "QW778899" to Trace.GONE), dau(id)); assertEquals(1, r.search("0903123499").total)
        // Kiểm lại thì thôi cảnh báo; bản sao và sửa ô giữ đúng tình trạng.
        r.recheck(r.dao.facts(id).first { it.value == "0903123499" }, "0903123499"); r.checkField(id, "serial", "QW778800", true); dau(id).let { assertEquals(Trace.NONE, it["0903123499"]); assertEquals(Trace.NONE, it["QW778800"]) }; assertTrue(r.dao.fields(id).single().sure); val c = r.duplicate(id)!!; assertEquals(dau(id), dau(c))
    }
    @Test fun oLayTuGoiYNhoNguonQuaSuaVaBanSao() = runBlocking {
        val id = r.newDraft(); r.attach(id, anh("a.png", "x")).getOrThrow(); app.reader.drain(); val a = r.dao.get(id)!!.files[0].id; val s = Facts.of(listOf(Part("Serial QW778899", a))).single(); r.form(id, Form.WARRANTY)
        r.typing(id, "", "", null, mapOf("serial" to "QW778899"), mapOf("serial" to s)); r.form(id, Form.PURCHASE); r.form(id, Form.WARRANTY); assertFalse(r.dao.fields(id).single().sure); r.save(id, "Máy", "", null, mapOf("serial" to "QW778899")); assertEquals(a, r.dao.fields(id).single().attachmentId)
        // Đang sửa dở mà xác nhận ở màn chi tiết: lưu bản sửa không được quay về chưa xác nhận.
        val e = r.startEdit(id)!!; r.checkField(id, "serial", "QW778899"); r.save(e, "Máy 2", "", null, mapOf("serial" to "QW778899")); assertTrue(r.dao.fields(id).single().sure)
        val c = r.duplicate(id)!!; assertEquals("bản sao trỏ vào ảnh của chính nó", r.dao.get(c)!!.files[0].id, r.dao.fields(c).single().attachmentId)
        r.save(r.startEdit(id)!!, "Máy", "", null, mapOf("serial" to "QW778898")); r.dao.fields(id).single().let { assertTrue("tự sửa là đã kiểm", it.sure); assertEquals("QW778899", it.raw); assertEquals(a, it.attachmentId) }
        r.purge(id); assertEquals(0, r.dao.fields(id).size); assertEquals(1, r.dao.fields(c).size)
    }

    // ---- Bìa hồ sơ ----

    @Test fun biaChiLayTuGhiNhoDangTrongHoSo() = runBlocking {
        val goc = File(app.cacheDir, "bia-${System.nanoTime()}").apply { mkdirs() }
        try {
            fun noi(n: String) = File(goc, n).let { d -> Place(File(d, "db/nn.db").also { it.parentFile!!.mkdirs() }, File(d, "blob"), File(d, "restore")) to d }
            val (p, d) = noi("a"); val db = Db.open(app, p.db.path); val x = Repo(db, FileStore(app, d)); suspend fun co(t: String, vararg u: Uri) = x.newDraft().also { i -> u.forEach { x.attach(i, it).getOrThrow() }; x.save(i, t, "") }
            val b = co("B", anh("b.png", "b")); val a = co("A", anh("a1.png", "a1"), anh("a2.png", "a2")); val chu = co("Chỉ chữ"); val hs = x.addDossier("Xe"); x.link(hs, listOf(b)); Thread.sleep(3); x.link(hs, listOf(a, chu)); val biaA = x.dao.get(a)!!.files[1].id; val anhB = x.dao.get(b)!!.files[0].id; suspend fun mat() = x.dao.folders().first().single().face
            x.editDossier(hs) { it.copy(cover = biaA) }; assertEquals(biaA, mat()); x.unlink(hs, listOf(a)); assertEquals("bỏ A khỏi hồ sơ thì dùng ảnh khác", anhB, mat()); assertTrue("không xóa tệp gốc", x.files.file(x.dao.file(biaA)!!.sha256).exists()); x.link(hs, listOf(a)); assertEquals("thêm lại thì bìa đã chọn trở lại", biaA, mat())
            x.trash(listOf(a)); assertEquals(anhB, mat()); x.unlink(hs, listOf(b)); assertNull("không còn ảnh nào thì dùng hình mặc định", mat()); x.restore(a); assertEquals("hoàn tác xóa", biaA, mat()); x.link(hs, listOf(b)); val lai = x.removeDossier(hs); lai(); assertEquals("hoàn tác xóa hồ sơ", biaA, mat())
            x.unlink(hs, listOf(a)); val goi = ByteArrayOutputStream().also { Backup(app, p).export(x, it, "mat-khau-gia".toCharArray()) }.toByteArray(); val (p2, d2) = noi("b"); Db.open(app, p2.db.path).let { y -> Repo(y, FileStore(app, d2)).run { save(newDraft(), "Sổ cũ", "") }; y.close() }; val bk = Backup(app, p2); bk.commit(bk.prepare(goi.inputStream(), "mat-khau-gia".toCharArray())); assertNull(bk.swap.resume())
            Db.open(app, p2.db.path).let { y -> val z = Repo(y, FileStore(app, d2)); assertEquals("sau khôi phục cũng không hiện ảnh ngoài hồ sơ", anhB, z.dao.folders().first().single().face); z.link(hs, listOf(a)); assertEquals(biaA, z.dao.folders().first().single().face); y.close() }
            x.link(hs, listOf(a)); x.purge(a); x.dao.folders().first().single().let { assertEquals("xóa vĩnh viễn", anhB, it.face); assertNull(it.d.cover) }; db.close()
        } finally { goc.deleteRecursively() }
    }

    // ---- Màn hình ----

    private fun veLai() { ui.waitForIdle(); ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK); ui.waitForIdle() }

    private inner class Bay : Instrumentation.ActivityMonitor() { @Volatile var i: Intent? = null; override fun onStartActivity(x: Intent): Instrumentation.ActivityResult? = if (x.action in listOf(Intent.ACTION_DIAL, Intent.ACTION_SENDTO, Intent.ACTION_VIEW)) { i = x; Instrumentation.ActivityResult(0, null) } else null }
    private fun dang(): String { var s = ""; ui.runOnUiThread { s = app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text.toString() }; return s }
    /** Số điện thoại, tài khoản, ngày và link đọc từ ảnh: bấm nút nào cũng phải qua bước kiểm; đóng thì không có gì xảy ra. */
    @Test fun chuaXacNhanThiKhongDungDuocNgay() {
        val id = runBlocking { r.newDraft().also { r.attach(it, anh("a.png", "x")).getOrThrow(); app.reader.drain(); r.machineText(r.dao.get(it)!!.files[0].id, 0, "ocr", "Hotline 0903 123 456\nSTK 0071000123456\nHẹn ngày 25/12/2035\nhttps://vi-du.vn/a", null); r.save(it, "Danh thiếp", "") } }; val bay = Bay(); ins.addMonitor(bay)
        try {
            ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("note:$id") }) } }; cho("Chưa xác nhận, số điện thoại, ảnh"); ui.onNodeWithText("Xem thêm", substring = true).performScrollTo().performClick(); ui.onNodeWithText("Gọi").performScrollTo(); chup("34-chua-xac-nhan"); ui.runOnUiThread { app.getSystemService(ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("", "trống")) }
            for ((nut, xn) in listOf("Gọi" to "Xác nhận và gọi", "Mở link" to "Xác nhận và mở link", "Tạo nhắc" to "Xác nhận và tạo nhắc", "Sao chép" to "Xác nhận và sao chép")) { ui.onAllNodesWithText(nut)[0].performScrollTo().performClick(); cho(xn); if (nut == "Gọi") chup("35-kiem-truoc-khi-goi"); ui.onNodeWithText("Đóng").performClick(); ui.waitForIdle() }
            assertNull("chưa xác nhận thì không mở app nào", bay.i); assertEquals("trống", dang()); assertEquals(0, runBlocking { r.dao.facts(id) }.size); ui.onNodeWithText("Lưu nhắc").assertDoesNotExist()
            // Xem nguồn ngay trong bước kiểm rồi quay lại, sửa số, xác nhận và gọi đúng số đã sửa.
            ui.onNodeWithText("Gọi").performScrollTo().performClick(); cho("Xác nhận và gọi"); ui.onNode(hasText("Xem nguồn") and hasAnyAncestor(isDialog())).performClick(); cho("1 trên 1"); veLai(); cho("Xác nhận và gọi")
            ui.onNode(hasSetTextAction()).performTextReplacement("0903123499"); ui.onNodeWithText("Xác nhận và gọi").performClick(); ui.waitUntil(5000) { bay.i != null }; assertEquals("tel:0903123499", bay.i!!.dataString); cho("Đã xác nhận, số điện thoại"); runBlocking { r.dao.facts(id) }.single().let { assertEquals("0903123499", it.value); assertEquals("0903 123 456", it.raw) }
            bay.i = null; ui.onNodeWithText("Gọi").performScrollTo().performClick(); ui.waitUntil(5000) { bay.i != null }; assertEquals("xác nhận rồi thì gọi thẳng", "tel:0903123499", bay.i!!.dataString)
            // Nút xác nhận nằm ngay trên dòng, không phải mở menu.
            ui.onAllNodesWithText("Đúng, xác nhận")[0].performScrollTo().performClick(); ui.waitUntil(5000) { runBlocking { r.dao.facts(id) }.size == 2 }
            // Nguồn bị sửa sau đó: hiện dấu, giá trị giữ nguyên, kiểm lại thì hết dấu.
            runBlocking { r.userText(r.dao.get(id)!!.files[0].id, 0, "Hotline 0911 222 333\nSTK 0071000123456\nHẹn ngày 25/12/2035\nhttps://vi-du.vn/a") }; cho("Nguồn đã thay đổi, hãy kiểm lại"); cho("0903123499"); ui.onNodeWithText("Nguồn đã thay đổi, hãy kiểm lại").performScrollTo(); chup("36-nguon-da-doi")
            ui.onNodeWithText("Kiểm lại").performScrollTo().performClick(); cho("Trong nguồn không còn"); ui.onNodeWithText("Xác nhận").performClick(); ui.waitUntil(5000) { ui.onAllNodesWithText("Nguồn đã thay đổi", substring = true).fetchSemanticsNodes().isEmpty() }; cho("0903123499")
        } finally { ins.removeMonitor(bay) }
    }
    /** Nguồn đổi sau khi xác nhận: mọi nút dùng giá trị phải kiểm lại, ở thông tin đọc từ ảnh lẫn ô của mẫu. Nguồn không đổi thì dùng thẳng. */
    @Test fun nguonDoiThiPhaiKiemLaiKhongDoiThiDungThang() {
        val id = runBlocking { val i = r.newDraft(); r.attach(i, anh("a.png", "x")).getOrThrow(); app.reader.drain(); val a = r.dao.get(i)!!.files[0].id; r.machineText(a, 0, "ocr", "Hotline 0903 123 456\nSTK 0071000123456", null); r.form(i, Form.WARRANTY)
            val han = Facts.of(listOf(Part("Bảo hành đến 25/12/2035"))).single(); r.save(i, "Tủ lạnh", "Bảo hành đến 25/12/2035", null, mapOf("expires" to "25/12/2035", "item" to "Tủ"), mapOf("expires" to han)); r.checkField(i, "expires", "25/12/2035"); Facts.of(listOf(Part("Hotline 0903 123 456\nSTK 0071000123456", a))).forEach { r.confirm(i, it) }; i }
        val bay = Bay(); ins.addMonitor(bay); fun bam(t: String) = ui.onAllNodesWithText(t)[0].performScrollTo().performClick()
        fun chep() = ui.onAllNodesWithText("Sao chép")[0].performScrollTo().performClick()
        fun khong() { ui.waitForIdle(); ui.onAllNodesWithText("Xác nhận và", substring = true).assertCountEquals(0) }
        try {
            ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("note:$id") }) } }; cho("Đã xác nhận, số điện thoại")
            bam("Gọi"); ui.waitUntil(5000) { bay.i != null }; khong(); bay.i = null; chep(); ui.waitUntil(5000) { dang() == "0071000123456" }; khong(); bam("Tạo nhắc"); cho("Lưu nhắc"); khong(); ui.onNodeWithText("Đóng").performClick()
            runBlocking { r.userText(r.dao.get(id)!!.files[0].id, 0, "Hotline 0903 123 457\nSTK 0071000123499"); r.save(r.startEdit(id)!!, "Tủ lạnh", "Bảo hành đến 25/12/2036") }; ui.waitUntil(8000) { ui.onAllNodesWithText("Nguồn đã thay đổi, hãy kiểm lại").fetchSemanticsNodes().size == 3 }
            ui.runOnUiThread { app.getSystemService(ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("", "trống")) }
            bam("Tạo nhắc"); cho("Xác nhận và tạo nhắc"); cho("Trong nguồn không còn “25/12/2035”"); chup("38-kiem-lai-han"); ui.onNodeWithText("Lưu nhắc").assertDoesNotExist(); ui.onNodeWithText("Đóng").performClick()
            ui.onAllNodesWithText("Gọi")[0].performScrollTo().performClick(); cho("Xác nhận và gọi"); ui.onNodeWithText("Đóng").performClick(); chep(); cho("Xác nhận và sao chép"); ui.onNodeWithText("Đóng").performClick(); ui.onNodeWithContentDescription("Sao chép Ngày hết hạn").performScrollTo().performClick(); cho("Xác nhận và sao chép"); ui.onNodeWithText("Đóng").performClick()
            assertNull(bay.i); assertEquals("trống", dang()); runBlocking { assertEquals("đóng thì dữ liệu đã xác nhận giữ nguyên", setOf("0903123456", "0071000123456"), r.dao.facts(id).map { it.value }.toSet()); assertEquals("25/12/2035", r.dao.fields(id).first { it.key == "expires" }.value) }
            // Sửa theo nguồn mới rồi dùng; lần sau không hỏi nữa.
            bam("Tạo nhắc"); cho("Xác nhận và tạo nhắc"); ui.onNode(hasSetTextAction()).performTextReplacement("25/12/2036"); ui.onNodeWithText("Xác nhận và tạo nhắc").performClick(); cho("Hết hạn ngày 25/12/2036"); ui.onNodeWithText("Đóng").performClick(); ui.waitUntil(5000) { ui.onAllNodesWithText("Nguồn đã thay đổi, hãy kiểm lại").fetchSemanticsNodes().size == 2 }; bam("Tạo nhắc"); cho("Lưu nhắc"); khong(); ui.onNodeWithText("Đóng").performClick()
            ui.onAllNodesWithText("Gọi")[0].performScrollTo().performClick(); cho("Xác nhận và gọi"); ui.onNodeWithText("Xác nhận và gọi").performClick(); ui.waitUntil(5000) { bay.i != null }; assertEquals("tel:0903123456", bay.i!!.dataString); bay.i = null; ui.waitUntil(5000) { ui.onAllNodesWithText("Nguồn đã thay đổi, hãy kiểm lại").fetchSemanticsNodes().size == 1 }; ui.onAllNodesWithText("Gọi")[0].performScrollTo().performClick(); ui.waitUntil(5000) { bay.i != null }; khong()
        } finally { ins.removeMonitor(bay) }
    }
    @Test fun nenXemLaiDoiChieuNguonTruocKhiGoiY() = runBlocking {
        val nay = java.time.LocalDate.of(2030, 1, 10); val cu = "Bảo hành đến 25/12/2030"; val han = Facts.of(listOf(Part(cu))).single(); suspend fun x(i: String) = r.expiring(nay, 50).firstOrNull { it.full.note.id == i }
        // Thông tin đã xác nhận trong nội dung.
        val a = ghi("Máy A", cu); r.confirm(a, han); x(a)!!.let { assertTrue("nguồn không đổi thì dùng thẳng", it.fit); assertEquals(Trace.TEXT, it.spot.at) }
        r.save(r.startEdit(a)!!, "Máy A", "Bảo hành đến 25/12/2031"); x(a)!!.let { assertTrue(it.sure); assertFalse(it.fit); assertEquals(Trace.CHANGED, it.spot.at); assertEquals("vẫn giữ giá trị đã xác nhận", "25/12/2030", it.fact.value); r.checked(it, "25/12/2031") }; x(a)!!.let { assertTrue(it.fit); assertEquals("25/12/2031", it.fact.value) }; assertEquals("không sinh thêm dòng", 1, r.dao.facts(a).size)
        // Ô của mẫu.
        val b = r.newDraft(); r.form(b, Form.WARRANTY); r.save(b, "Máy B", cu, null, mapOf("expires" to "25/12/2030"), mapOf("expires" to han)); assertFalse("nhận gợi ý mà chưa xác nhận", x(b)!!.fit); r.checkField(b, "expires", "25/12/2030"); assertTrue(x(b)!!.fit)
        r.save(r.startEdit(b)!!, "Máy B", "Bảo hành đến 25/12/2031"); x(b)!!.let { assertFalse(it.fit); assertEquals(Trace.CHANGED, it.spot.at); r.checked(it, "25/12/2030") }; assertTrue("đã xác nhận lại đúng giá trị cũ thì thôi hỏi", x(b)!!.fit); assertEquals("25/12/2030", r.dao.fields(b).single().value)
        // Ô tự gõ không có nguồn để đối chiếu nên không hỏi.
        val c = mau(r, Form.PAPER, "Hộ chiếu", mapOf("expires" to "01/06/2030")); assertTrue(x(c)!!.fit)
        // Chữ đọc từ ảnh: sửa chữ, rồi bỏ hẳn ảnh.
        val d = r.newDraft(); r.attach(d, anh("h.png", "x")).getOrThrow(); app.reader.drain(); val t = r.dao.get(d)!!.files[0].id; r.machineText(t, 0, "ocr", cu, null); r.save(d, "Máy D", ""); r.confirm(d, Facts.of(listOf(Part(cu, t))).single()); assertTrue(x(d)!!.fit)
        r.userText(t, 0, "Bảo hành đến 25/12/2032"); assertEquals(Trace.CHANGED, x(d)!!.spot.at); r.userText(t, 0, null); assertTrue("chữ nguồn trở lại như cũ thì thôi hỏi", x(d)!!.fit); val e = r.startEdit(d)!!; r.detach(r.dao.get(e)!!.files[0]); r.save(e, "Máy D", ""); x(d)!!.let { assertFalse(it.fit); assertEquals(Trace.GONE, it.spot.at) }; assertEquals("25/12/2030", r.dao.facts(d).single().value)
        // Hạn đã xác nhận đã qua mà nguồn ghi hạn mới: mời kiểm hạn mới, ở cả hai chỗ.
        val g = ghi("Máy G", "Bảo hành đến 01/01/2029"); r.confirm(g, Facts.of(listOf(Part("Bảo hành đến 01/01/2029"))).single()); assertNull(x(g)); r.save(r.startEdit(g)!!, "Máy G", "Bảo hành đến 01/01/2033"); x(g)!!.let { assertEquals("01/01/2033", it.fact.value); assertFalse(it.fit); r.checked(it, it.fact.value) }; x(g)!!.let { assertTrue(it.fit); assertEquals("01/01/2033", it.fact.value) }
        val h = r.newDraft(); r.form(h, Form.WARRANTY); r.save(h, "Máy H", "Bảo hành đến 01/01/2029", null, mapOf("expires" to "01/01/2029"), mapOf("expires" to Facts.of(listOf(Part("Bảo hành đến 01/01/2029"))).single())); r.save(r.startEdit(h)!!, "Máy H", "Bảo hành đến 01/01/2033"); x(h)!!.let { assertEquals("01/01/2033", it.fact.value); assertFalse(it.fit); r.checked(it, it.fact.value) }; x(h)!!.let { assertTrue(it.fit); assertTrue(it.field) }; assertEquals("01/01/2033", r.dao.fields(h).single().value)
    }
    @Test fun manNenXemLaiCanhBaoVaBatKiemLai() {
        val id = runBlocking { ghi("Phiếu tủ lạnh", "Bảo hành đến 25/12/2035").also { r.confirm(it, Facts.of(listOf(Part("Bảo hành đến 25/12/2035"))).single()); r.save(r.startEdit(it)!!, "Phiếu tủ lạnh", "Bảo hành đến 25/12/2036") } }
        ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("do:due") }) } }; cho("Hết hạn 25/12/2035"); cho("Nguồn đã thay đổi, hãy kiểm lại"); chup("39-nen-xem-lai-nguon-doi"); ui.onNodeWithText("Tạo nhắc").performScrollTo().performClick(); cho("Xác nhận và tạo nhắc"); ui.onNodeWithText("Lưu nhắc").assertDoesNotExist(); ui.onNodeWithText("Đóng").performClick(); ui.waitForIdle(); ui.onNodeWithText("Lưu nhắc").assertDoesNotExist(); assertEquals("25/12/2035", runBlocking { r.dao.facts(id) }.single().value)
        ui.onNodeWithText("Tạo nhắc").performClick(); cho("Xác nhận và tạo nhắc"); ui.onNode(hasSetTextAction()).performTextReplacement("25/12/2036"); ui.onNodeWithText("Xác nhận và tạo nhắc").performClick(); cho("Hết hạn ngày 25/12/2036"); ui.onNodeWithText("Đóng").performClick(); cho("Hết hạn 25/12/2036"); ui.waitUntil(5000) { ui.onAllNodesWithText("Nguồn đã thay đổi", substring = true).fetchSemanticsNodes().isEmpty() }; assertNull(runBlocking { r.dao.get(id)!!.reminder })
        ui.onNodeWithText("Tạo nhắc").performClick(); cho("Lưu nhắc"); ui.onAllNodesWithText("Xác nhận và", substring = true).assertCountEquals(0); ui.onNodeWithText("Lưu nhắc").performClick(); ui.waitUntil(5000) { runBlocking { r.dao.get(id)!!.reminder != null } }
        assertEquals(java.time.LocalDate.of(2036, 12, 18), java.time.Instant.ofEpochMilli(runBlocking { r.dao.get(id)!!.reminder!!.at!! }).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
    }
    /** Ô của mẫu lấy từ PDF trang 3 và ảnh: xem đúng nguồn khi soạn và khi xem, phải xác nhận trước khi dùng. */
    @Test fun oMauXemDungNguonAnhVaTrangPdf() {
        val id = runBlocking { r.newDraft(body = "Phiếu bảo hành").also { r.attach(it, pdf("p.pdf", "Trang 1", "Trang 2", "Trang 3")).getOrThrow(); r.attach(it, anh("a.png", "x")).getOrThrow(); r.attach(it, anh("b.png", "y")).getOrThrow(); app.reader.drain(); val f = r.dao.get(it)!!.files; r.machineText(f[0].id, 2, "pdf", "Serial QW778899", null); r.machineText(f[2].id, 0, "ocr", "Hotline 1900 1234", null); r.form(it, Form.WARRANTY) } }; val bay = Bay(); ins.addMonitor(bay)
        fun xem(i: Int, dich: String, het: String) { ui.onAllNodesWithText("Xem nguồn")[i].performScrollTo().performClick(); cho(dich); veLai(); cho(het) }
        try {
            ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("edit:$id:") }) } }; cho("Gợi ý: QW778899"); cho("Gợi ý: 19001234"); xem(0, "Trang 3 trên 3", "Gợi ý: QW778899"); xem(1, "2 trên 2", "Gợi ý: QW778899")
            ui.cuonRoiCham("Gợi ý: QW778899"); cho("Lấy từ PDF trang 3"); ui.cuonRoiCham("Gợi ý: 19001234"); cho("Lấy từ ảnh 2"); chup("37-o-mau-co-nguon"); xem(0, "Trang 3 trên 3", "Lấy từ PDF trang 3")
            ui.chamKhiYen("Lưu"); ui.waitUntil(8000) { runBlocking { r.dao.get(id)!!.note.state == "saved" } }; assertEquals(listOf(false, false), runBlocking { r.dao.fields(id).map { it.sure } }); cho("Đã lưu"); ui.waitUntil(8000) { ui.onAllNodesWithText("Xem").fetchSemanticsNodes().size == 1 }; ui.onNodeWithText("Xem").performClick()
            cho("Chưa xác nhận, lấy từ PDF trang 3"); cho("Chưa xác nhận, lấy từ ảnh 2"); chup("30-o-mau-chi-tiet"); xem(0, "Trang 3 trên 3", "Chưa xác nhận, lấy từ PDF trang 3"); ui.onNodeWithText("Gọi").performScrollTo().performClick(); cho("Xác nhận và gọi"); assertNull(bay.i); ui.onNodeWithText("Đóng").performClick()
            ui.onNodeWithContentDescription("Sao chép Số serial").performScrollTo().performClick(); cho("Xác nhận và sao chép"); ui.onNodeWithText("Đóng").performClick(); ui.onAllNodesWithText("Đúng, xác nhận")[0].performScrollTo().performClick(); ui.waitUntil(5000) { runBlocking { r.dao.fields(id).first { it.key == "serial" }.sure } }
            ui.onNodeWithContentDescription("Sao chép Số serial").performScrollTo().performClick(); ui.waitUntil(5000) { dang() == "QW778899" }; ui.onNodeWithText("Gọi").performScrollTo().performClick(); ui.onNodeWithText("Xác nhận và gọi").performClick(); ui.waitUntil(5000) { bay.i != null }; assertEquals("tel:19001234", bay.i!!.dataString)
        } finally { ins.removeMonitor(bay) }
    }
}
