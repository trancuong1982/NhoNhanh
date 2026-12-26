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
    /** Mở nháp và đợi đúng màn soạn. Tổng quan hiện trước một nhịp và cũng có tên nháp, nên không đợi theo tên. */
    private fun moNhap(id: String) { ui.moManThat { }   /* tháo màn trước, nếu không khung thử giữ lại Main cũ và không mở nháp mới */
        ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf<String?>("edit:$id:") }) } }; cho("Lưu nhanh"); cho("Lưu & nhắc") }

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
            s.recreate(); cho("phiếu hẹn bảo trì"); cho("Chưa lưu được"); cho("Nhắc: Ngày mai, 09:00"); chup("81-luu-loi-dung-lai")
            hongLuu(false); ui.chamKhiYen("Lưu"); ui.waitUntil(15_000) { luuRoi().size == 1 }
        }
        val f = luuRoi().single(); assertEquals("giờ nhắc đã chọn không được mất âm thầm", sangMai, gioNhac(f)); ui.waitUntil(5000) { app.remind.scheduled(f.note.id) }
    }
    @Test fun luuLoiRoiDungLaiManTrongAppVanConGioNhac() {
        val id = runBlocking { r.newDraft(body = "gia hạn tên miền") }; val lai = DungLaiThat(ui); lai.setContent { NhoTheme { Main(app, remember { mutableStateOf<String?>("edit:$id:") }) } }
        cho("Lưu & nhắc"); hongLuu(true); chonSangMai(); cho("Chưa lưu được"); lai.emulateSavedInstanceStateRestore(); cho("Lưu & nhắc")
        hongLuu(false); ui.chamKhiYen("Lưu"); cho("Đã lưu"); assertEquals(sangMai, gioNhac(runBlocking { r.dao.get(id)!! }))
    }
    /** Mạnh hơn dựng lại màn: rời hẳn màn soạn (như khi app bị tắt), không còn trạng thái nào trong bộ nhớ. */
    @Test fun luuLoiRoiMoLaiNhapVanConGioNhac() {
        val id = runBlocking { r.newDraft(body = "kiểm định xe") }; moNhap(id); hongLuu(true); chonSangMai(); cho("Chưa lưu được")
        ui.moManThat { }; app.saves.value = emptyMap(); hongLuu(false); moNhap(id); ui.chamKhiYen("Lưu"); cho("Đã lưu"); assertEquals(sangMai, gioNhac(runBlocking { r.dao.get(id)!! }))
    }

    // ---- Ca 2: nhận tệp mà không chép được ----

    @Test fun moiTepDeuHongThiKhongBaoDaLuuKhongHen() {
        ActivityScenario.launch<ShareActivity>(chia(null, mat("h1.png"), mat("h2.png"), mat("h3.png"))).use { s ->
            cho("3 tệp chưa hoàn tất"); ui.waitForIdle(); ui.chamKhiYen("Lưu"); cho("Chưa lưu: cả 3 tệp đều không chép được"); Thread.sleep(1000)
            assertTrue("không được tạo ghi nhớ rỗng", luuRoi().isEmpty()); assertEquals("nháp phải còn", 1, nhap().size); assertTrue("phải ở lại màn này", s.state.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))
            ui.chamKhiYen("Lưu & nhắc"); ui.waitForIdle(); assertFalse("biết chắc chưa lưu được thì không mời chọn giờ", co("Sáng mai 9:00")); chup("82-moi-tep-hong")
        }
    }
    @Test fun dangChepMaBamLuuVaNhacRoiMoiTepHong() {
        val van = CountDownLatch(1); r.files.free = { van.await(); 0L }
        ActivityScenario.launch<ShareActivity>(chia(null, anh("c1.png", "mot"), anh("c2.png", "hai"))).use { s ->
            try { cho("Đang chép"); chonSangMai(); Thread.sleep(1500); assertTrue("chưa biết tệp có chép được không thì chưa lưu", luuRoi().isEmpty()) } finally { van.countDown() }
            cho("Chưa lưu: cả 2 tệp"); cho("Chưa hẹn nhắc"); assertTrue(luuRoi().isEmpty()); val d = nhap().single(); assertFalse("chưa lưu thì không được hẹn", app.remind.scheduled(d.note.id)); assertTrue(s.state.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))
            // Dựng lại màn rồi chọn lại được một tệp: lưu thiếu, báo rõ, và giờ đã chọn vẫn còn.
            r.files.free = { Long.MAX_VALUE }; s.recreate(); cho("Nhắc: Ngày mai, 09:00"); cho("Chưa lưu: cả 2 tệp"); runBlocking { r.refill(r.dao.intakeOf(d.note.id)[0].id, anh("thay.png", "thay")) }; cho("1 tệp chưa hoàn tất")
            ui.chamKhiYen("Lưu"); cho("Đã lưu 1 trên 2 tệp"); assertEquals(sangMai, gioNhac(luuRoi().single())); ui.waitUntil(5000) { app.remind.scheduled(d.note.id) }
        }
    }
    @Test fun chiLuuDuocMotPhanThiBaoRo() {
        ActivityScenario.launch<ShareActivity>(chia(null, anh("con.png", "con"), mat("mat1.png"), mat("mat2.png"))).use {
            cho("2 tệp chưa hoàn tất"); chonSangMai(); cho("Mới lưu được một phần"); cho("Đã lưu 1 trên 3 tệp. Còn 2 tệp chưa chép được"); cho("vẫn được nhắc Ngày mai, 09:00"); chup("83-luu-mot-phan")
            it.recreate(); cho("Mới lưu được một phần"); ui.onNodeWithText("Đóng").performClick(); ui.waitUntil(8000) { app.saves.value.isEmpty() }
        }
        val f = luuRoi().single(); assertEquals(1, f.files.size); assertEquals(sangMai, gioNhac(f)); assertEquals("ghi nhớ phải nhớ là còn thiếu", 2, runBlocking { r.dao.intakeOf(f.note.id).count { it.state == Intake.FAILED } })
    }
    @Test fun coChuMaMoiTepHongThiNoiChiLuuPhanChu() {
        ActivityScenario.launch<ShareActivity>(chia("nội dung kèm ảnh", mat("k1.png"))).use { cho("1 tệp chưa hoàn tất"); ui.chamKhiYen("Lưu"); cho("Đã lưu phần chữ. Tệp gửi kèm chưa chép được"); ui.onNodeWithText("Đóng").performClick(); ui.waitUntil(8000) { app.saves.value.isEmpty() } }
        assertEquals("nội dung kèm ảnh", luuRoi().single().note.body)
    }
    /** Trong app, người dùng rời màn khi tệp còn đang chép: hỏng hết thì báo chưa lưu, nháp còn. */
    @Test fun roiManLucDangChepRoiHongHetThiBaoChuaLuu() {
        val van = CountDownLatch(1); r.files.free = { van.await(); 0L }; val id = runBlocking { r.newDraft() }; app.import(id, listOf(anh("r1.png", "mot"))); val mo = mutableStateOf<String?>("edit:$id:"); ui.moManThat { NhoTheme { Main(app, mo) } }
        try { cho("Đang chép"); ui.chamKhiYen("Lưu"); Thread.sleep(800); ui.runOnUiThread { mo.value = "do:home" }; cho("Bạn muốn tìm lại điều gì?") } finally { van.countDown() }
        cho("Chưa lưu: không chép được tệp nào"); assertTrue(luuRoi().isEmpty()); assertEquals(1, nhap().size); ui.onNodeWithText("Mở nháp").performClick(); cho("1 tệp chưa hoàn tất")
    }

    // ---- Giờ đã chọn nay đã qua ----

    @Test fun gioDaQuaThiHoiLaiKhongLangLeBo() {
        fun moi(b: String) = runBlocking { r.newDraft(body = b).also { val t = System.currentTimeMillis() - 60_000; r.remind(it, Plan(t, Repeat.NONE, t)) } }
        val a = moi("giờ đã qua một"); moNhap(a); ui.chamKhiYen("Lưu"); cho("Giờ nhắc đã chọn trước đó đã qua"); chup("84-gio-da-qua"); assertTrue(luuRoi().isEmpty())
        ui.onNodeWithText("Sáng mai 9:00").performClick(); xacNhan(); cho("Đã lưu, sẽ nhắc"); assertEquals(sangMai, gioNhac(runBlocking { r.dao.get(a)!! }))
        val b = moi("giờ đã qua hai"); moNhap(b); ui.chamKhiYen("Lưu"); cho("Giờ nhắc đã chọn trước đó đã qua"); ui.onNodeWithText("Lưu, không nhắc").performClick(); ui.waitUntil(8000) { luuRoi().size == 2 }; assertNull(runBlocking { r.dao.get(b)!!.reminder }); assertFalse(app.remind.scheduled(b))
    }
    /** Giữ được giờ thì cũng phải bỏ được. */
    @Test fun tatNhacSauKhiLuuLoi() {
        val id = runBlocking { r.newDraft(body = "không cần nhắc nữa") }; moNhap(id); hongLuu(true); chonSangMai(); cho("Chưa lưu được"); hongLuu(false)
        ui.onNodeWithText("Thêm thông tin").performScrollTo().performClick(); cho("Nhắc: Ngày mai, 09:00"); ui.onNodeWithText("Nhắc: Ngày mai, 09:00").performScrollTo().performClick(); cho("Tắt nhắc"); ui.onNodeWithText("Tắt nhắc").performClick(); cho("Nhắc lại")
        ui.chamKhiYen("Lưu"); ui.waitUntil(8000) { luuRoi().size == 1 }; assertNull(luuRoi().single().reminder); assertFalse(app.remind.scheduled(id))
    }
}
