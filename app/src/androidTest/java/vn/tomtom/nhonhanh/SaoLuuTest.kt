package vn.tomtom.nhonhanh

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.media.MediaPlayer
import android.net.Uri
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
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.*
import kotlin.math.sin

/** Media giả nhưng mở được thật. */
object Mau {
    fun anh(i: Int): ByteArray = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888).run { Canvas(this).apply { drawColor(Color.rgb(i * 7 % 256, 120, 200)); drawText("Ảnh $i", 40f, 120f, Paint().apply { textSize = 40f }) }; ByteArrayOutputStream().also { compress(if (i % 2 == 0) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray() }
    fun pdf(i: Int): ByteArray = PdfDocument().run { repeat(2) { p -> startPage(PdfDocument.PageInfo.Builder(300, 400, p + 1).create()).also { it.canvas.drawText("Hồ sơ $i trang $p", 20f, 60f, Paint().apply { textSize = 20f }); finishPage(it) } }; ByteArrayOutputStream().also { writeTo(it); close() }.toByteArray() }
    fun am(i: Int): ByteArray { val n = 16000; return ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN).apply { put("RIFF".toByteArray()); putInt(36 + n * 2); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(16000); putInt(32000); putShort(2); putShort(16); put("data".toByteArray()); putInt(n * 2); repeat(n) { putShort((sin(it * (0.05 + i * 0.001)) * 8000).toInt().toShort()) } }.array() }
}

