package vn.tomtom.nhonhanh

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Chỉ chạy khi máy ảo đã cài 0.2.0, có dữ liệu do 0.2.0 tạo, rồi cài đè bản này. */
@RunWith(AndroidJUnit4::class)
class CaiDeTest {
    @Test fun duLieu020ConNguyen() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("caide") == "1")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App
        val f = app.repo.dao.active().first().single { it.files.size == 2 }
        f.files.forEach { assertTrue(app.repo.files.file(it.sha256).exists()) }
        assertEquals(f.note.id, app.repo.search("pajero").hits.single().full.note.id)
        android.util.Log.i("NNDO", "CAI DE 0.2.0 -> ${BuildConfig.VERSION_NAME}: giữ đủ ${f.files.size} ảnh"); Unit
    }
}
