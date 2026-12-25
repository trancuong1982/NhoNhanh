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
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
    /**
     * Các phép dò chữ đã chạy trên luồng chính (xem cuối tệp), nhưng vài lệnh bên trong khung thử vẫn đọc cây giao diện từ luồng của bài thử và lâu lâu đụng lúc luồng chính đang vẽ.
     * Khung thử báo đúng lỗi này, trên đúng luồng Instr, thì chạy lại bài một lần từ đầu và ghi vào nhật ký. App không bao giờ vẽ trên luồng Instr. Mọi lỗi khác vẫn là hỏng.
     */
    private fun chayBai(base: Statement, d: Description) = try { base.evaluate() } catch (e: IllegalArgumentException) {
        val m = e.message.orEmpty(); if ("Detected multithreaded access to SnapshotStateObserver" !in m || "name=Instr" !in m) throw e
        android.util.Log.i("NNDO", "KHUNG THU tự đụng luồng, chạy lại một lần: ${d.methodName}"); don(); base.evaluate()
    }
    override fun apply(base: Statement, d: Description) = object : Statement() {
        // withFactory trả lại đúng bộ của khung thử khi xong, vì khung thử kiểm lại điều đó lúc dọn.
        override fun evaluate() = WindowRecomposerPolicy.withFactory({ v -> WindowRecomposerFactory.LifecycleAware.createRecomposer(v).also { dang += it } }) {
            ui().registerIdlingResource(yen)
            // Đồng hồ giả của khung thử, khi được tua, tự đo bố cục ngay trên luồng của bài thử trong lúc luồng chính đang vẽ. Màn hình ở đây chạy theo nhịp thật nên không cần nó.
            ui().mainClock.autoAdvance = false
            try { chayBai(base, d) } finally { don(); ui().unregisterIdlingResource(yen) }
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
/** Như trên, cho nút nằm trong phần cuộn: cuộn tới, đợi bàn phím và vùng cuộn đứng yên, rồi mới chạm. */
fun ComposeTestRule.cuonRoiCham(chu: String) {
    // Bàn phím trồi lên sau lần cuộn đầu có thể che mất nút; khi đó khung thử chạm vào tọa độ 0 (đo được trong ChamGoiYTest). Đợi yên, cuộn lại, rồi chạm.
    onNodeWithText(chu).performScrollTo(); Thread.sleep(700); onNodeWithText(chu).performScrollTo(); chamKhiYen(chu)
}

/**
 * Cùng tên với hàm tìm của khung thử nên mọi bài thử tự dùng bản này. Bản gốc so khớp trên luồng của bài thử; việc đó phải tính lại cây giao diện,
 * đụng với luồng chính đang vẽ thì báo lỗi đa luồng. Ở đây từng nút được so trên luồng chính.
 */
private fun ComposeTestRule.trenLuongChinh(m: SemanticsMatcher) = SemanticsMatcher(m.description) { n -> runOnUiThread { m.matches(n) } }
fun ComposeTestRule.onNodeWithText(text: String, substring: Boolean = false, ignoreCase: Boolean = false, useUnmergedTree: Boolean = false) = onNode(trenLuongChinh(hasText(text, substring, ignoreCase)), useUnmergedTree)
fun ComposeTestRule.onAllNodesWithText(text: String, substring: Boolean = false, ignoreCase: Boolean = false, useUnmergedTree: Boolean = false) = onAllNodes(trenLuongChinh(hasText(text, substring, ignoreCase)), useUnmergedTree)
fun ComposeTestRule.onNodeWithContentDescription(label: String, substring: Boolean = false, ignoreCase: Boolean = false, useUnmergedTree: Boolean = false) = onNode(trenLuongChinh(hasContentDescription(label, substring, ignoreCase)), useUnmergedTree)
fun ComposeTestRule.onAllNodesWithContentDescription(label: String, substring: Boolean = false, ignoreCase: Boolean = false, useUnmergedTree: Boolean = false) = onAllNodes(trenLuongChinh(hasContentDescription(label, substring, ignoreCase)), useUnmergedTree)
