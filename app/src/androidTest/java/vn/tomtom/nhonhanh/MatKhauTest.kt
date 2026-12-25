package vn.tomtom.nhonhanh

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.SparseArray
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.data.Backup
import vn.tomtom.nhonhanh.ui.BackupScreen
import vn.tomtom.nhonhanh.ui.NhoTheme
import java.io.File

/** Màn hình bị dựng lại trong lúc trình chọn nơi lưu đang mở. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class MatKhauTest {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private var ma = -1
    private val so = object : ActivityResultRegistry() { override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { ma = requestCode } }
    private val chu = object : ActivityResultRegistryOwner { override val activityResultRegistry = so }
    private val f = File(File(app.cacheDir, "cam").apply { mkdirs() }, "mk-${System.nanoTime()}.nnbk").apply { writeBytes(ByteArray(0)) }
    private val u: Uri = FileProvider.getUriForFile(app, "${app.packageName}.files", f)
    private fun mo() = DungLaiThat(ui).also { app.backupJob.state.value = ""; it.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides chu) { NhoTheme { BackupScreen(app) {} } } } }
    private fun go(p: String) { ui.waitUntil(10_000) { ui.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size == 2 }; ui.onAllNodes(hasSetTextAction())[0].performTextInput(p); ui.onAllNodes(hasSetTextAction())[1].performTextInput(p) }
    private fun tra(x: Uri?) = ui.runOnUiThread { assertTrue("chưa mở trình chọn", ma >= 0); so.dispatchResult(ma, if (x == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, x?.let { Intent().setData(it) }); Unit }
    private fun cho(s: String) = ui.waitUntil(60_000) { ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty() }
    @After fun don() { app.backupJob.state.value = ""; f.delete() }

    @Test fun matMatKhauThiHoiLaiChuKhongGhiBanTran() {
        val t = mo(); ui.onNodeWithText("Sao lưu có mật khẩu").performClick(); go("matkhau2027"); ui.onNodeWithText("Tiếp tục").performClick(); ui.waitForIdle()
        t.emulateSavedInstanceStateRestore(); tra(u); cho("Nhập lại mật khẩu"); assertEquals(0L, f.length())
        t.emulateSavedInstanceStateRestore(); cho("Nhập lại mật khẩu")   // lại bị dựng lại lúc đang hỏi: vẫn hỏi, không quên nơi lưu
        go("matkhau2028"); ui.onNodeWithText("Tiếp tục").performClick(); cho("Đã sao lưu đủ"); assertTrue(Backup.encrypted(f))
        assertTrue(runCatching { app.backup.scan(f.inputStream(), null) }.exceptionOrNull() is Backup.NeedPassword); app.backup.scan(f.inputStream(), "matkhau2028".toCharArray())
    }
    @Test fun huyKhiMatMatKhauThiKhongTaoBanNao() {
        val t = mo(); ui.onNodeWithText("Sao lưu có mật khẩu").performClick(); go("matkhau2027"); ui.onNodeWithText("Tiếp tục").performClick(); ui.waitForIdle()
        t.emulateSavedInstanceStateRestore(); tra(u); cho("Nhập lại mật khẩu"); ui.onAllNodesWithText("Đóng")[0].performClick(); cho("Đã hủy sao lưu"); assertEquals(0L, f.length())
    }
    @Test fun daXacNhanKhongMatKhauThiVanGiuLuaChon() {
        val t = mo(); ui.onNodeWithText("Sao lưu không mật khẩu").performClick(); cho("Vẫn sao lưu"); ui.onNodeWithText("Vẫn sao lưu").performClick(); ui.waitForIdle()
        t.emulateSavedInstanceStateRestore(); tra(u); cho("Đã sao lưu đủ"); assertFalse(Backup.encrypted(f))
    }
    /** Từng xác nhận bản không mật khẩu rồi đổi ý: lựa chọn cũ không được dính sang lần sau. */
    @Test fun luaChonKhongMatKhauKhongDinhSangLanSau() {
        val t = mo(); ui.onNodeWithText("Sao lưu không mật khẩu").performClick(); cho("Vẫn sao lưu"); ui.onNodeWithText("Vẫn sao lưu").performClick(); ui.waitForIdle(); tra(null); ui.waitForIdle()
        ui.onNodeWithText("Sao lưu có mật khẩu").performClick(); go("matkhau2027"); ui.onNodeWithText("Tiếp tục").performClick(); ui.waitForIdle(); t.emulateSavedInstanceStateRestore(); tra(u); cho("Nhập lại mật khẩu"); assertEquals(0L, f.length())
    }
    @Test fun matKhauKhongNamTrongTrangThaiLuuKhiDangNhap() = khongLuu(false)
    @Test fun matKhauKhongNamTrongTrangThaiLuuKhiDangChonNoiLuu() = khongLuu(true)
    /** Lưu trạng thái làm màn hình thử dừng hẳn, nên mỗi bài chỉ lưu một lần ở cuối. */
    private fun khongLuu(chon: Boolean) {
        ui.moManThat { CompositionLocalProvider(LocalActivityResultRegistryOwner provides chu) { NhoTheme { BackupScreen(app) {} } } }
        fun trong(x: Any?): String = when (x) { is Bundle -> x.keySet().joinToString { @Suppress("DEPRECATION") trong(it) + "=" + trong(x.get(it)) }; is SparseArray<*> -> (0 until x.size()).joinToString { trong(x.valueAt(it)) }; is Array<*> -> x.joinToString { trong(it) }; is Iterable<*> -> x.joinToString { trong(it) }; is Map<*, *> -> x.entries.joinToString { trong(it.key) + trong(it.value) }; is CharArray -> String(x); else -> x.toString() }
        fun luu(): String { var s = ""; ui.runOnUiThread { val b = Bundle(); ins.callActivityOnSaveInstanceState(ui.activity, b); s = trong(b) }; return s }
        ui.onNodeWithText("Sao lưu có mật khẩu").performClick(); go("bimat-khong-luu"); if (chon) ui.onNodeWithText("Tiếp tục").performClick(); ui.waitForIdle(); if (chon) assertTrue(ma >= 0); val s = luu(); assertTrue(s.isNotEmpty()); assertFalse("mật khẩu nằm trong trạng thái lưu", "bimat" in s)
    }
}
