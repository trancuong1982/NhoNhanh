package vn.tomtom.nhonhanh

import android.content.Intent
import android.graphics.*
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Bấm giao diện thật như người dùng, chụp màn hình từng bước. Dữ liệu giả. */
@RunWith(AndroidJUnit4::class)
class ManHinhTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app get() = ins.targetContext.applicationContext as App
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    private fun chup(ten: String) { ui.waitForIdle(); Thread.sleep(700); sh("screencap -p /sdcard/nnshot/$ten.png") }
    private fun cho(chu: String) = ui.waitUntil(10_000) { ui.onAllNodesWithText(chu, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun anh(ten: String, dong: List<String>): android.net.Uri {
        val b = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { drawColor(Color.WHITE) }
        val p = Paint().apply { textSize = 60f; isAntiAlias = true }
        dong.forEachIndexed { i, s -> c.drawText(s, 60f, 160f + i * 110, p) }
        val f = File(File(app.cacheDir, "cam").apply { mkdirs() }, ten)
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return FileProvider.getUriForFile(app, "${app.packageName}.files", f)
    }

    @Before fun xoaSach() = runBlocking {
        sh("mkdir -p /sdcard/nnshot")
        (app.repo.dao.active().first() + app.repo.dao.drafts().first() + app.repo.dao.trash().first()).forEach { app.repo.purge(it.note.id) }
    }

    @Test fun nguoiMoiGhiRoiTimLai() {
        ActivityScenario.launch(MainActivity::class.java).use {
            cho("Lưu ghi nhớ đầu tiên"); chup("1-lan-dau-mo")
            ui.onNodeWithText("Lưu ghi nhớ đầu tiên").performClick()
            cho("Lưu nhanh")
            ui.onNodeWithText("Nội dung, mô tả hoặc link").performTextInput("Chìa khóa phụ xe – ngăn kéo tủ phòng khách")
            chup("2-dang-soan")
            ui.onNodeWithText("Lưu").performClick()
            cho("Đã lưu"); chup("3-da-luu")
            ui.onNodeWithText("Tìm kiếm").performClick()
            ui.onNode(hasSetTextAction()).performTextInput("chia khoa")
            cho("1 kết quả"); chup("4-tim-khong-dau")
            ui.onAllNodesWithText("ngăn kéo", substring = true)[0].performClick()
            cho("Chia sẻ"); chup("5-chi-tiet")
        }
        assertEquals(1, runBlocking { app.repo.dao.active().first().size })
    }

    @Test fun chiaSeNhieuAnhLuuMotBanGhi() {
        val u = arrayListOf(anh("Screenshot_1.png", listOf("Báo giá mâm", "Mâm 18: 7,0 tr")), anh("Screenshot_2.png", listOf("Lốp 265/60R18", "3,4 tr")))
        val i = Intent(app, ShareActivity::class.java).setAction(Intent.ACTION_SEND_MULTIPLE).setType("image/png").putParcelableArrayListExtra(Intent.EXTRA_STREAM, u)
        ActivityScenario.launch<ShareActivity>(i).use {
            cho("Lưu nhanh")
            ui.waitUntil(10_000) { runBlocking { app.repo.dao.drafts().first().firstOrNull()?.files?.size == 2 } }
            ui.onNodeWithText("Nội dung, mô tả hoặc link").performTextInput("Bảng giá mâm lốp Pajero")
            chup("6-chia-se-anh")
            ui.onNodeWithText("Lưu").performClick()
            ui.waitUntil(10_000) { runBlocking { app.repo.dao.active().first().size == 1 } }
        }
        val f = runBlocking { app.repo.dao.active().first().single() }
        assertEquals(2, f.files.size)
        assertTrue(f.files.all { it.isScreenshot && app.repo.files.file(it.sha256).exists() })
        ActivityScenario.launch(MainActivity::class.java).use {
            cho("Pajero"); chup("7-tong-quan")
            ui.onNodeWithText("Thư viện").performClick(); cho("Hộp đến"); chup("8-thu-vien")
            ui.onAllNodesWithText("Pajero", substring = true)[0].performClick()
            cho("Ảnh 1 trên 2"); chup("9-chi-tiet-anh")
            ui.onNodeWithContentDescription("Ảnh 1, Screenshot_1.png").performClick()
            cho("1 trên 2"); Thread.sleep(800); chup("10-xem-anh")
        }
    }

    @Test fun dongGiuaChungVanConNhap() {
        ActivityScenario.launch(MainActivity::class.java).use {
            cho("Ghi chú"); ui.onNodeWithText("Ghi chú").performClick(); cho("Lưu nhanh")
            ui.onNodeWithText("Nội dung, mô tả hoặc link").performTextInput("đoạn đang viết dở")
            it.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        }
        assertEquals("đoạn đang viết dở", runBlocking { app.repo.dao.drafts().first().single().note.draftBody })
    }
}
