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
    private fun cho(chu: String) = try { ui.waitUntil(20_000) { ui.onAllNodesWithText(chu, substring = true).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) {
        val co = ui.onAllNodes(SemanticsMatcher("có chữ") { it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Text) }).fetchSemanticsNodes().flatMap { it.config[androidx.compose.ui.semantics.SemanticsProperties.Text] }
        throw AssertionError("Error: chờ '$chu' không thấy; đang có: $co")
    }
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
            cho("Nội dung, mô tả")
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
            cho("Nội dung, mô tả")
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
            cho("Ghi chú"); ui.onNodeWithText("Ghi chú").performClick(); cho("Nội dung, mô tả")
            ui.onNodeWithText("Nội dung, mô tả hoặc link").performTextInput("đoạn đang viết dở")
            it.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        }
        assertEquals("đoạn đang viết dở", runBlocking { app.repo.dao.drafts().first().single().note.body })
    }

    @Test fun boSuaTrenGiaoDienGiuAnh() {
        val id = runBlocking {
            app.repo.newDraft().also { app.repo.attach(it, anh("goc.png", listOf("Lốp 265/60R18", "3.400.000"))).getOrThrow(); app.repo.attach(it, anh("goc2.png", listOf("Mâm 18"))).getOrThrow(); app.repo.save(it, "Bảng giá lốp", "", "Xe") }
        }
        val goc = runBlocking { app.repo.dao.get(id)!! }
        ActivityScenario.launch(MainActivity::class.java).use {
            cho("Bảng giá lốp"); ui.onNodeWithText("Bảng giá lốp").performClick(); cho("Sửa")
            ui.onNodeWithText("Sửa").performClick(); cho("Nội dung, mô tả")
            ui.onNodeWithContentDescription("Bỏ tệp goc.png").performClick()
            ui.waitUntil(5000) { ui.onAllNodesWithContentDescription("Bỏ tệp goc.png").fetchSemanticsNodes().isEmpty() }
            ui.onNodeWithContentDescription("Đóng").performClick(); cho("Giữ lại phần đang sửa?"); chup("11-hoi-bo-sua")
            ui.onNodeWithText("Bỏ").performClick(); cho("Ảnh 1 trên 2")
            ui.waitUntil(5000) { runBlocking { app.repo.dao.drafts().first().isEmpty() } }
        }
        val x = runBlocking { app.repo.dao.get(id)!! }
        assertEquals(goc.files.map { it.id }, x.files.map { it.id }); assertEquals(goc.tags, x.tags)
    }

    /** Màn hình bị dựng lại (xoay máy, đổi cấu hình) đúng lúc vừa bấm Sửa thì màn sửa vẫn phải mở. */
    @Test fun bamSuaRoiManHinhDungLaiVanMoManSua() {
        val id = runBlocking { app.repo.newDraft().also { app.repo.save(it, "Ghi nhớ cần sửa", "nội dung cũ") } }
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            cho("Ghi nhớ cần sửa"); ui.onNodeWithText("Ghi nhớ cần sửa").performClick(); cho("Sửa"); ui.waitForIdle()
            val giu = java.util.concurrent.CountDownLatch(1); val vao = java.util.concurrent.CountDownLatch(1)
            val t = kotlin.concurrent.thread { runBlocking { app.repo.freeze { vao.countDown(); giu.await(30, java.util.concurrent.TimeUnit.SECONDS) }; app.repo.thaw() } }
            vao.await()
            try { ui.onNodeWithText("Sửa").performClick(); s.recreate() } finally { giu.countDown() }
            t.join(); cho("Nội dung, mô tả")
            assertEquals("chỉ một bản đang sửa", 1, runBlocking { app.repo.dao.drafts().first() }.size)
            ui.onNodeWithContentDescription("Đóng").performClick(); cho("Sửa")
        }
        assertEquals("nội dung cũ", runBlocking { app.repo.dao.get(id)!!.note.body })
    }

    @Test fun timChuTrongAnhMoDungAnh() {
        runBlocking {
            val id = app.repo.newDraft(); app.repo.attach(id, anh("a.png", listOf("Bánh căn Phan Rang"))).getOrThrow()
            app.repo.attach(id, anh("b.png", listOf("Bảng giá", "Lốp 265/60R18", "Giá 3.400.000"))).getOrThrow(); app.repo.save(id, "", ""); app.reader.drain()
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            cho("Tìm kiếm"); ui.onNodeWithText("Tìm kiếm").performClick(); ui.onNode(hasSetTextAction()).performTextInput("265/60r18")
            cho("ảnh số 2"); chup("12-tim-trong-anh")
            ui.onNodeWithText("ảnh số 2", substring = true).performClick(); cho("2 trên 2"); Thread.sleep(1200); chup("13-mo-dung-anh")
            ui.onNodeWithContentDescription("Quay lại").performClick()
            ui.onNodeWithText("Tổng quan").performClick(); cho("Đã xem gần đây"); ui.onAllNodesWithText("Ảnh chưa đặt tên", substring = true)[0].performClick()
            cho("Gợi ý"); chup("14-goi-y"); ui.onAllNodesWithText("Nhóm: Mua sắm")[0].performClick(); cho("Mua sắm, ")
            ui.onNodeWithText("Nhắc lại").performClick(); cho("Sáng mai"); chup("15-dat-nhac")
            ui.onNodeWithText("Sáng mai 9:00").performClick(); ui.onNodeWithText("Lưu nhắc").performClick(); cho("Nhắc xem lại: Ngày mai")
            ui.onNodeWithContentDescription("Quay lại").performClick(); ui.onNodeWithText("Nhắc lại").performClick(); cho("Sắp tới"); chup("16-nhac-lai")
        }
    }

    @Test fun ghiAmTrenGiaoDien() {
        sh("pm grant ${app.packageName} android.permission.RECORD_AUDIO")
        if (android.os.Build.VERSION.SDK_INT >= 33) sh("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        ActivityScenario.launch(MainActivity::class.java).use {
            cho("Ghi âm"); ui.onNodeWithText("Ghi âm").performClick()
            ui.waitUntil(10_000) { app.rec.value.phase == RecPhase.RECORDING && app.rec.value.ms > 1500 }
            sh("screencap -p /sdcard/nnshot/17-dang-ghi-am.png")
            ui.onNodeWithText("Dừng").performClick(); cho("Nội dung, mô tả"); chup("18-ghi-am-xong")
            ui.onNodeWithText("Nội dung, mô tả hoặc link").performTextInput("Ý tưởng họp đầu năm"); ui.onNodeWithText("Lưu").performClick()
            cho("Đã lưu"); ui.onNodeWithText("Xem").performClick(); cho("chưa tự chép lời"); chup("19-chi-tiet-ghi-am")
            ui.onNodeWithContentDescription("Phát").performClick()
        }
        assertTrue(runBlocking { app.repo.dao.active().first().single() }.files.single().isAudio)
    }

    private fun mot(i: Int, cho_yen: Boolean): String {
        var kq = "?"
        ActivityScenario.launch(MainActivity::class.java).use {
            cho("Ghi âm"); ui.onNodeWithText("Ghi âm").performClick()
            ui.waitUntil(10_000) { app.rec.value.phase == RecPhase.RECORDING && app.rec.value.ms > 600 }
            ui.onNodeWithText("Dừng").performClick(); cho("Nội dung, mô tả"); Thread.sleep(700)
            ui.onNodeWithText("Nội dung, mô tả hoặc link").performTextInput("Ý tưởng $i")
            fun nut() = ui.onNodeWithText("Lưu").fetchSemanticsNode()
            if (cho_yen) { var c = nut().boundsInRoot.top; var n = 0; while (n < 5) { Thread.sleep(100); ui.waitForIdle(); val d = nut().boundsInRoot.top; if (d == c) n++ else n = 0; c = d } }
            val y1 = nut().boundsInRoot; ui.onNodeWithText("Lưu").performClick()
            val ok = runCatching { ui.waitUntil(6_000) { ui.onAllNodesWithText("Đã lưu").fetchSemanticsNodes().isNotEmpty() } }.isSuccess
            kq = if (ok) "DAT" else {
                val n = nut(); val tat = n.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled); val nhap = runBlocking { app.repo.dao.drafts().first().size }; val luu = runBlocking { app.repo.dao.active().first().size }
                ui.onNodeWithText("Lưu").performClick(); val lai = runCatching { ui.waitUntil(6_000) { ui.onAllNodesWithText("Đã lưu").fetchSemanticsNodes().isNotEmpty() } }.isSuccess
                "HONG nut_tat=$tat nhap=$nhap da_luu=$luu nut_truoc=${y1.top}..${y1.bottom} nut_sau=${n.boundsInRoot.top}..${n.boundsInRoot.bottom} bam_lai_duoc=$lai"
            }
        }
        xoaSach(); return kq
    }
    @Test fun lapGhiAm() {
        sh("pm grant ${app.packageName} android.permission.RECORD_AUDIO"); sh("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        for (i in 1..80) { val yen = i % 2 == 0; val k = runCatching { mot(i, yen) }.getOrElse { "LOI ${it.message?.take(200)}" }; android.util.Log.i("NNDO", "LAPGA ${if (yen) "yen" else "ngay"} $i $k") }
    }
}
