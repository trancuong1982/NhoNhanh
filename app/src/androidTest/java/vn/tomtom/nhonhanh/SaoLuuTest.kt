package vn.tomtom.nhonhanh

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
import java.util.zip.*

@RunWith(AndroidJUnit4::class)
class SaoLuuTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val goc = File(c.cacheDir, "saoluu-${System.nanoTime()}").apply { mkdirs() }
    @After fun don() { goc.deleteRecursively() }

    /** Một "điện thoại" giả, có thư mục dữ liệu riêng. */
    private inner class May(ten: String) {
        val d = File(goc, ten).apply { mkdirs() }
        val cho = Place(File(d, "db/nn.db").also { it.parentFile!!.mkdirs() }, File(d, "blob"), File(d, "restore"))
        val bk = Backup(c, cho)
        var db = Db.open(c, cho.db.path); var r = Repo(db, FileStore(c, d))
        fun dong() = db.close()
        fun moLai() { db = Db.open(c, cho.db.path); r = Repo(db, FileStore(c, d)) }
    }
    private fun tep(ten: String, b: ByteArray): Uri = FileProvider.getUriForFile(c, "${c.packageName}.files", File(File(c.cacheDir, "cam").apply { mkdirs() }, ten).apply { writeBytes(b) })
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private suspend fun day(m: May): String {
        val r = m.r; val id = r.newDraft("Zalo")
        r.attach(id, tep("a.png", png + ByteArray(300_000) { (it * 7).toByte() })).getOrThrow(); r.attach(id, tep("b.pdf", "%PDF-1.7 giả ${System.nanoTime()}".toByteArray())).getOrThrow()
        r.attach(id, tep("c.ogg", "OggS âm thanh".toByteArray())).getOrThrow(); r.move(listOf(id), "c3"); r.save(id, "Bảng giá mâm", "nội dung", "Xe, Lốp")
        r.machineText(r.dao.get(id)!!.files[0].id, 0, "ocr", "265/60R18 máy đọc", "0"); r.userText(r.dao.get(id)!!.files[0].id, 0, "265/60R18 đã sửa")
        r.remind(id, Plan(4_000_000_000_000, Repeat.MONTH, 4_000_000_000_000)); r.edit(id) { it.copy(pinned = true, isPrivate = true) }
        r.startEdit(id)!!.let { r.typing(it, "đang sửa dở", "x") }; r.newDraft(body = "nháp mới"); return id
    }
    private suspend fun goi(m: May, pw: String?) = ByteArrayOutputStream().also { m.bk.export(m.r, it, pw?.toCharArray()) }.toByteArray()
    private suspend fun giong(a: May, b: May, id: String) {
        assertEquals(a.r.dao.get(id), b.r.dao.get(id)); assertEquals(a.r.dao.pieces(id), b.r.dao.pieces(id)); assertEquals(a.r.dao.drafts().first(), b.r.dao.drafts().first()); assertEquals(a.r.dao.collections().first(), b.r.dao.collections().first())
        b.r.dao.get(id)!!.files.forEach { assertArrayEquals(a.r.files.file(it.sha256).readBytes(), b.r.files.file(it.sha256).readBytes()) }
        assertEquals("tìm được ngay sau khôi phục", id, b.r.search("265/60R18 đã sửa").hits.single().full.note.id)
    }
    private fun loi(chua: String, f: () -> Unit) { try { f() } catch (e: BackupError) { assertTrue("${e.message}", e.message!!.contains(chua)); return }; fail("phải báo lỗi: $chua") }

    @Test fun saoLuuKhoiPhucDuRoiQuayLai() = runBlocking {
        val a = May("a"); val id = day(a); val t = goi(a, "mat khau dai"); assertFalse("không lộ nội dung", String(t, Charsets.ISO_8859_1).contains("manifest"))
        val b = May("b"); val cu = b.r.newDraft(); b.r.attach(cu, tep("cu.txt", "tệp cũ".toByteArray())); b.r.save(cu, "", "dữ liệu cũ máy B")
        repeat(2) {   // khôi phục cùng tệp hai lần không nhân đôi
            val m = b.bk.prepare(t.inputStream(), "mat khau dai".toCharArray()); assertEquals(listOf(1, 2, 1, 1, 1, 1, 8), listOf("notes", "drafts", "images", "pdfs", "audios", "reminders", "collections").map(m::count))
            if (it == 0) assertEquals("chưa xác nhận thì dữ liệu cũ nguyên", "dữ liệu cũ máy B", b.r.dao.get(cu)!!.note.body)
            b.bk.commit(); b.dong(); b.bk.swap(); b.moLai(); giong(a, b, id); assertEquals(1, b.r.dao.active().first().size); assertTrue(b.bk.canUndo)
            if (it == 0) { b.bk.undo(); b.dong(); b.bk.swap(); b.moLai(); assertEquals("dữ liệu cũ máy B", b.r.dao.get(cu)!!.note.body); assertTrue(b.r.files.file(b.r.dao.get(cu)!!.files.single().sha256).exists()) }
        }
        a.dong(); b.dong()
    }
    @Test fun matDienOTungBuoc() = runBlocking {
        val a = May("a"); val id = day(a); val t = goi(a, null)
        for (k in 0..5) {
            val b = May("b$k"); b.r.save(b.r.newDraft(), "", "cũ"); b.bk.prepare(t.inputStream(), null); b.bk.commit(); b.dong()
            assertTrue(runCatching { b.bk.swap { if (it == k) throw IOException("mất điện") } }.isFailure)
            b.bk.swap(); b.moLai(); giong(a, b, id); assertEquals(1, b.r.dao.active().first().size); assertFalse(File(b.cho.work, "READY").exists()); b.dong()
        }
        // Mất điện trước khi xác nhận: sổ cũ nguyên vẹn.
        val d = May("d"); d.r.save(d.r.newDraft(), "", "cũ"); d.bk.prepare(t.inputStream(), null); d.dong(); d.bk.swap(); d.moLai(); assertEquals("cũ", d.r.dao.active().first().single().note.body); d.dong(); a.dong()
    }
    @Test fun saiMatKhauTepHongThieu() = runBlocking {
        val a = May("a"); day(a); val k = goi(a, "mat khau dai"); val p = goi(a, null); val b = May("b"); b.r.save(b.r.newDraft(), "", "cũ")
        loi("Sai mật khẩu") { b.bk.prepare(k.inputStream(), "mat khau sai".toCharArray()) }
        assertTrue(runCatching { b.bk.prepare(k.inputStream(), null) }.exceptionOrNull() is Backup.NeedPassword)
        for (t in listOf(k, p)) {
            // Bản không mã hóa: byte cuối chỉ là mục lục zip, mọi nội dung đã được đối chiếu bằng mã băm.
            for (n in listOf(3, 40, t.size / 2, if (t === k) t.size - 1 else t.size * 3 / 4)) assertTrue("cắt còn $n trên ${t.size}, mã hóa ${t === k}", runCatching { b.bk.prepare(t.copyOf(n).inputStream(), "mat khau dai".toCharArray()) }.exceptionOrNull() is BackupError)
            // Lật một bit ở bản không mã hóa có thể rơi vào ngày giờ của mục zip, không phải nội dung.
            if (t === k) for (i in listOf(t.size / 3, t.size * 2 / 3)) assertTrue("lật bit $i", runCatching { b.bk.prepare(t.clone().also { it[i] = (it[i].toInt() xor 1).toByte() }.inputStream(), "mat khau dai".toCharArray()) }.exceptionOrNull() is BackupError)
        }
        loi("không phải tệp sao lưu") { b.bk.prepare("xin chào các bạn".byteInputStream(), null) }
        assertEquals("cũ", b.r.dao.active().first().single().note.body); assertFalse(File(b.cho.work, "new").exists()); a.dong(); b.dong()
    }
    @Test fun chanDuongDanLaVaThieuDungLuong() = runBlocking {
        val a = May("a"); day(a); val p = goi(a, null); val dau = DataInputStream(p.inputStream()).run { skipBytes(5); 9 + readInt() }
        val la = ByteArrayOutputStream().also { o -> o.write(p, 0, dau); val z = ZipOutputStream(o); ZipInputStream(ByteArrayInputStream(p, dau, p.size - dau)).use { i -> while (true) { val e = i.nextEntry ?: break; z.putNextEntry(ZipEntry(e.name)); i.copyTo(z); z.closeEntry()
            if (e.name == "manifest.json") { z.putNextEntry(ZipEntry("../../thoat.txt")); z.write(1); z.closeEntry() } } }; z.finish() }.toByteArray()
        val b = May("b"); loi("Tệp sao lưu") { b.bk.prepare(la.inputStream(), null) }; assertFalse(File(b.d, "thoat.txt").exists())
        loi("dung lượng") { Backup(c, b.cho) { 1000 }.prepare(p.inputStream(), null) }; a.dong(); b.dong()
    }
    @Test fun xoaTrongLucSaoLuuVanDuTep() = runBlocking {
        val a = May("a"); val id = day(a); val sha = a.r.dao.get(id)!!.files.map { it.sha256 }; var xong = false; val o = ByteArrayOutputStream()
        a.bk.export(a.r, o, null) { if (!xong) { xong = true; runBlocking { a.r.purge(id) } } }
        assertTrue("xong là dọn", sha.none { a.r.files.file(it).exists() })
        val b = May("b"); assertEquals(1, b.bk.prepare(o.toByteArray().inputStream(), null).count("notes")); b.bk.commit(); b.dong(); b.bk.swap(); b.moLai(); sha.forEach { assertTrue(b.r.files.file(it).exists()) }; a.dong(); b.dong()
    }
}
