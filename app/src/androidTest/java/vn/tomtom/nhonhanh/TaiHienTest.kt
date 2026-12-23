package vn.tomtom.nhonhanh

import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.data.*
import java.io.File

/** Tái hiện lỗi 0.1.0: các bài này PHẢI hỏng trên mã cũ. */
@RunWith(AndroidJUnit4::class)
class TaiHienTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo = Repo(Db.open(c, null), FileStore(c))
    private fun tep(ten: String, b: ByteArray): Uri = FileProvider.getUriForFile(c, "${c.packageName}.files",
        File(File(c.cacheDir, "cam").apply { mkdirs() }, ten).apply { writeBytes(b) })
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    private suspend fun mau(): String {
        val id = repo.newDraft(); repo.attach(id, tep("goc.png", png + System.nanoTime().toString().toByteArray())).getOrThrow()
        repo.setTags(id, "Xe"); repo.move(listOf(id), "c3"); repo.save(id, "Gốc", "nội dung"); return id
    }
    @Test fun boAnhRoiBoSua() = runBlocking {
        val id = mau(); val a = repo.dao.get(id)!!.files.single()
        repo.detach(a); repo.discard(id)
        assertEquals("ảnh gốc phải còn", 1, repo.dao.get(id)!!.files.size)
        assertTrue(repo.files.file(a.sha256).exists())
    }
    @Test fun themAnhRoiBoSua() = runBlocking {
        val id = mau(); repo.attach(id, tep("them.png", png + 1)).getOrThrow(); repo.discard(id)
        assertEquals(1, repo.dao.get(id)!!.files.size)
    }
    @Test fun doiTagNhomRoiBoSua() = runBlocking {
        val id = mau(); repo.setTags(id, "Khác"); repo.move(listOf(id), "c1"); repo.discard(id)
        assertEquals(listOf("Xe"), repo.dao.get(id)!!.tags.map { it.name }); assertEquals("c3", repo.dao.get(id)!!.note.collectionId)
    }
    @Test fun anhCuKhongBiBoSot() = runBlocking {
        val cu = repo.newDraft(); repo.attach(cu, tep("cu.png", png + 2)).getOrThrow(); repo.save(cu, "", "báo giá cũ nhất")
        Thread.sleep(5)
        repeat(600) { repo.save(repo.newDraft(), "", "báo giá số $it") }
        assertEquals(listOf(cu), repo.search("bao gia", Kind.IMAGE, null, null, false).map { it.full.note.id })
    }
}
