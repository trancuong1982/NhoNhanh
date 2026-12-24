package vn.tomtom.nhonhanh

import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.data.Book
import java.io.File

/** Ghi âm thật rồi lưu trên app thật, trong lúc cơ sở dữ liệu bị làm chậm và người dùng làm đủ thứ chen ngang. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LuuGhiAmTest {
    @get:Rule(order = 0) val ui = createEmptyComposeRule()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { String(it.readBytes()) }
    private fun co(s: String) = runCatching { ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun den(gi: String, f: () -> Boolean) { val t = System.currentTimeMillis(); while (!f()) { if (System.currentTimeMillis() - t > 20_000) fail("chờ mãi: $gi; phiên ${app.rec.value}; lưu ${app.saves.value}"); runCatching { ui.mainClock.advanceTimeBy(48); ui.waitForIdle() }; Thread.sleep(40) } }
    private fun y(u: String) = Intent(Intent.ACTION_VIEW, Uri.parse(u), app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    @Before fun sach() { app.repo.unseal(); runBlocking { (app.repo.dao.active().first() + app.repo.dao.drafts().first()).forEach { app.repo.purge(it.note.id) } }; app.rec.value = Rec(); app.saves.value = emptyMap() }
    @After fun don() { app.repo.unseal(); sh("settings put system font_scale 1.0"); sh("input keyevent 224"); sh("wm dismiss-keyguard"); sach() }

    @Test fun chenNgangLucLuuBanGhiAm() {
        listOf("RECORD_AUDIO", "POST_NOTIFICATIONS").forEach { sh("pm grant ${app.packageName} android.permission.$it") }
        val khac = runBlocking { app.repo.newDraft().also { app.repo.save(it, "", "ghi nhớ của thông báo") } }
        val chen = linkedMapOf<String, () -> Unit>("không chen" to {}, "khóa màn hình" to { sh("input keyevent 223"); Thread.sleep(800); sh("input keyevent 224"); sh("wm dismiss-keyguard"); Thread.sleep(500) },
            "thông báo mở ghi nhớ khác" to { app.startActivity(y("nhonhanh://nhac/$khac")) }, "widget mở Tìm kiếm" to { app.startActivity(y("nhonhanh://lam/find")) }, "đổi cỡ chữ, màn bị dựng lại" to { sh("settings put system font_scale 1.15") }, "bấm Lưu liên tiếp" to { })
        for ((ten, viec) in chen) ActivityScenario.launch(MainActivity::class.java).use {
            den("$ten: Tổng quan") { co("Ghi âm") }; ui.onAllNodesWithText("Ghi âm")[0].performClick(); den("$ten: đang ghi") { app.rec.value.phase == RecPhase.RECORDING && app.rec.value.ms > 1200 }
            val id = app.rec.value.noteId!!; ui.onNodeWithText("Dừng").performClick(); den("$ten: màn soạn") { co("Nội dung, mô tả") }; ui.onNodeWithText("Nội dung, mô tả hoặc link").performTextInput("bản ghi $ten"); ui.waitForIdle()
            // Khung thử tính tọa độ trước rồi mới chạm, nên phải đợi bàn phím trồi lên xong như mắt người thấy nút đứng yên. Ca bấm lúc nút đang chạy có bài thử riêng trong CaBienTest.
            fun y() = ui.onNodeWithText("Lưu").fetchSemanticsNode().boundsInRoot.top
            val dau = y(); var truoc = -1f; var yen = 0; while (yen < 8) { Thread.sleep(60); ui.waitForIdle(); val m = y(); if (m == truoc) yen++ else yen = 0; truoc = m }; android.util.Log.i("NNDO", "NUT LUU chay tu $dau toi $truoc sau khi go chu ($ten)")
            assertTrue(app.repo.seal(10_000)); val nut = ui.onNodeWithText("Lưu"); nut.performClick(); if (ten.startsWith("bấm Lưu")) repeat(4) { runCatching { ui.onNodeWithText("Đang lưu…").performClick() } }
            den("$ten: việc lưu đã nhận") { app.saves.value[id]?.state == SaveState.SAVING }; viec(); Thread.sleep(1200); app.repo.unseal()
            den("$ten: đã lưu") { runBlocking { app.repo.dao.get(id)?.note?.state == "saved" } }; den("$ten: có nơi nhận kết quả") { app.saves.value.isEmpty() }; Thread.sleep(700); ui.waitForIdle()
            if (ten.startsWith("thông báo")) assertTrue("$ten: màn vừa mở bị đóng nhầm", co("ghi nhớ của thông báo") && co("Nhắc lại")); if (ten.startsWith("widget")) assertTrue("$ten: không còn ở Tìm kiếm", co("Gõ từ còn nhớ"))
            val f = runBlocking { app.repo.dao.get(id)!! }; assertEquals("bản ghi $ten", f.note.body); assertEquals(1, f.files.size); assertEquals("$ten: sai mã băm", f.files[0].sha256, Book.sha(app.repo.files.file(f.files[0].sha256)))
            assertNotNull(runBlocking { app.repo.dao.session(id) }); assertFalse(File(RecordService.dir(app), "$id.aac").exists()); assertEquals("$ten: lưu nhiều lần", 1, runBlocking { app.repo.dao.active().first().count { x -> x.note.body == "bản ghi $ten" } })
            android.util.Log.i("NNDO", "LUU GHI AM, $ten: dat"); sh("settings put system font_scale 1.0"); Thread.sleep(500)
        }
    }
}