@RunWith(AndroidJUnit4::class)
class SaoLuuTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val goc = File(c.cacheDir, "saoluu-${System.nanoTime()}").apply { mkdirs() }
    @After fun don() { goc.deleteRecursively() }

    private inner class May(ten: String) {
        var d = File(goc, ten).apply { mkdirs() }
        private fun dat() = Place(File(d, "db/nn.db").also { it.parentFile!!.mkdirs() }, File(d, "blob"), File(d, "restore"))
        var cho = dat()
        var bk = Backup(c, cho)
        var db = Db.open(c, cho.db.path); var r = Repo(db, FileStore(c, d))
        /** App chết ngang: chép nguyên trạng đĩa lúc cơ sở dữ liệu vẫn đang mở (kèm -wal, -shm), rồi chỉ dùng bản chép đó. Không hề đóng sạch. */
        fun chet() { val moi = File(goc, "chet-${System.nanoTime()}"); d.copyRecursively(moi); d = moi; cho = dat() }
        fun moLai() { chet(); bk = Backup(c, cho); assertNull(bk.swap.resume()); bk.swap.tidy(); db = Db.open(c, cho.db.path); r = Repo(db, FileStore(c, d)) }
        fun nhan(t: ByteArray, pw: String? = null) = bk.prepare(t.inputStream(), pw?.toCharArray())
    }
    private fun tep(ten: String, b: ByteArray): Uri = FileProvider.getUriForFile(c, "${c.packageName}.files", File(File(c.cacheDir, "cam").apply { mkdirs() }, ten).apply { writeBytes(b) })
    private suspend fun goi(m: May, pw: String? = null) = ByteArrayOutputStream().also { m.bk.export(m.r, it, pw?.toCharArray()) }.toByteArray()
    private fun loi(chua: String, f: () -> Unit) { try { f() } catch (e: BackupError) { assertTrue("${e.message}", e.message!!.contains(chua)); return }; fail("phải báo lỗi: $chua") }
    private suspend fun ghi(m: May, s: String, vararg u: Uri): String { val id = m.r.newDraft(); u.forEach { m.r.attach(id, it).getOrThrow() }; m.r.save(id, "", s); return id }
    private fun gopWal(m: May) = m.db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }

    /** Sổ A có hai ghi nhớ: một nằm trong tệp chính, một CHỈ nằm trong -wal đã commit. */
    private suspend fun soA(m: May) { ghi(m, "sổ A ghi nhớ một", tep("a1.png", Mau.anh(1))); gopWal(m); ghi(m, "sổ A ghi nhớ hai chỉ trong WAL", tep("a2.png", Mau.anh(2))); assertTrue("ghi nhớ hai phải đang ở WAL", File(m.cho.db.path + "-wal").length() > 0) }
    private suspend fun laA(m: May) { assertEquals(2, m.r.search("so a ghi nho").total); assertEquals(1, m.r.search("wal").total); m.r.dao.active().first().forEach { n -> n.files.single().let { assertEquals(it.sha256, Book.sha(m.r.files.file(it.sha256))) } }; assertTrue(Book.check(m.cho.db, m.cho.blobs, true).whole) }
    private suspend fun laB(m: May) { assertEquals("sổ B", m.r.dao.active().first().single().note.body); assertEquals(0, m.r.search("wal").total) }

    /** Lỗi chỉ lộ khi thử APK đã ký: nút Sao lưu gọi sync trên tệp đã đóng nên luôn báo không ghi được. Bài này đi qua đúng việc mà nút bấm chạy. */
    @Test fun nutSaoLuuGhiRaTepNgoaiRoiDocLaiDuoc() = runBlocking {
        val app = c.applicationContext as App; val j = app.backupJob
        suspend fun doi(co: String) { val t = System.currentTimeMillis(); while (!j.state.value.toString().startsWith(co)) { if (System.currentTimeMillis() - t > 90_000) fail("chờ $co, đang là ${j.state.value}"); kotlinx.coroutines.delay(100) } }
        val id = app.repo.newDraft(); app.repo.attach(id, tep("nut.png", Mau.anh(77))).getOrThrow(); app.repo.save(id, "", "ghi nhớ thử nút sao lưu")
        for (pw in listOf("matkhau2027", null)) {
            val u = tep("nut-${pw != null}.nnbk", ByteArray(0))
            j.state.value = ""; if (pw != null) j.save(u, pw.toCharArray()) else j.savePlain(u); doi("Said")
            assertTrue("${j.state.value}", "Đã sao lưu đủ và kiểm lại" in j.state.value.toString())
            val ra = c.contentResolver.openInputStream(u)!!.use { it.readBytes() }; assertTrue(ra.size > 1000); assertEquals("loại tệp đúng như đã chọn", pw != null, String(ra, 0, 300, Charsets.ISO_8859_1).contains("kdf"))
            // Chọn lại đúng tệp đã có: từ chối và giữ nguyên từng byte.
            j.state.value = ""; j.save(u, "khac12345".toCharArray()); doi("Said"); assertTrue("${j.state.value}", "có sẵn nội dung" in j.state.value.toString())
            assertArrayEquals(ra, c.contentResolver.openInputStream(u)!!.use { it.readBytes() })
            j.state.value = ""; j.load(u, pw?.toCharArray()) { }; doi("Preview"); app.backup.cancel()
        }
        j.state.value = ""; app.repo.trash(listOf(id))
    }

    @Test fun abQuayLaiARoiLamLaiB() = runBlocking {
        val b = May("b"); ghi(b, "sổ B", tep("b.pdf", Mau.pdf(1))); val t = goi(b)
        val a = May("a"); soA(a)
        a.bk.commit(a.nhan(t)); a.moLai(); laB(a); assertTrue(a.bk.swap.result()!!.first)
        ghi(a, "viết thêm vào B"); a.bk.undo(); a.moLai(); laA(a)
        a.bk.undo(); a.moLai(); assertEquals("làm lại B phải còn phần viết thêm trong WAL", 2, a.r.dao.active().first().size); a.bk.undo(); a.moLai(); laA(a)
    }

    private val buoc = listOf("gop", "ghi-leaving", "ra-data.db", "ra-files", "ghi-entering", "vao-data.db", "vao-files", "ghi-checking", "kiem", "ghi-so-truoc", "ghi-ket-qua", "ghi-done")
    @Test fun ngatOMoiThaoTacKhiKhoiPhucVaKhiQuayLai() = runBlocking {
        val b = May("b"); ghi(b, "sổ B"); val t = goi(b)
        for (x in buoc) { val a = May("n-$x"); soA(a)
            suspend fun ngat(xong: suspend () -> Unit) { a.chet(); val k = Backup(c, a.cho); k.swap.hook = { if (it == x) throw Swap.Halt() }; assertTrue(x, runCatching { k.swap.resume() }.exceptionOrNull() is Swap.Halt); a.moLai(); xong() }
            a.bk.commit(a.nhan(t)); ngat { laB(a) }
            a.bk.undo(); ngat { laA(a) }
        }
    }
    @Test fun loiDoiTenOMoiThaoTacThiTraLaiSoCu() = runBlocking {
        val b = May("b"); ghi(b, "sổ B"); val t = goi(b)
        for (x in listOf("ra-data.db", "ra-files", "vao-data.db", "vao-files", "kiem")) for (chet in listOf(null, "tra-data.db", "ve-data.db", "ve-files")) {
            val a = May("l-$x-$chet"); soA(a); a.bk.commit(a.nhan(t)); a.chet(); val k = Backup(c, a.cho)
            k.swap.hook = { if (it == x) throw IOException("đổi tên thất bại"); if (it == chet) throw Swap.Halt() }
            runCatching { k.swap.resume() }; a.moLai(); laA(a); assertFalse("phải nói là chưa đổi được", a.bk.swap.result()!!.first)
        }
        // Đĩa đầy tới mức nhật ký cũng không ghi được: không văng, không mở sổ trống; có chỗ rồi thì xong.
        val a = May("day"); soA(a); a.bk.commit(a.nhan(t)); a.chet(); val k = Backup(c, a.cho); k.swap.hook = { throw IOException("hết chỗ") }
        assertTrue(k.swap.resume()!!.contains("Dữ liệu vẫn còn")); a.moLai(); laB(a)
    }
    @Test fun banGhiAmThoDiTheoSoCuaNo() = runBlocking {
        val b = May("b"); ghi(b, "sổ B"); val t = goi(b); val a = May("a"); soA(a); a.cho.rec.mkdirs(); File(a.cho.rec, "phien.aac").apply { writeText("âm thanh thô của sổ A") }
        a.bk.commit(a.nhan(t)); a.moLai()
        val tho = { File(a.cho.rec, "phien.aac") }
        assertFalse("bản ghi của A không được hiện trong B", tho().exists()); a.bk.undo(); a.moLai(); assertTrue(tho().exists()); laA(a)
    }

    @Test fun motTramGhiNhoMediaThat() = runBlocking {
        val a = May("a"); val r = a.r; val ids = ArrayList<String>()
        for (i in 0 until 100) {
            val u = when (i % 5) { 0 -> listOf(tep("Ảnh $i.png", Mau.anh(i)), tep("trung.jpg", Mau.anh(1))); 1 -> listOf(tep("Hồ sơ $i.pdf", Mau.pdf(i))); 2 -> listOf(tep("Thu $i.wav", Mau.am(i))); else -> emptyList() }
            val id = r.newDraft("Zalo"); u.forEach { r.attach(id, it).getOrThrow() }; r.move(listOf(id), "c${i % 8}")
            r.save(id, if (i % 2 == 0) "Tiêu đề $i" else "", if (i % 5 == 3) "☐ việc $i\n☑ xong $i" else "nội dung số $i https://vi.du/$i", "tag${i % 7}, Chung"); ids += id
            if (i % 5 == 0) r.dao.get(id)!!.files[0].let { r.machineText(it.id, 0, "ocr", "máy đọc $i", "0"); r.userText(it.id, 0, "sửa tay $i") }
            if (i % 6 == 0) r.remind(id, Plan(4_000_000_000_000 + i, Repeat.entries[i % 5], 4_000_000_000_000 + i))
            r.edit(id) { it.copy(pinned = i % 9 == 0, favorite = i % 4 == 0, isPrivate = i % 11 == 0, archived = i % 13 == 0) }
        }
        r.trash(ids.takeLast(5)); r.startEdit(ids[0])!!.let { r.typing(it, "đang sửa", "dở") }; r.newDraft(body = "nháp")
        val t = goi(a, "mat khau dai"); assertFalse(String(t, Charsets.ISO_8859_1).contains("manifest"))
        val b = May("b"); val m = b.nhan(t, "mat khau dai"); assertEquals(100, m.count("notes")); assertTrue(m.missing.isEmpty()); b.bk.commit(m); b.moLai()
        ids.forEach { id -> assertEquals(r.dao.get(id), b.r.dao.get(id)); assertEquals(r.dao.pieces(id), b.r.dao.pieces(id)) }
        assertEquals(r.dao.drafts().first(), b.r.dao.drafts().first()); assertEquals(r.dao.trash().first(), b.r.dao.trash().first()); assertEquals(r.dao.collections().first(), b.r.dao.collections().first())
        ids.flatMap { b.r.dao.get(it)!!.files }.forEach { f -> val x = b.r.files.file(f.sha256); assertEquals(f.sha256, Book.sha(x))
            when { f.isImage -> assertEquals(320, b.r.files.decode(f.sha256, 100)!!.width.let { w -> var v = w; while (v < 320) v *= 2; v }); f.isPdf -> { assertEquals(2, Pdf.pages(x)); assertNotNull(Pdf.render(x, 1, 200)) }; f.isAudio -> MediaPlayer().run { setDataSource(x.path); prepare(); assertTrue(duration in 900..1100); start(); release() } } }
        for (q in listOf("sua tay 45", "tieu de 98", "viec 33", "ho so 21", "chung")) assertEquals(q, r.search(q).let { s -> s.total to s.hits.map { it.full.note.id } }, b.r.search(q).let { s -> s.total to s.hits.map { it.full.note.id } })
        assertTrue(Book.check(b.cho.db, b.cho.blobs, true).let { it.whole && it.indexOk })
    }
    @Test fun thieuTepPhaiNeuTenKhongNoiLaDu() = runBlocking {
        val a = May("a"); val id = ghi(a, "Hợp đồng nhà", tep("hop dong.png", Mau.anh(3)), tep("con.png", Mau.anh(4))); a.r.files.file(a.r.dao.get(id)!!.files[0].sha256).delete()
        val b = May("b"); val m = b.nhan(goi(a)); assertEquals("hop dong.png", m.missing.single().file); assertEquals("Hợp đồng nhà", b.bk.warn.single().note); b.bk.commit(m); b.moLai(); assertEquals(1, b.r.dao.active().first().size)
    }
    @Test fun soKhongNhatQuanBiTuChoi() = runBlocking {
        suspend fun hong(ten: String, sql: String, chua: String) { val a = May("x$ten"); ghi(a, "x", tep("x.png", Mau.anh(5))); val g = goi(a); val b = May("y$ten")
            // Sửa cơ sở dữ liệu bên trong rồi đóng gói lại đúng mã băm: chỉ kiểm mã băm thì không phát hiện được.
            loi(chua) { b.nhan(suaTrong(g, sql)) } }
        hong("fk", "INSERT INTO tag VALUES('khong-co','a','a')", "không nhất quán"); hong("tt", "UPDATE note SET state='la'", ""); hong("sha", "UPDATE attachment SET sha256='../../x'", "không nhất quán"); hong("nhom", "UPDATE note SET collectionId='ma'", "không nhất quán"); hong("vw", "CREATE VIEW v AS SELECT 1", "mục lạ")
        val a = May("cm"); ghi(a, "tìm lại được"); val b = May("cm2"); b.bk.commit(b.nhan(suaTrong(goi(a), "DELETE FROM note_fts"))); b.moLai(); assertEquals("chỉ mục hỏng thì dựng lại", 1, b.r.search("tim lai").total)
    }
    /** Chỉ mục đủ 100 dòng, đúng 100 id, nhưng chữ của một ghi nhớ là chữ khác: đếm dòng thì không phát hiện được. */
    @Test fun chiMucDuIdNhungSaiChuThiTimTheoNoiDungThat() = runBlocking {
        val a = May("cm100"); val ids = List(100) { i -> ghi(a, "ghi nhớ số $i về dưa hấu$i") }
        val anh = a.r.newDraft().also { a.r.attach(it, tep("cm.png", Mau.anh(6))).getOrThrow(); a.r.save(it, "Hóa đơn", "", "Bảo hành"); a.r.machineText(a.r.dao.get(it)!!.files[0].id, 0, "ocr", "chữ trong ảnh thật", null) }
        val hong = suaTrong(goi(a), "UPDATE note_fts SET body='chu cu da bo', files='' WHERE noteId IN ('${ids[42]}','$anh')")
        val b = May("cm100b"); b.bk.commit(b.nhan(hong)); b.moLai()
        assertEquals(ids[42], b.r.search("dua hau42").hits.single().full.note.id); assertEquals("chữ sai không còn tìm ra", 0, b.r.search("chu cu da bo").total)
        assertEquals(anh, b.r.search("chu trong anh that").hits.single().full.note.id); assertEquals(1, b.r.search("bao hanh").total)
        ids.forEachIndexed { i, id -> assertTrue("$i", b.r.search("dua hau$i").hits.any { it.full.note.id == id }) }
    }
    @Test fun muoiNghinGhiNhoKhoiPhucBaoLau() = runBlocking {
        val a = May("10k"); val tu = "bảng giá mâm lốp xe nhà bếp tiền điện nước máy lạnh sửa chữa khách hàng báo cáo".split(" "); val ran = java.util.Random(3); val luc = System.currentTimeMillis()
        a.db.openHelper.writableDatabase.run { beginTransaction(); try { repeat(10_000) { i -> execSQL("INSERT INTO note(id,title,body,source,state,pinned,favorite,archived,isPrivate,suggestOff,createdAt,updatedAt) VALUES(?,?,?,'','saved',0,0,0,0,0,?,?)", arrayOf<Any>("n$i", "Tiêu đề $i", List(30) { tu[ran.nextInt(tu.size)] }.joinToString(" ") + " ma$i", luc, luc)) }; setTransactionSuccessful() } finally { endTransaction() } }
        val t = goi(a); val b = May("10kb"); val buoc = ArrayList<Float>(); val t0 = System.nanoTime(); val m = b.bk.prepare(t.inputStream(), null, { buoc += it }); val ms = (System.nanoTime() - t0) / 1_000_000
        android.util.Log.i("NNDO", "KHOI PHUC 10000 ghi nho, dung lai chi muc: ${ms}ms"); assertEquals(10_000, m.count("notes")); assertTrue("có báo tiến độ", buoc.size >= 50 && buoc.last() == 1f && buoc == buoc.sorted())
        b.bk.commit(m); b.moLai(); assertEquals("n9876", b.r.search("ma9876").hits.single().full.note.id); assertTrue("mất $ms ms", ms < 60_000)
    }
    private fun suaTrong(p: ByteArray, sql: String): ByteArray {
        val dau = DataInputStream(p.inputStream()).run { skipBytes(5); 9 + readInt() }; val muc = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(p, dau, p.size - dau)).use { z -> while (true) { val e = z.nextEntry ?: break; muc[e.name] = z.readBytes() } }
        val f = File(goc, "sua.db").apply { writeBytes(muc["data.db"]!!) }; Book.open(f) { it.execSQL(sql) }; Book.fold(f); muc["data.db"] = f.readBytes()
        val j = org.json.JSONObject(String(muc["manifest.json"]!!)).put("dbSha", Book.sha(f)).put("dbSize", f.length()); muc["manifest.json"] = j.toString().toByteArray()
        return ByteArrayOutputStream().also { o -> o.write(p, 0, dau); ZipOutputStream(o).run { muc.forEach { (n, b) -> putNextEntry(ZipEntry(n)); write(b); closeEntry() }; finish() } }.toByteArray()
    }
    @Test fun saiMatKhauTepHongThieuKhongDungSoCu() = runBlocking {
        val a = May("a"); soA(a); val k = goi(a, "mat khau dai"); val p = goi(a); val b = May("b"); ghi(b, "sổ B")
        loi("Sai mật khẩu") { b.nhan(k, "mat khau sai") }; assertTrue(runCatching { b.nhan(k) }.exceptionOrNull() is Backup.NeedPassword)
        for (t in listOf(k, p)) for (n in listOf(3, 40, t.size / 2, if (t === k) t.size - 1 else t.size * 3 / 4)) assertTrue("cắt $n/${t.size}", runCatching { b.nhan(t.copyOf(n), "mat khau dai") }.exceptionOrNull() is BackupError)
        for (i in listOf(k.size / 3, k.size * 2 / 3)) assertTrue(runCatching { b.nhan(k.clone().also { it[i] = (it[i].toInt() xor 1).toByte() }, "mat khau dai") }.exceptionOrNull() is BackupError)
        loi("không phải tệp sao lưu") { b.nhan("xin chào các bạn".toByteArray()) }; loi("dung lượng") { Backup(c, b.cho) { 1000 }.prepare(p.inputStream(), null) }
        val dau = DataInputStream(p.inputStream()).run { skipBytes(5); 9 + readInt() }
        val la = ByteArrayOutputStream().also { o -> o.write(p, 0, dau); val z = ZipOutputStream(o); ZipInputStream(ByteArrayInputStream(p, dau, p.size - dau)).use { i -> while (true) { val e = i.nextEntry ?: break; z.putNextEntry(ZipEntry(e.name)); i.copyTo(z); z.closeEntry(); if (e.name == "manifest.json") { z.putNextEntry(ZipEntry("../../thoat.txt")); z.write(1); z.closeEntry() } } }; z.finish() }.toByteArray()
        loi("Tệp sao lưu") { b.nhan(la) }; assertFalse(File(b.d, "thoat.txt").exists()); b.moLai(); laB(b)
    }
    @Test fun xoaTrongLucSaoLuuVanDuTep() = runBlocking {
        val a = May("a"); val id = ghi(a, "xóa giữa chừng", tep("z.png", Mau.anh(9))); val sha = a.r.dao.get(id)!!.files.single().sha256; var xong = false; val o = ByteArrayOutputStream()
        a.bk.export(a.r, o, null) { if (!xong) { xong = true; runBlocking { a.r.purge(id) } } }; assertFalse(a.r.files.file(sha).exists())
        val b = May("b"); b.bk.commit(b.nhan(o.toByteArray())); b.moLai(); assertTrue(b.r.files.file(sha).exists())
    }
}
