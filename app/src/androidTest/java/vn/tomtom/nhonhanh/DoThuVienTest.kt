package vn.tomtom.nhonhanh

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.ui.*

/** Đo thời gian từ lúc chạm Thư viện tới lúc thấy ghi nhớ đầu tiên, với 1.500 ghi nhớ giả. Chỉ in số đo, dùng để so hai bản trên cùng máy. */
@RunWith(AndroidJUnit4::class)
class DoThuVienTest {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    @Test fun moThuVien() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App; val r = app.repo
        val ds = runBlocking { r.dao.active().first().forEach { r.purge(it.note.id) }; List(1500) { i -> r.newDraft().also { r.save(it, "Ghi nhớ giả $i", "nội dung thử $i dòng một\ndòng hai", null) } } }
        try {
            ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf(null) }) } }; fun co(s: String) = ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty()
            ui.waitUntil(20_000) { co("Ghi nhớ giả 1499") }
            val l = List(15) { val t = System.nanoTime(); ui.onNodeWithText("Thư viện").performClick(); ui.waitUntil(20_000) { co("Mọi loại") && co("Ghi nhớ giả 1499") }; val ms = (System.nanoTime() - t) / 1_000_000; ui.onNodeWithText("Tổng quan").performClick(); ui.waitUntil(20_000) { co("Bạn muốn tìm lại") }; ms }.drop(3).sorted()
            android.util.Log.i("NNDO", "mở Thư viện 1500 ghi nhớ: p50 ${l[l.size / 2]} ms, chậm nhất ${l.last()} ms")
        } finally { runBlocking { ds.forEach { r.purge(it) } } }
    }
}
