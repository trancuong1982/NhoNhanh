package vn.tomtom.nhonhanh

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.data.*
import java.io.*

/** Chạy qua nhiều tiến trình thật do tools/thu-may-ao.sh điều khiển: tiến trình bị giết bằng SIGKILL ở đúng thao tác được chỉ định. */
@RunWith(AndroidJUnit4::class)
class TatThatTest {
    private val arg = InstrumentationRegistry.getArguments()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App
    private fun buoc(b: String) = assumeTrue(arg.getString("buoc") == b)
    private fun henTat() = File(app.filesDir, "ngat-o").writeText(arg.getString("o")!!)
    private fun tat() { android.os.Process.killProcess(android.os.Process.myPid()); Thread.sleep(5000) }

    @Test fun t1KhoiPhucB() = runBlocking {
        buoc("1"); val r = app.repo; r.dao.active().first().forEach { r.purge(it.note.id) }
        r.save(r.newDraft(), "", "A một"); r.save(r.newDraft(), "", "A hai trong WAL")
        val d = File(app.cacheDir, "b${System.nanoTime()}").apply { mkdirs() }; val cho = Place(File(d, "b.db"), File(d, "blob"), File(d, "restore")); val rb = Repo(Db.open(app, cho.db.path), FileStore(app, d)); rb.save(rb.newDraft(), "", "chỉ có B")
        val o = ByteArrayOutputStream(); Backup(app, cho).export(rb, o, null); app.backup.commit(app.backup.prepare(o.toByteArray().inputStream(), null)); henTat(); tat()
    }
    @Test fun t2LaBRoiQuayLai() = runBlocking { buoc("2"); assertNull(app.broken); assertEquals(listOf("chỉ có B"), app.repo.dao.active().first().map { it.note.body }); assertFalse(File(app.filesDir, "ngat-o").exists()); app.backup.undo(); henTat(); tat() }
    @Test fun t3LaA() = runBlocking { buoc("3"); assertNull(app.broken); assertEquals(setOf("A một", "A hai trong WAL"), app.repo.dao.active().first().map { it.note.body }.toSet()); assertEquals(1, app.repo.search("trong wal").total); assertFalse(File(app.filesDir, "ngat-o").exists()) }
}
