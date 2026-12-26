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

/** Chặng 1 của 0.5.0: thông tin nhận ra, thao tác nhanh, tìm thông minh, ghi nhớ liên quan, chọn nhóm khi soạn. Dữ liệu giả. */
/** Đưa sổ về đúng cấu trúc phiên bản 4 (0.4.x): bỏ các bảng và cột chỉ có từ 0.5.0. Dựng lại bảng note vì SQLite của Android 8 chưa bỏ được cột. */
fun veSoCu(d: androidx.sqlite.db.SupportSQLiteDatabase) {
    listOf("dossier_note", "dossier", "field", "fact", "note_words").forEach { d.execSQL("DROP TABLE $it") }
    boCot(d, "template", "temp")
}
/** Dựng lại bảng note thiếu các cột đã thêm sau này, như sổ của bản cũ. Android 8 chưa biết bỏ cột trực tiếp. */
fun boCot(d: androidx.sqlite.db.SupportSQLiteDatabase, vararg bo: String) {
    val sql = d.query("SELECT sql FROM sqlite_master WHERE name='note'").use { it.moveToFirst(); it.getString(0) }
    val cu = bo.fold(sql) { a, c -> a.replace(Regex(",\\s*`?$c`? [^,]*(?=,)"), "") }.replaceFirst(Regex("CREATE TABLE `?note`?"), "CREATE TABLE note_cu"); bo.forEach { check(!Regex("\\b$it\\b").containsMatchIn(cu)) { cu } }
    val cot = d.query("PRAGMA table_info(note)").use { c -> buildList { while (c.moveToNext()) add(c.getString(1)) } }.filter { it !in bo }.joinToString(",")
    val chiMuc = d.query("SELECT sql FROM sqlite_master WHERE type='index' AND tbl_name='note' AND sql IS NOT NULL").use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
    d.execSQL("PRAGMA foreign_keys=OFF"); d.execSQL(cu); d.execSQL("INSERT INTO note_cu SELECT $cot FROM note"); d.execSQL("PRAGMA legacy_alter_table=ON"); d.execSQL("DROP TABLE note"); d.execSQL("ALTER TABLE note_cu RENAME TO note"); chiMuc.forEach { d.execSQL(it) }; d.execSQL("PRAGMA foreign_keys=ON")
}

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ThongMinhMayTest {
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

    @Before fun sach() = runBlocking { (r.dao.active().first() + r.dao.drafts().first() + r.dao.trash().first() + r.dao.archived().first()).forEach { r.purge(it.note.id) }; app.prefs.setShowSeen(true); app.prefs.setSearches(emptyList()); sh("mkdir -p /sdcard/nnshot"); Unit }
    @After fun don() { sach() }

    // ---- Tìm ----

    @Test fun soDungLuonTruocVaKhongLanSoGanGiong() = runBlocking {
        ghi("Máy A", "Serial 7788990"); ghi("Máy B", "Serial 778899"); ghi("Máy C", "Serial 778898")
        assertEquals("đúng số đứng trên số chỉ bắt đầu giống", listOf("Máy B", "Máy A"), tim("778899")); r.search("778899").let { assertEquals(1, it.parts); assertEquals(listOf(false, true), it.hits.map { h -> h.part }) }
        r.search("778897").let { assertEquals("số sai một chữ số thì không có kết quả, kể cả gần đúng", 0, it.total); assertTrue(it.near.isEmpty()) }
        assertEquals(0, r.search("0903123457").total)
    }
    @Test fun khongDauCumTuVaGoSaiNhe() = runBlocking {
        ghi("Giá mâm Pajero"); ghi("Pajero cũ", "có giá, có cả mâm"); ghi("Lốp xe tải")
        r.search("gia mam pajero").let { assertEquals("đúng cụm đứng đầu", listOf("Giá mâm Pajero", "Pajero cũ"), it.hits.map { h -> h.full.name }); assertTrue(it.near.isEmpty()) }
        for (q in listOf("GIÁ  MÂM", "giá mâm pajero", "mam gia")) assertTrue(q, "Giá mâm Pajero" in tim(q))
        r.search("gia mam pajreo").let { assertEquals(listOf("pajero"), it.near); assertEquals("Giá mâm Pajero", it.hits[0].full.name); assertTrue("phải tô từ thật tìm được", it.hits[0].marks.any { m -> m.text == "pajero" }) }
        assertEquals("ngoặc kép là tìm đúng nguyên văn", 0, r.search("\"pajreo\"").total); assertEquals("từ ngắn không đoán", 0, r.search("lop xf").total)
    }
    @Test fun soVietCachNaoCungThay() = runBlocking {
        ghi("Thợ điện", "LH 0903 123 456"); ghi("Thợ nước", "0903123456"); ghi("Báo giá", "tổng 3.400.000đ"); ghi("Máy lạnh", "Serial ABX 778899")
        for (q in listOf("0903123456", "0903 123 456", "0903.123.456")) assertEquals(q, setOf("Thợ điện", "Thợ nước"), tim(q).toSet())
        for (q in listOf("3400000", "3.400.000")) r.search(q).hits.single().let { assertEquals("Báo giá", it.full.name); assertTrue("$q: phải chỉ được đoạn khớp, ${it.where} ${it.snippet}", it.snippet!!.contains("3.400.000")) }
        assertEquals(listOf("Máy lạnh"), tim("abx778899"))
    }
    @Test fun timTheoTenNhomVaLoc() = runBlocking {
        val g = r.dao.collections().first().first { it.name == "Mua sắm" }.id; val a = ghi("Lốp Pajero"); ghi("Pajero đi Đà Lạt"); r.move(listOf(a), g)
        assertEquals(listOf("Lốp Pajero"), tim("pajero mua sam")); r.search("mua sam").hits.single().let { assertEquals("Nhóm", it.where) }
        assertEquals("có khớp đúng nhưng bị bộ lọc loại thì không chuyển sang gần đúng", emptyList<String>(), r.search("pajero", Filter(kind = Kind.IMAGE)).let { assertEquals(0, it.total); it.near })
    }
    /** 10.000 ghi nhớ: từ hiếm nằm ở ghi nhớ cũ nhất, từ có ở khắp nơi, gõ sai, và số. */
    @Test fun muoiNghinGhiNho() = runBlocking {
        val db = Db.open(app, null); val x = Repo(db, FileStore(app, File(app.cacheDir, "10k5").apply { mkdirs() })); val luc = System.currentTimeMillis(); val tu = listOf("báo giá", "hóa đơn", "cuộc họp", "địa chỉ", "bảo hành", "khách sạn", "ý tưởng")
        db.openHelper.writableDatabase.run { beginTransaction(); try { repeat(10_000) { i -> execSQL("INSERT INTO note(id,title,body,source,state,pinned,favorite,archived,isPrivate,suggestOff,createdAt,updatedAt) VALUES(?,?,?,'','saved',0,0,0,0,0,?,?)", arrayOf<Any>("n$i", "${tu[i % 7]} $i", "nội dung ${tu[i % 5]} mã ${700000 + i} " + if (i == 9_999) "Pajero Magic8" else "", luc - i * 60_000L, luc)) }; setTransactionSuccessful() } finally { endTransaction() } }
        val dung = System.nanoTime(); assertTrue("sổ chưa có dấu chỉ mục mới thì phải dựng", x.freshenIndex()); assertFalse("dựng rồi thì thôi", x.freshenIndex()); val dungMs = (System.nanoTime() - dung) / 1_000_000
        suspend fun do1(q: String): Pair<Found, Long> { val t = System.nanoTime(); val f = x.search(q); return f to (System.nanoTime() - t) / 1_000_000 }
        x.search("mo dau"); val hiem = do1("pajero"); val pho = do1("noi dung"); val sai = do1("pajreo"); val so = do1("705432"); val khong = do1("zzkhongco")
        assertEquals("n9999", hiem.first.hits.single().full.note.id); assertEquals(10_000, pho.first.total); assertEquals(Repo.PAGE, pho.first.hits.size); assertEquals("n9999", sai.first.hits.single().full.note.id); assertEquals("n5432", so.first.hits.single().full.note.id); assertEquals(0, khong.first.total)
        android.util.Log.i("NNDO", "0.5 10000 ghi nho: dung chi muc ${dungMs}ms, tu hiem ${hiem.second}ms, tu pho bien ${pho.second}ms, go sai ${sai.second}ms, so ${so.second}ms, khong co ${khong.second}ms")
        db.close(); listOf(hiem, pho, sai, so, khong).forEach { assertTrue("${it.second} ms", it.second < 3000) }
    }

    // ---- Thông tin và liên quan ----

    @Test fun xacNhanSuaAnVaTimDuoc() = runBlocking {
        val id = r.newDraft(); r.attach(id, tep("bh.png", "x")).getOrThrow(); r.save(id, "Tủ lạnh", "để ở bếp"); val file = r.dao.get(id)!!.files[0].id
        val f = nhan("Số serial: AB12CD34", file).single(); assertEquals("chưa bấm thì chưa lưu gì", 0, r.dao.facts(id).size)
        r.confirm(id, f); r.confirm(id, f, "AB12CD35"); r.dao.facts(id).single().let { assertEquals("AB12CD35", it.value); assertEquals("AB12CD34", it.raw); assertEquals(file, it.attachmentId) }
        r.search("ab12cd35").hits.single().let { assertEquals("Thông tin đã xác nhận", it.where) }
        r.confirm(id, nhan("gọi 0903123456").single(), state = Known.HIDDEN); assertEquals("thông tin đã ẩn không vào tìm kiếm", 0, r.search("0903123456").total)
        // Sửa ghi nhớ, bỏ ảnh nguồn: thông tin vẫn còn, chỉ mất chỗ xem lại.
        val e = r.startEdit(id)!!; r.detach(r.dao.get(e)!!.files[0]); r.save(e, "Tủ lạnh mới", "để ở bếp"); r.dao.facts(id).first { it.state == Known.OK }.let { assertNull(it.attachmentId); assertEquals("AB12CD35", it.value) }; assertEquals(1, r.search("ab12cd35").total)
        // Bản sao có thông tin riêng.
        val b = r.duplicate(id)!!; r.unconfirm(r.dao.facts(b).first { it.state == Known.OK }); assertEquals(2, r.dao.facts(id).size); assertEquals(1, r.dao.facts(b).size)
        r.purge(id); assertEquals(0, r.dao.facts(id).size)
    }
    @Test fun nangCapSo042GiuDuVaDungLaiChiMuc() = runBlocking {
        val ten = "nang-cap-5.db"; app.deleteDatabase(ten); val dir = File(app.cacheDir, "nc5").apply { mkdirs() }
        Db.open(app, ten).let { db -> val x = Repo(db, FileStore(app, dir)); val a = x.newDraft(); x.attach(a, tep("cu.png", "x")).getOrThrow(); x.save(a, "Máy giặt", "LH 0903 123 456", "Nhà"); val t = System.currentTimeMillis() + 9_000_000; x.remind(a, Plan(t, Repeat.MONTH, t)); x.startEdit(a); x.newDraft(body = "nháp cũ")
            // Đưa sổ về đúng dạng 0.4.2: chưa có bảng mới, chưa có dấu chỉ mục, chỉ mục dựng kiểu cũ.
            db.openHelper.writableDatabase.run { veSoCu(this); execSQL("UPDATE note_fts SET body='lh 0903 123 456'"); execSQL("PRAGMA application_id=0"); version = 4 }; db.close() }
        val db = Db.open(app, ten); val x = Repo(db, FileStore(app, dir)); val f = x.dao.active().first().single()
        assertEquals("Máy giặt", f.note.title); assertEquals(listOf("Nhà"), f.tags.map { it.name }); assertTrue(x.files.file(f.files.single().sha256).exists()); assertEquals("MONTH", f.reminder!!.repeat); assertEquals("còn đủ nháp sửa và nháp mới", 2, x.dao.drafts().first().size)
        assertTrue(x.freshenIndex()); assertEquals(1, x.search("0903123456").total); assertEquals("mặt chữ gần đúng dùng được ngay sau nâng cấp", 1, x.search("may giatt").total); db.close(); app.deleteDatabase(ten); Unit
    }
    @Test fun saoLuuGiuThongTinVaDocDuocSoCuKhiQuayLai() = runBlocking {
        val goc = File(app.cacheDir, "sl5-${System.nanoTime()}").apply { mkdirs() }
        try {
            fun cho(n: String) = File(goc, n).let { d -> Place(File(d, "db/nn.db").also { it.parentFile!!.mkdirs() }, File(d, "blob"), File(d, "restore")) to d }
            val (p, d) = cho("a"); val db = Db.open(app, p.db.path); val x = Repo(db, FileStore(app, d)); val a = x.newDraft(); x.attach(a, tep("s.png", "x")).getOrThrow(); x.save(a, "Bếp từ", ""); x.confirm(a, nhan("Serial QW778899", x.dao.get(a)!!.files[0].id).single())
            val goi = ByteArrayOutputStream().also { Backup(app, p).export(x, it, "mat-khau-gia".toCharArray()) }.toByteArray()
            val (p2, d2) = cho("b"); Db.open(app, p2.db.path).let { b -> Repo(b, FileStore(app, d2)).run { val i = newDraft(); save(i, "Sổ cũ", "") }
                b.openHelper.writableDatabase.run { veSoCu(this); version = 4 }; b.close() }
            val bk = Backup(app, p2); val m = bk.prepare(goi.inputStream(), "mat-khau-gia".toCharArray()); assertEquals(1, m.count("facts")); bk.commit(m); assertNull(bk.swap.resume())
            Db.open(app, p2.db.path).let { b -> val y = Repo(b, FileStore(app, d2)); assertEquals("QW778899", y.dao.facts(a).single().value); assertEquals(1, y.search("qw778899").total); assertFalse("sổ vừa khôi phục đã có chỉ mục mới", y.freshenIndex()); b.close() }
            // Quay lại sổ 0.4.2 còn nguyên cấu trúc cũ.
            bk.undo(); assertNull(bk.swap.resume()); Db.open(app, p2.db.path).let { b -> assertEquals("Sổ cũ", Repo(b, FileStore(app, d2)).dao.active().first().single().note.title); b.close() }; db.close()
        } finally { goc.deleteRecursively() }
    }
    @Test fun chiHienGhiNhoLienQuanThat() = runBlocking {
        val g = r.dao.collections().first()[0].id
        val a = ghi("Hóa đơn tủ lạnh Hitachi", "Serial QW778899", "Tủ lạnh"); val b = ghi("Phiếu sửa", "Serial QW778899 thay bo mạch"); val c = ghi("Tủ lạnh Hitachi kêu to"); val d = ghi("Mua hoa quả", "", "Tủ lạnh"); ghi("Khách sạn Hoa Hồng"); ghi("Tủ lạnh nhà ngoại"); val e = ghi("Hóa đơn điện"); r.move(listOf(a, d, e), g)
        val k = r.related(a).associate { it.full.note.id to it.why }; assertEquals("cùng serial, trùng tên máy, cùng tag và nhóm; hóa đơn khác thì không", setOf(b, c, d), k.keys); assertEquals("Cùng số serial", k[b])
        assertTrue(r.related(e).isEmpty()); r.trash(listOf(b)); assertFalse(b in r.related(a).map { it.full.note.id })
    }

    // ---- Màn hình ----

    /** Chặn app bên ngoài và giữ lại đúng thứ app định mở. */
    private inner class Bay(loc: IntentFilter) : Instrumentation.ActivityMonitor() { var i: Intent? = null; override fun onStartActivity(x: Intent): Instrumentation.ActivityResult? = if (x.action in listOf(Intent.ACTION_DIAL, Intent.ACTION_SENDTO, Intent.ACTION_VIEW)) { i = x; Instrumentation.ActivityResult(0, null) } else null }
    @Test fun thaoTacNhanhDungGiaTriVaKhongTuLam() {
        val id = runBlocking { ghi("Thợ máy lạnh", "Gọi 0903 123 456, thu@vi-du.vn\nĐịa chỉ: 12 Lê Lợi, Quận 1\nHẹn đến 25/12") }; val bay = Bay(IntentFilter()); ins.addMonitor(bay)
        try {
            ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("note:$id") }) } }; cho("Thông tin nhận ra"); chup("60-thong-tin"); assertNull("mở ghi nhớ không được tự mở app nào", bay.i)
            ui.onNodeWithText("Gọi").performScrollTo().performClick(); cho("Xác nhận và gọi"); assertNull("chưa xác nhận thì chưa mở app gọi", bay.i); ui.onNodeWithText("Xác nhận và gọi").performClick(); ui.waitUntil(5000) { bay.i != null }; assertEquals(Intent.ACTION_DIAL, bay.i!!.action); assertEquals("tel:0903123456", bay.i!!.dataString); bay.i = null
            ui.onNodeWithText("Soạn thư").performScrollTo().performClick(); cho("Xác nhận và soạn thư"); assertNull(bay.i); ui.onNodeWithText("Xác nhận và soạn thư").performClick(); ui.waitUntil(5000) { bay.i != null }; assertEquals("mailto:thu@vi-du.vn", Uri.decode(bay.i!!.dataString)); bay.i = null
            // Sửa số rồi gọi: phải dùng số đã sửa.
            ui.onNodeWithContentDescription("Tùy chọn cho 0903123456").performScrollTo().performClick(); cho("Sửa cho đúng"); chup("61-tuy-chon"); ui.onNodeWithText("Sửa cho đúng").performClick(); cho("Trong nguồn ghi"); ui.onNode(hasSetTextAction()).performTextReplacement("0903123499"); ui.onNodeWithText("Xác nhận").performClick()
            cho("0903123499"); cho("Đã xác nhận"); ui.onNodeWithText("Gọi").performScrollTo().performClick(); ui.waitUntil(5000) { bay.i != null }; assertEquals("tel:0903123499", bay.i!!.dataString)
            // Ngày thiếu năm: chưa nhập đủ thì không xác nhận được, và không có nút tạo nhắc.
            if (ui.onAllNodesWithText("Xem thêm", substring = true).fetchSemanticsNodes().isNotEmpty()) ui.onNodeWithText("Xem thêm", substring = true).performScrollTo().performClick()
            cho("thiếu năm"); ui.onNodeWithText("Tạo nhắc").assertDoesNotExist(); ui.onNodeWithText("Kiểm lại").performScrollTo().performClick(); cho("Hãy nhập đủ"); ui.onNodeWithText("Xác nhận").assertIsNotEnabled(); chup("62-thieu-nam")
            val nam = java.time.LocalDate.now().year + 1; ui.onNode(hasSetTextAction()).performTextReplacement("25/12/$nam"); ui.onNodeWithText("Xác nhận").performClick(); cho("Tạo nhắc"); assertNull("chưa bấm Lưu nhắc thì chưa có lời nhắc", runBlocking { r.dao.get(id)!!.reminder })
            ui.onNodeWithText("Tạo nhắc").performScrollTo().performClick(); cho("Lưu nhắc"); assertNull(runBlocking { r.dao.get(id)!!.reminder }); ui.onNodeWithText("Lưu nhắc").performClick(); ui.waitUntil(5000) { runBlocking { r.dao.get(id)!!.reminder != null } }
            assertEquals(java.time.LocalDate.of(nam, 12, 25), java.time.Instant.ofEpochMilli(runBlocking { r.dao.get(id)!!.reminder!!.at!! }).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
        } finally { ins.removeMonitor(bay) }
    }
    @Test fun anhHoaDonGoiYDungNguonVaKhongTuDien() {
        val id = runBlocking { r.newDraft().also { r.attach(it, tep("a.png", "trang dau")).getOrThrow(); r.attach(it, tep("b.png", "HOA DON BAN HANG", "HONOR Magic8 Pro 20.500.000 VND", "Serial QX778899")).getOrThrow(); r.save(it, "", ""); app.reader.drain() } }
        ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("note:$id") }) } }; cho("QX778899"); cho("Chưa xác nhận, số serial, ảnh 2"); chup("63-hoa-don")
        runBlocking { r.dao.get(id)!! }.let { assertEquals("", it.note.title); assertNull(it.note.collectionId); assertTrue(it.tags.isEmpty()) }; assertEquals(0, runBlocking { r.dao.facts(id) }.size)
        ui.onAllNodesWithText("Xem nguồn")[0].performScrollTo().performClick(); cho("2 trên 2")
    }
    @Test fun saoChepDungGiaTri() {
        val id = runBlocking { ghi("Mã két", "Serial QX778899") }; ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("note:$id") }) } }; cho("QX778899"); cho("Thông tin nhận ra")
        fun dang(): String { var s = ""; ui.runOnUiThread { s = app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text.toString() }; return s }
        ui.onAllNodesWithText("Sao chép")[0].performScrollTo().performClick(); cho("Xác nhận và sao chép"); assertNotEquals("QX778899", dang()); ui.onNodeWithText("Xác nhận và sao chép").performClick(); ui.waitUntil(5000) { dang() == "QX778899" }; ui.onAllNodesWithText("Sao chép").onLast().performClick(); ui.waitUntil(5000) { dang() == "Mã két\n\nSerial QX778899" }
    }
    @Test fun chonNhomNgayTrenManSoan() {
        val id = runBlocking { r.newDraft() }; ui.moManThat { NhoTheme { Editor(app, id, onSaved = {}, onClose = {}) } }; cho("Thêm thông tin"); ui.onNode(hasSetTextAction()).performTextInput("đôi giày số 42"); ui.onNodeWithText("Nhóm ▾").assertDoesNotExist(); ui.onNodeWithText("Thêm thông tin").performScrollTo().performClick(); cho("Nhóm ▾"); ui.onNodeWithText("Nhóm ▾").performScrollTo().performClick(); cho("Thêm nhóm mới"); chup("64-chon-nhom")
        ui.onNodeWithText("Mua sắm").performClick(); cho("Nhóm: Mua sắm"); ui.chamKhiYen("Lưu"); ui.waitUntil(8000) { runBlocking { r.dao.get(id)!!.note.state == "saved" } }; val f = runBlocking { r.dao.get(id)!! }; assertEquals("Mua sắm", runBlocking { r.dao.groups() }.first { it.id == f.note.collectionId }.name); assertEquals("đôi giày số 42", f.note.body)
        runBlocking { val a = r.addGroup("Đồ thử"); assertEquals("tên trùng thì dùng lại nhóm cũ", a, r.addGroup(" do thu ")); r.removeCollection(a, null) }
    }
    @Test fun manTimGanDungNoiRoLyDo() {
        runBlocking { ghi("Giá mâm Pajero", "", "Xe"); ghi("Lốp xe") }; ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("do:find") }) } }; ui.onNode(hasSetTextAction()).performTextInput("pajreo"); cho("1 kết quả gần đúng"); cho("Không có ghi nhớ nào khớp đúng"); chup("65-gan-dung")
        ui.onNode(hasSetTextAction()).performTextReplacement("pajero"); cho("1 kết quả"); ui.waitUntil(5000) { ui.onAllNodesWithText("Không có ghi nhớ nào khớp đúng", substring = true).fetchSemanticsNodes().isEmpty() }
    }

    private data class Co(val w: Int, val chu: Float, val toi: Boolean)
    @Test fun chiTietVaManSoanOMoiCo() {
        val moi = listOf(360, 384, 412).flatMap { w -> listOf(1f, 1.3f, 2f).flatMap { f -> listOf(false, true).map { Co(w, f, it) } } }
        val (id, nhap) = runBlocking { val a = ghi("Bảo hành máy lạnh phòng khách", "Gọi 0903 123 456\nHạn bảo hành: 25/12/2030\nSerial QX778899\nĐịa chỉ: 12 Lê Lợi, Quận 1", "Máy lạnh"); ghi("Máy lạnh phòng khách chảy nước", "", "Máy lạnh"); a to r.newDraft(body = "HONOR đặt hàng ở siêu thị, hóa đơn") }
        var co by mutableStateOf(moi[0]); var man by mutableStateOf(0)
        ui.moManThat { DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(co.w.dp, 640.dp)) then DeviceConfigurationOverride.FontScale(co.chu) then DeviceConfigurationOverride.DarkMode(co.toi)) { NhoTheme { key(man) { if (man == 0) Main(app, remember { mutableStateOf("note:$id") }) else Editor(app, nhap, onSaved = {}, onClose = {}) } } } }
        for (m in 0..1) { man = m; moi.forEach { c -> co = c; ui.waitForIdle(); cho(if (m == 0) "Thông tin nhận ra" else "Thêm thông tin")
            (if (m == 0) listOf("Gọi", "Tạo nhắc", "Có thể liên quan") else listOf("Thêm thông tin")).forEach { ui.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
            (if (m == 0) listOf("Sửa", "Nhắc lại", "Chia sẻ") else listOf("Lưu")).forEach { ui.onNodeWithText(it).assertIsDisplayed().assertHeightIsAtLeast(48.dp) }
            if (m == 0) ui.onNodeWithText("Gọi").performScrollTo()
            if (c in listOf(Co(384, 1f, false), Co(384, 1f, true), Co(360, 2f, false))) chup("6${6 + m}-${if (m == 0) "chi-tiet" else "soan"}-${c.w}-${(c.chu * 100).toInt()}${if (c.toi) "-toi" else ""}") } }
        runBlocking { r.discard(nhap) }
    }
}
