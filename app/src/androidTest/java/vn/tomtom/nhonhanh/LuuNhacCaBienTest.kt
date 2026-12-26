package vn.tomtom.nhonhanh

import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.graphics.*
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.core.*
import vn.tomtom.nhonhanh.data.*
import vn.tomtom.nhonhanh.ui.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CountDownLatch

/**
 * Hai ca biên của Lưu & nhắc: lưu lỗi rồi màn hình bị dựng lại, và nhận tệp mà không chép được.
 * Lỗi lưu là lỗi thật của SQLite: cơ sở dữ liệu từ chối đúng lệnh chuyển nháp thành ghi nhớ. Dữ liệu giả.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LuuNhacCaBienTest {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private val r get() = app.repo
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    private fun chup(ten: String) { ui.waitForIdle(); Thread.sleep(500); sh("screencap -p /sdcard/nnshot/$ten.png") }
    private fun co(s: String) = ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun cho(s: String, ms: Long = 15_000) = try { ui.waitUntil(ms) { co(s) } } catch (e: Throwable) {
        throw AssertionError("chờ '$s' không thấy; đang có: " + ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }) }
    private fun anh(ten: String, s: String): Uri = FileProvider.getUriForFile(app, "${app.packageName}.files", File(File(app.cacheDir, "cam").apply { mkdirs() }, ten).apply {
        writeBytes(ByteArrayOutputStream().also { o -> Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(Color.WHITE); drawText(s, 40f, 120f, Paint().apply { textSize = 40f; isAntiAlias = true }) } }.compress(Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()) })
    /** Tệp mà app gửi không còn cho đọc. */
    private fun mat(ten: String): Uri = anh(ten, ten).also { File(File(app.cacheDir, "cam"), ten).delete() }
    private fun chia(chu: String?, vararg u: Uri) = Intent(app, ShareActivity::class.java).apply {
        if (u.isEmpty()) setAction(Intent.ACTION_SEND).setType("text/plain") else setAction(Intent.ACTION_SEND_MULTIPLE).setType("image/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(u.toList()))
        if (chu != null) putExtra(Intent.EXTRA_TEXT, chu)
    }
    private fun sql(s: String) = SQLiteDatabase.openDatabase(app.getDatabasePath("nhonhanh.db").path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING).use { it.execSQL(s) }
    private fun hongLuu(hong: Boolean) = if (hong) sql("CREATE TRIGGER thu_hong BEFORE UPDATE ON note WHEN NEW.state='saved' BEGIN SELECT RAISE(ABORT,'thu luu loi'); END") else sql("DROP TRIGGER IF EXISTS thu_hong")
    private fun chonSangMai() { ui.chamKhiYen("Lưu & nhắc"); cho("Sáng mai 9:00"); ui.onNodeWithText("Sáng mai 9:00").performClick(); xacNhan() }
    private fun xacNhan() = ui.onNode(hasText("Lưu & nhắc") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
    private val sangMai get() = LocalDate.now().plusDays(1).atTime(9, 0)
    private fun gioNhac(f: Full) = f.reminder?.at?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() }
    private fun luuRoi() = runBlocking { r.dao.active().first() }
    private fun nhap() = runBlocking { r.dao.drafts().first() }
    private fun man(route: String?) = ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf(route) }) } }

    @Before fun sach() = runBlocking {
        hongLuu(false); app.saves.value = emptyMap()
        (r.dao.active().first() + r.dao.drafts().first() + r.dao.trash().first() + r.dao.archived().first()).forEach { r.purge(it.note.id) }; sh("mkdir -p /sdcard/nnshot"); Unit
    }
    @After fun don() { r.files.free = { app.filesDir.usableSpace }; sach() }

    // ---- Ca 1: lưu lỗi, Android dựng lại màn hình, rồi mới bấm Lưu lại ----

    @Test fun luuLoiRoiDungLaiManChiaSeVanConGioNhac() {
        ActivityScenario.launch<ShareActivity>(chia("phiếu hẹn bảo trì")).use { s ->
            cho("phiếu hẹn bảo trì"); hongLuu(true); chonSangMai(); cho("Chưa lưu được")
            assertTrue(luuRoi().isEmpty()); assertFalse("chưa lưu thì chưa hẹn", app.remind.scheduled(nhap().single().note.id))
            s.recreate(); cho("phiếu hẹn bảo trì"); chup("8c-luu-loi-dung-lai")
            hongLuu(false); ui.chamKhiYen("Lưu"); ui.waitUntil(15_000) { luuRoi().size == 1 }
        }
        val f = luuRoi().single(); assertEquals("giờ nhắc đã chọn không được mất âm thầm", sangMai, gioNhac(f)); ui.waitUntil(5000) { app.remind.scheduled(f.note.id) }
    }
    @Test fun luuLoiRoiDungLaiManTrongAppVanConGioNhac() {
        val id = runBlocking { r.newDraft(body = "gia hạn tên miền") }; val lai = DungLaiThat(ui); lai.setContent { NhoTheme { Main(app, remember { mutableStateOf<String?>("edit:$id:") }) } }
        cho("gia hạn tên miền"); hongLuu(true); chonSangMai(); cho("Chưa lưu được"); lai.emulateSavedInstanceStateRestore(); cho("gia hạn tên miền")
        hongLuu(false); ui.chamKhiYen("Lưu"); cho("Đã lưu"); assertEquals(sangMai, gioNhac(runBlocking { r.dao.get(id)!! }))
    }
    /** Mạnh hơn dựng lại màn: rời hẳn màn soạn (như khi app bị tắt), không còn trạng thái nào trong bộ nhớ. */
    @Test fun luuLoiRoiMoLaiNhapVanConGioNhac() {
        val id = runBlocking { r.newDraft(body = "kiểm định xe") }; man("edit:$id:"); cho("kiểm định xe"); hongLuu(true); chonSangMai(); cho("Chưa lưu được")
        ui.moManThat { }; app.saves.value = emptyMap(); hongLuu(false); man("edit:$id:"); cho("kiểm định xe"); ui.chamKhiYen("Lưu"); cho("Đã lưu"); assertEquals(sangMai, gioNhac(runBlocking { r.dao.get(id)!! }))
    }

    // ---- Ca 2: nhận tệp mà không chép được ----

    @Test fun moiTepDeuHongThiKhongBaoDaLuuKhongHen() {
        ActivityScenario.launch<ShareActivity>(chia(null, mat("h1.png"), mat("h2.png"), mat("h3.png"))).use { s ->
            cho("3 tệp chưa hoàn tất"); ui.waitForIdle(); ui.chamKhiYen("Lưu"); Thread.sleep(2500)
            assertTrue("không được tạo ghi nhớ rỗng", luuRoi().isEmpty()); assertEquals("nháp phải còn", 1, nhap().size); assertTrue("phải ở lại màn này", s.state.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))
        }
    }
    @Test fun dangChepMaBamLuuVaNhacRoiMoiTepHong() {
        val van = CountDownLatch(1); r.files.free = { van.await(); 0L }
        ActivityScenario.launch<ShareActivity>(chia(null, anh("c1.png", "mot"), anh("c2.png", "hai"))).use { s ->
            try { cho("Đang chép"); chonSangMai(); Thread.sleep(1500); assertTrue("chưa biết tệp có chép được không thì chưa lưu", luuRoi().isEmpty()) } finally { van.countDown() }
            Thread.sleep(3000); assertTrue(luuRoi().isEmpty()); val d = nhap().single(); assertFalse("chưa lưu thì không được hẹn", app.remind.scheduled(d.note.id)); assertTrue(s.state.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))
        }
    }
    @Test fun chiLuuDuocMotPhanThiBaoRo() {
        ActivityScenario.launch<ShareActivity>(chia(null, anh("con.png", "con"), mat("mat1.png"), mat("mat2.png"))).use {
            cho("2 tệp chưa hoàn tất"); chonSangMai(); cho("Mới lưu được một phần")
        }
    }
}
