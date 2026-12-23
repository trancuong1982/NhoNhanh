package vn.tomtom.nhonhanh

import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.core.*
import vn.tomtom.nhonhanh.data.*
import java.io.File

/** Bài hồi quy cho các lỗi của 0.1.0. Bốn bài đầu đã được xác nhận HỎNG trên mã 0.1.0. */
@RunWith(AndroidJUnit4::class)
class HoiQuyTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo = Repo(Db.open(c, null), FileStore(c))
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private fun tep(ten: String, b: ByteArray = png + System.nanoTime().toString().toByteArray()): Uri = FileProvider.getUriForFile(c, "${c.packageName}.files",
        File(File(c.cacheDir, "cam").apply { mkdirs() }, ten).apply { writeBytes(b) })
    private suspend fun mau(soAnh: Int = 2): Full {
        val id = repo.newDraft(); repeat(soAnh) { repo.attach(id, tep("goc$it.png")).getOrThrow() }
        repo.move(listOf(id), "c3"); repo.save(id, "Gốc", "nội dung", "Xe, Lốp")
        return repo.dao.get(id)!!
    }
    private suspend fun nguyenTrang(goc: Full) {
        val x = repo.dao.get(goc.note.id)!!
        assertEquals(goc.note, x.note); assertEquals(goc.files, x.files); assertEquals(goc.tags.toSet(), x.tags.toSet())
        x.files.forEach { assertTrue("tệp gốc phải còn", repo.files.file(it.sha256).exists()) }
    }

    // Nhóm 1: Bỏ sửa phải trả về nguyên trạng.
    @Test fun boSuaGiuNguyenAnhTagNhom() = runBlocking {
        val goc = mau(); val e = repo.startEdit(goc.note.id)!!
        repo.dao.get(e)!!.files.forEach { repo.detach(it) }
        repo.attach(e, tep("them.png")).getOrThrow()
        repo.typing(e, "Khác", "chữ khác", "Tag mới"); repo.move(listOf(e), "c1")
        val them = repo.dao.get(e)!!.files.single().sha256
        nguyenTrang(goc)
        repo.discard(e)
        nguyenTrang(goc)
        assertFalse("ảnh thêm dở phải được dọn", repo.files.file(them).exists())
        assertTrue(repo.dao.drafts().first().isEmpty())
        assertEquals(goc.note.id, repo.search("goc").hits.single().full.note.id)
    }
    @Test fun luuSuaDoiDungMotLan() = runBlocking {
        val goc = mau(); val e = repo.startEdit(goc.note.id)!!
        val (giu, bo) = repo.dao.get(e)!!.files
        repo.detach(bo); repo.attach(e, tep("them.png")).getOrThrow(); repo.move(listOf(e), "c1")
        assertEquals(goc.note.id, repo.save(e, "Mới", "chữ mới", "Nhà"))
        assertNull(repo.save(e, "Mới", "chữ mới", "Nhà"))
        val x = repo.dao.get(goc.note.id)!!
        assertEquals(2, x.files.size); assertEquals("giữ id để không mất chữ đã đọc", giu.originId, x.files[0].id)
        assertEquals(listOf("Nhà"), x.tags.map { it.name }); assertEquals("c1", x.note.collectionId); assertEquals(goc.note.createdAt, x.note.createdAt)
        assertFalse(repo.files.file(bo.sha256).exists()); assertEquals(1, repo.dao.active().first().size)
    }
    @Test fun suaDoMoLaiDungNhap() = runBlocking {
        val goc = mau(); val e = repo.startEdit(goc.note.id)!!; repo.typing(e, "dở", "dang dở")
        assertEquals(e, repo.startEdit(goc.note.id)); assertTrue(repo.changed(e)); assertEquals("dang dở", repo.dao.get(e)!!.note.body)
    }
    @Test fun moSuaRoiThoatKhongBiCoiLaDoi() = runBlocking { assertFalse(repo.changed(repo.startEdit(mau().note.id)!!)) }
    @Test fun xoaVinhVienDonCaNhapSua() = runBlocking {
        val goc = mau(); repo.startEdit(goc.note.id); repo.purge(goc.note.id)
        assertTrue(repo.dao.drafts().first().isEmpty()); goc.files.forEach { assertFalse(repo.files.file(it.sha256).exists()) }
    }

    // Nhóm 2: ghi nhớ cũ không bị bỏ sót khi lọc hoặc khi có nhiều kết quả.
    @Test fun anhCuKhongBiBoSot() = runBlocking {
        val cu = repo.newDraft(); repo.attach(cu, tep("cu.png")).getOrThrow(); repo.save(cu, "", "báo giá cũ nhất"); delay(5)
        repeat(600) { repo.save(repo.newDraft(), "", "báo giá số $it") }
        assertEquals(listOf(cu), repo.search("bao gia", Filter(Kind.IMAGE)).hits.map { it.full.note.id })
        val het = repo.search("bao gia", limit = 1000); assertEquals(601, het.total); assertEquals(cu, het.hits.last().full.note.id)
        assertEquals("trang đầu vẫn báo đủ tổng", 601, repo.search("bao gia").total)
    }
    @Test fun tieuDeCuVanXepTren() = runBlocking {
        val cu = repo.newDraft().also { repo.save(it, "Pajero", "x") }; delay(5)
        repeat(600) { repo.save(repo.newDraft(), "", "có nhắc Pajero $it") }
        assertEquals(cu, repo.search("pajero").hits.first().full.note.id)
    }

    // Nhóm 3: một lần chia sẻ, một nháp.
    @Test fun chiaSeLapKhongSinhHaiNhap() = runBlocking {
        List(4) { async { repo.newDraft("Zalo", "", "nội dung", "cung-mot-id") } }.awaitAll()
        assertEquals(1, repo.dao.drafts().first().size)
    }

    // Nhóm 4: nhiều nháp cùng lúc không che nhau, và nháp giữ cả tag.
    @Test fun nhieuNhapGiuDu() = runBlocking {
        val ids = List(3) { repo.newDraft().also { id -> repo.typing(id, "", "nháp $id", "Tag") } }
        assertEquals(ids.toSet(), repo.dao.drafts().first().map { it.note.id }.toSet())
        assertTrue(repo.dao.drafts().first().all { it.tags.single().name == "Tag" })
    }

    /** Dựng đúng cơ sở dữ liệu của 0.1.0 rồi mở bằng bản mới; Room tự đối chiếu lược đồ sau khi nâng cấp. */
    @Test fun nangCapTu010() = runBlocking {
        val ten = "nang-cap.db"; c.deleteDatabase(ten)
        c.openOrCreateDatabase(ten, 0, null).use { d ->
            listOf("CREATE TABLE note (id TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, url TEXT, source TEXT NOT NULL, collectionId TEXT, state TEXT NOT NULL, pinned INTEGER NOT NULL, favorite INTEGER NOT NULL, archived INTEGER NOT NULL, isPrivate INTEGER NOT NULL, eventAt INTEGER, deletedAt INTEGER, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, draftTitle TEXT, draftBody TEXT, PRIMARY KEY(id))",
                "CREATE INDEX index_note_state_deletedAt_archived_createdAt ON note (state, deletedAt, archived, createdAt)", "CREATE INDEX index_note_collectionId ON note (collectionId)",
                "CREATE TABLE attachment (id TEXT NOT NULL, noteId TEXT NOT NULL, position INTEGER NOT NULL, name TEXT NOT NULL, mime TEXT NOT NULL, size INTEGER NOT NULL, sha256 TEXT NOT NULL, machineText TEXT, userText TEXT, textState TEXT NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(noteId) REFERENCES note(id) ON UPDATE NO ACTION ON DELETE CASCADE )",
                "CREATE INDEX index_attachment_noteId ON attachment (noteId)", "CREATE INDEX index_attachment_sha256 ON attachment (sha256)",
                "CREATE TABLE tag (noteId TEXT NOT NULL, norm TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY(noteId, norm), FOREIGN KEY(noteId) REFERENCES note(id) ON UPDATE NO ACTION ON DELETE CASCADE )",
                "CREATE TABLE collection (id TEXT NOT NULL, name TEXT NOT NULL, position INTEGER NOT NULL, hidden INTEGER NOT NULL, PRIMARY KEY(id))",
                "CREATE VIRTUAL TABLE note_fts USING FTS4(noteId TEXT NOT NULL, title TEXT NOT NULL, tags TEXT NOT NULL, body TEXT NOT NULL, files TEXT NOT NULL, notindexed=noteId)",
                "INSERT INTO note VALUES('a','Gốc','báo giá',NULL,'Zalo','c3','saved',1,0,0,0,NULL,NULL,10,11,NULL,'đang sửa dở')", "INSERT INTO note VALUES('b','','',NULL,'',NULL,'draft',0,0,0,0,NULL,NULL,20,21,'','nháp mới')",
                "INSERT INTO attachment VALUES('f','a',0,'x.png','image/png',5,'sha',NULL,NULL,'none',10)", "INSERT INTO tag VALUES('a','xe','Xe')", "INSERT INTO collection VALUES('c3','Mua sắm',3,0)",
                "INSERT INTO note_fts VALUES('a','goc','xe','bao gia zalo','x png')").forEach { d.execSQL(it) }
            d.version = 1
        }
        val db = Db.open(c, ten); val r = Repo(db, FileStore(c))
        val a = r.dao.get("a")!!
        assertEquals("báo giá", a.note.body); assertTrue(a.note.pinned); assertEquals("Xe", a.tags.single().name); assertEquals("pending", a.files.single().textState)
        val s = r.dao.copyOf("a")!!; assertEquals("đang sửa dở", s.note.body); assertEquals("f", s.files.single().originId); assertEquals("Xe", s.tags.single().name)
        assertEquals("nháp mới", r.dao.get("b")!!.note.body); assertEquals("a", r.search("bao gia").hits.single().full.note.id)
        db.close(); c.deleteDatabase(ten); Unit
    }
}
