package vn.tomtom.nhonhanh

import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.data.*
import java.io.File

/** Kiểm thử luồng dữ liệu trên Android thật, chỉ dùng dữ liệu giả. */
@RunWith(AndroidJUnit4::class)
class FlowTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo = Repo(Db.open(c, null), FileStore(c))
    private fun tep(ten: String, noiDung: String): Uri {
        val f = File(File(c.cacheDir, "cam").apply { mkdirs() }, ten).apply { writeText(noiDung) }
        return FileProvider.getUriForFile(c, "${c.packageName}.files", f)
    }
    private suspend fun luu(body: String, title: String = ""): String = repo.newDraft().also { assertTrue(repo.save(it, title, body)) }
    private suspend fun tim(q: String) = repo.search(q, Kind.ALL, null, null, false).map { it.full.note.id }

    @Test fun luuKhongTieuDeVaTimKhongDau() = runBlocking {
        val a = luu("Bảng giá mâm Pajero 7 triệu, lốp 265/60R18")
        val b = luu("Hoá đơn tiền điện")
        listOf("gia mam", "Pajero", "265/60R18", "giá 7 triệu").forEach { assertEquals(it, listOf(a), tim(it)) }
        assertEquals(listOf(b), tim("hóa đơn"))
        assertTrue(tim("khongtontai").isEmpty())
    }
    @Test fun bamLuuNhieuLanChiMotBanGhi() = runBlocking {
        val id = repo.newDraft()
        List(5) { async { repo.save(id, "", "một lần thôi") } }.awaitAll()
        assertEquals(1, repo.dao.active().first().size)
        assertEquals(1, tim("một lần").size)
    }
    @Test fun nhapDenMuonKhongLamMatBanDaLuu() = runBlocking {
        val id = luu("bản đã lưu")
        repo.typing(id, "", "đang sửa dở")
        assertEquals("bản đã lưu", repo.dao.get(id)!!.note.body)
        repo.discard(id)
        assertEquals("bản đã lưu", repo.dao.get(id)!!.note.body)
    }
    @Test fun trungTepXoaMotBanKhongMatTepBanKia() = runBlocking {
        val u = tep("trung.txt", "noi dung trung ${System.nanoTime()}")
        val a = luu("a"); val b = luu("b")
        repo.attach(a, u).getOrThrow(); repo.attach(b, u).getOrThrow()
        val sha = repo.dao.get(a)!!.files.single().sha256
        assertEquals(sha, repo.dao.get(b)!!.files.single().sha256)
        repo.purge(a)
        assertTrue(repo.files.file(sha).exists())
        repo.purge(b)
        assertFalse(repo.files.file(sha).exists())
    }
    @Test fun anhHongVanGiuTep() = runBlocking {
        val id = repo.newDraft()
        repo.attach(id, tep("hong.jpg", "day khong phai anh")).getOrThrow()
        assertTrue(repo.save(id, "", ""))
        val a = repo.dao.get(id)!!.files.single()
        assertTrue(repo.files.file(a.sha256).exists())
        assertFalse(a.isImage)
    }
    @Test fun nguonHetHanBaoLoiKhongMatGhiNho() = runBlocking {
        val id = luu("còn nguyên")
        assertTrue(repo.attach(id, Uri.parse("content://khong.ton.tai/1")).isFailure)
        assertEquals("còn nguyên", repo.dao.get(id)!!.note.body)
    }
    @Test fun thungRacKhoiPhucDuTepVaTag() = runBlocking {
        val id = luu("báo giá")
        repo.attach(id, tep("bg.txt", "x${System.nanoTime()}")).getOrThrow()
        repo.setTags(id, "Xe, Phụ tùng")
        repo.trash(listOf(id)); assertTrue(tim("báo giá").isEmpty())
        repo.restore(id); assertEquals(listOf(id), tim("phu tung"))
        assertEquals(1, repo.dao.get(id)!!.files.size)
    }
    @Test fun gopNhomKhongMatGhiNho() = runBlocking {
        val id = luu("thuộc nhóm"); repo.move(listOf(id), "c3")
        repo.removeCollection("c3", "c2")
        assertEquals("c2", repo.dao.get(id)!!.note.collectionId)
        assertEquals(7, repo.dao.collections().first().size)
    }
    @Test fun muoiNghinGhiNho() = runBlocking {
        val tu = "bảng giá mâm lốp xe nhà bếp tiền điện nước máy lạnh sửa chữa khách hàng báo cáo".split(" ")
        val r = java.util.Random(7)
        repeat(10_000) { i -> luu(List(30) { tu[r.nextInt(tu.size)] }.joinToString(" ") + if (i == 4321) " Florida" else "") }
        val t = System.nanoTime()
        assertEquals(1, tim("florida").size)
        val hiem = (System.nanoTime() - t) / 1_000_000
        val t2 = System.nanoTime(); tim("gia mam")
        android.util.Log.i("NNDO", "10000 ghi nho: tu hiem ${hiem}ms, tu pho bien ${(System.nanoTime() - t2) / 1_000_000}ms")
        Unit
    }
    @Test fun moAppKhongLoi() { ActivityScenario.launch(MainActivity::class.java).use { Thread.sleep(3000); InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /sdcard/tong-quan.png").use { fd -> android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).readBytes() } } }
}
