package vn.tomtom.nhonhanh

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.WindowRecomposerFactory
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.test.IdlingResource
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Cho bài thử dùng chính bộ dựng hình của app thật: mọi việc của giao diện chạy trên luồng chính, theo nhịp màn hình.
 * Khung thử Compose 1.7 thay nó bằng một bộ dựng hình giả, trong đó việc nền chạy tiếp ngay trên luồng nền. Giao diện bị nhiều luồng cùng đụng vào,
 * nên lâu lâu báo lỗi đa luồng hoặc bỏ sót thay đổi, là những lỗi không thể có trong app thật.
 */
@OptIn(InternalComposeUiApi::class)
class DungHinhThat(private val ui: () -> ComposeTestRule) : TestRule {
    private val dang = CopyOnWriteArrayList<Recomposer>()
    // Lệnh đồng bộ của khung thử vẫn đợi được: còn việc vẽ thì chưa coi là yên.
    // Hiệu ứng lặp hoặc màn đang bị ẩn có thể còn việc mãi, nên chỉ đợi tối đa nửa giây.
    private var ban = 0L
    private val yen = object : IdlingResource { override val isIdleNow: Boolean get() {
        if (dang.none { it.currentState.value > Recomposer.State.Inactive && it.hasPendingWork }) { ban = 0; return true }
        val t = android.os.SystemClock.uptimeMillis(); if (ban == 0L) ban = t; return t - ban > 500
    } }
    /** Bộ dựng hình giả vẫn chạy ngầm. Lúc dọn, khung thử chạy nốt khung hình còn chờ ngay trên luồng thử; nên gỡ hết màn hình và rút khung chờ trên luồng chính trước. */
    private fun don() {
        val ins = InstrumentationRegistry.getInstrumentation(); ins.waitForIdleSync()
        (ui() as? AndroidComposeTestRule<*, *>)?.let { r -> runCatching { r.runOnUiThread { r.activity.setContentView(android.view.View(r.activity)) } } }
        ins.waitForIdleSync(); runCatching { ui().mainClock.advanceTimeBy(200) }
    }
    override fun apply(base: Statement, d: Description) = object : Statement() {
        // withFactory trả lại đúng bộ của khung thử khi xong, vì khung thử kiểm lại điều đó lúc dọn.
        override fun evaluate() = WindowRecomposerPolicy.withFactory({ v -> WindowRecomposerFactory.LifecycleAware.createRecomposer(v).also { dang += it } }) {
            ui().registerIdlingResource(yen)
            // Đồng hồ giả của khung thử, khi được tua, tự đo bố cục ngay trên luồng của bài thử trong lúc luồng chính đang vẽ. Màn hình ở đây chạy theo nhịp thật nên không cần nó.
            ui().mainClock.autoAdvance = false
            try { base.evaluate() } finally { don(); ui().unregisterIdlingResource(yen) }
        }
    }
}

/** setContent của khung thử luôn ép dùng bộ dựng hình giả của nó. Hàm này đặt giao diện đúng như MainActivity làm. */
fun <A : ComponentActivity> AndroidComposeTestRule<*, A>.moManThat(content: @Composable () -> Unit) { runOnUiThread { activity.setContent(content = content) }; waitForIdle() }

/** Nhấn giữ bằng thời gian thật. */
fun SemanticsNodeInteraction.nhanGiu(ui: ComposeTestRule) { performTouchInput { down(center) }; Thread.sleep(900); ui.waitForIdle(); performTouchInput { up() } }

/**
 * Giống StateRestorationTester của khung thử (lưu trạng thái, tháo hẳn màn hình, dựng lại từ trạng thái đã lưu) nhưng chạy trên bộ dựng hình thật.
 * Bản gốc luôn gọi setContent của khung thử, tức là vẫn dùng bộ dựng hình giả và đồng hồ giả.
 */
class DungLaiThat<A : ComponentActivity>(private val ui: AndroidComposeTestRule<*, A>) {
    private class So(private val goc: SaveableStateRegistry) : SaveableStateRegistry {
        var hien by mutableStateOf(true)
        var nay: SaveableStateRegistry = goc
        fun moi(m: Map<String, List<Any?>>) { nay = SaveableStateRegistry(m) { goc.canBeSaved(it) } }
        override fun consumeRestored(key: String) = nay.consumeRestored(key)
        override fun registerProvider(key: String, valueProvider: () -> Any?) = nay.registerProvider(key, valueProvider)
        override fun canBeSaved(value: Any) = goc.canBeSaved(value)
        override fun performSave() = nay.performSave()
    }
    private var so: So? = null
    fun setContent(noi: @Composable () -> Unit) = ui.moManThat {
        val goc = requireNotNull(LocalSaveableStateRegistry.current); val s = remember { So(goc).also { so = it } }
        CompositionLocalProvider(LocalSaveableStateRegistry provides s) { if (s.hien) noi() }
    }
    fun emulateSavedInstanceStateRestore() {
        val s = requireNotNull(so) { "chưa mở màn" }; var m: Map<String, List<Any?>> = emptyMap()
        ui.runOnUiThread { m = s.performSave(); s.hien = false }; ui.waitForIdle(); InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        ui.runOnUiThread { s.moi(m); s.hien = true }; ui.waitForIdle()
    }
}

/**
 * Chạm một nút khi nó đã đứng yên. Bàn phím mở ra đẩy nút lên hơn 600 điểm ảnh; khung thử tính tọa độ trước rồi mới gửi chạm, nên có lúc chạm vào chỗ cũ của nút.
 * Đo trong ChamLuuTest: mọi cú chạm hụt đều nằm ngoài nút, không có cú nào trúng nút mà app bỏ qua.
 */
fun ComposeTestRule.chamKhiYen(chu: String) {
    fun dinh() = onNodeWithText(chu).fetchSemanticsNode().boundsInRoot.top
    var truoc = Float.NaN; var tu = 0L; val het = android.os.SystemClock.uptimeMillis() + 10_000
    while (true) {
        val y = dinh(); val t = android.os.SystemClock.uptimeMillis(); if (y != truoc) { truoc = y; tu = t }
        if (t - tu >= 600 || t > het) break
        Thread.sleep(30)
    }
    onNodeWithText(chu).performClick()
}
