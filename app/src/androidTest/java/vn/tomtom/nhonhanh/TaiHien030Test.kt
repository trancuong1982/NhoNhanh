package vn.tomtom.nhonhanh

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.core.*
import vn.tomtom.nhonhanh.data.*
import java.io.*

/** Phải HỎNG trên 0.3.0. */
@RunWith(AndroidJUnit4::class)
class TaiHien030Test {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val app = c.applicationContext as App
    /** App bị thoát bằng exit(0): cơ sở dữ liệu không được đóng, giao dịch đã commit còn nằm trong -wal. */
    @Test fun quayLaiMatGiaoDichTrongWal() = runBlocking {
        val g = File(c.cacheDir, "th-${System.nanoTime()}"); fun cho(t: String) = Place(File(g, "$t/db/nn.db").also { it.parentFile!!.mkdirs() }, File(g, "$t/blob"), File(g, "$t/restore"))
        val a = cho("a"); val da = Db.open(c, a.db.path); val ra = Repo(da, FileStore(c, File(g, "a")))
        ra.save(ra.newDraft(), "", "ghi nhớ một"); da.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        ra.save(ra.newDraft(), "", "ghi nhớ hai chỉ trong WAL"); assertTrue(File(a.db.path + "-wal").length() > 0)
        val b = cho("b"); val db = Db.open(c, b.db.path); val rb = Repo(db, FileStore(c, File(g, "b"))); rb.save(rb.newDraft(), "", "sổ B")
        val o = ByteArrayOutputStream(); Backup(c, b).export(rb, o, null)
        val k = Backup(c, a); k.prepare(o.toByteArray().inputStream(), null); k.commit(); k.swap(); k.undo(); k.swap()
        val r = Repo(Db.open(c, a.db.path), FileStore(c, File(g, "a")))
        assertEquals(2, r.search("ghi nho").total)
    }
    @Test fun chonLaiMotTepKhongDuocQuenHaiTepConLai() = runBlocking {
        val r = app.repo; val id = r.newDraft(); r.receive(id, List(3) { Uri.parse("content://khong.co/$it") }); r.copyWaiting()
        r.dao.clearIntake(id)   // đúng những gì nút Chọn lại làm
        r.receive(id, listOf(Uri.parse("content://khong.co/9"))); r.copyWaiting()
        val n = r.dao.intakeOf(id).size; r.purge(id); assertEquals(3, n)
    }
    @Test fun batRiengTuPhaiXoaTenTrenThongBaoCu() = runBlocking {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("pm grant ${c.packageName} android.permission.POST_NOTIFICATIONS")).use { it.readBytes() }
        val nm = app.getSystemService(android.app.NotificationManager::class.java); val id = app.repo.newDraft(); app.repo.save(id, "", "lương tháng này"); val t = System.currentTimeMillis() + 60_000
        app.repo.remind(id, Plan(t, Repeat.NONE, t)); app.remind.sync(id, t + 1000); Thread.sleep(500)
        fun ten() = nm.activeNotifications.first { it.tag == id }.notification.extras.getCharSequence("android.text")?.toString()
        assertEquals("lương tháng này", ten()); app.repo.edit(id) { it.copy(isPrivate = true) }; Thread.sleep(500); val x = ten(); app.repo.purge(id); assertNull(x)
    }
}
