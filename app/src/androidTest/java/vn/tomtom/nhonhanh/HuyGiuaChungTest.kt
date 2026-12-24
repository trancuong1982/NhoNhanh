package vn.tomtom.nhonhanh

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/** Lệnh ghi nháp bị hủy đúng lúc đang ghi, vì người dùng bấm Lưu hay rời màn. Lệnh sau đó không được phép kẹt. */
@RunWith(AndroidJUnit4::class)
class HuyGiuaChungTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App
    private fun luong() = Thread.getAllStackTraces().filter { (t, s) -> t.name.startsWith("nn-db") || t.name.startsWith("DefaultDispatcher") && s.any { "nhonhanh" in it.className || "room" in it.className } }.entries.joinToString("\n") { (t, s) -> "TH ${t.name} ${t.state}: " + s.take(14).joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName + ":" + it.lineNumber } }

    @Test fun ghiNhapBiHuyKhongLamKetLenhSau(): Unit = runBlocking {
        val r = app.repo; val id = r.newDraft(); val rnd = Random(7); var lau = 0L; val n = InstrumentationRegistry.getArguments().getString("dai")?.toInt() ?: 1500
        try {
            repeat(n) { i ->
                val j = launch(Dispatchers.Default) { r.typing(id, "", "gõ $i", "") }
                val cho = rnd.nextInt(3000); val t0 = System.nanoTime(); while ((System.nanoTime() - t0) / 1000 < cho) { }
                j.cancel()
                val t = System.nanoTime(); val xong = async(Dispatchers.Default) { r.typing(id, "", "lưu $i", "") }
                if (withTimeoutOrNull(8000) { xong.await() } == null) { android.util.Log.e("NNDO", "KET o lan $i\n" + luong()); println("KET $i\n" + luong()); fail("lệnh ghi thứ $i kẹt sau khi lệnh trước bị hủy ở ${cho}us\n" + luong()) }
                lau = maxOf(lau, (System.nanoTime() - t) / 1_000_000)
                assertEquals("lưu $i", r.dao.get(id)!!.note.body)
            }
        } finally { withTimeoutOrNull(3000) { r.discard(id) } }
        android.util.Log.i("NNDO", "HUY GIUA CHUNG $n lan: khong ket, cham nhat ${lau}ms")
        Unit
    }
}
