package vn.tomtom.nhonhanh

import android.Manifest
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.data.*
import vn.tomtom.nhonhanh.ui.*
import java.io.File
import java.time.*
import java.util.TimeZone

/**
 * Các ca biên của RC2. Đóng van cơ sở dữ liệu (repo.seal) là cách làm chậm có kiểm soát: mọi truy vấn xếp hàng cho tới khi mở van.
 * Tệp này chạy được trên cả mã RC1 để làm bằng chứng tái hiện. Dữ liệu giả.
 */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class CaBienTest {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private val r get() = app.repo
    private val mui = TimeZone.getDefault()
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { String(it.readBytes()) }
    private fun co(s: String) = ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun cho(s: String, ms: Long = 15_000) = try { ui.waitUntil(ms) { co(s) } } catch (e: Throwable) {
        throw AssertionError("chờ '$s' không thấy; đang có: " + ui.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { it.config[androidx.compose.ui.semantics.SemanticsProperties.Text] }) }
    private fun den(gi: String, ms: Long = 15_000, f: () -> Boolean) { val t = System.currentTimeMillis(); while (!f()) { if (System.currentTimeMillis() - t > ms) fail("chờ mãi: $gi"); runCatching { ui.mainClock.advanceTimeBy(48); ui.waitForIdle() }; Thread.sleep(20) } }
    /** Đợi mà vẫn cho giao diện chạy: đồng hồ của khung thử Compose chỉ đi khi có lệnh đồng bộ. */
    private fun nghi(ms: Long) { val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < ms) { runCatching { ui.mainClock.advanceTimeBy(48); ui.waitForIdle() }; Thread.sleep(40) } }
    private suspend fun ghi(t: String, b: String = "") = r.newDraft().also { r.save(it, t, b) }
    private fun tep(ten: String, k: Int) = FileProvider.getUriForFile(app, "${app.packageName}.files", File(File(app.cacheDir, "cam").apply { mkdirs() }, ten).apply { writeBytes(ByteArray(3000) { (it * k).toByte() }) })
    @Before fun sach() = runBlocking { r.unseal(); (r.dao.active().first() + r.dao.drafts().first() + r.dao.trash().first()).forEach { r.purge(it.note.id) }; RecordService.dir(app).listFiles()?.forEach { it.delete() }; app.rec.value = Rec(); app.saves.value = emptyMap(); app.prefs.setSearches(emptyList()) }
    @After fun don() { TimeZone.setDefault(mui); r.unseal(); sach() }
    private fun dong() = assertTrue("không đóng được van", r.seal(10_000))

    // ---- 1. Lưu ----

    /** Bấm Lưu lúc cơ sở dữ liệu chậm, rồi một thông báo mở ghi nhớ khác. Lưu xong không được đóng nhầm màn mới. */
    @Test fun luuXongKhongDongNhamManMoi() {
        val khac = runBlocking { ghi("Ghi nhớ được nhắc", "nội dung nhắc") }; val nhap = runBlocking { r.newDraft() }; val mo = mutableStateOf<String?>("edit:$nhap:")
        ui.moManThat { NhoTheme { Main(app, mo) } }; cho("Nội dung, mô tả")
        ui.onNode(hasSetTextAction()).performTextInput("viết dở lúc máy chậm"); ui.waitForIdle(); dong()
        ui.onNodeWithText("Lưu").performClick(); nghi(300); ui.runOnUiThread { mo.value = "note:$khac" }; nghi(800); r.unseal()
        cho("nội dung nhắc"); nghi(2500); ui.waitForIdle()
        assertTrue("màn vừa mở từ thông báo đã bị đóng nhầm", co("nội dung nhắc")); assertEquals("viết dở lúc máy chậm", runBlocking { r.dao.get(nhap)!!.note.run { if (state == "saved") body else "chưa lưu" } })
        assertEquals("chỉ một bản", 2, runBlocking { r.dao.active().first().size })
    }
    /** Ngón tay chạm trúng nút Lưu, nút chạy lên theo bàn phím, ngón tay nhấc ra ở đúng chỗ cũ. Vẫn phải là một cú bấm. */
    @Test fun nutLuuChayTheoBanPhimVanNhanCuBam() {
        val nhap = runBlocking { r.newDraft(body = "bấm lúc bàn phím đang trồi lên") }; var cao by mutableIntStateOf(0)
        ui.moManThat { NhoTheme { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(bottom = cao.dp)) { Editor(app, nhap, onSaved = {}, onClose = {}) } } }; cho("bấm lúc bàn phím"); nghi(300)
        ui.onNodeWithText("Lưu").performTouchInput { down(center) }; nghi(60); cao = 220; nghi(120); ui.onNodeWithText("Lưu").performTouchInput { up() }; nghi(1500)
        assertEquals("cú bấm Lưu bị mất", "saved", runBlocking { r.dao.get(nhap)!!.note.state }); assertEquals(1, runBlocking { r.dao.active().first().size })
    }
    /** Đặt tay rồi trượt đi nơi khác là đổi ý: không được lưu. */
    @Test fun truotTayKhoiNutLuuThiKhongLuu() {
        val nhap = runBlocking { r.newDraft(body = "đổi ý") }; ui.moManThat { NhoTheme { Editor(app, nhap, onSaved = {}, onClose = {}) } }; cho("đổi ý"); nghi(300)
        ui.onNodeWithText("Lưu").performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, -400f)); up() }; nghi(1000); assertEquals("draft", runBlocking { r.dao.get(nhap)!!.note.state })
    }
    /** Đang lưu mà bấm Bỏ tệp: tệp phải còn, app không được dừng. */
    @Test fun dangLuuThiKhongBoTepDuoc() {
        val nhap = runBlocking { r.newDraft().also { r.attach(it, tep("tai lieu.bin", 7)).getOrThrow() } }
        ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("edit:$nhap:") }) } }; cho("tai lieu.bin"); dong()
        ui.onNodeWithText("Lưu").performClick(); nghi(200); ui.onNodeWithContentDescription("Bỏ tệp tai lieu.bin", useUnmergedTree = true).performClick(); nghi(200); r.unseal()
        den("lưu xong") { runBlocking { r.dao.get(nhap)?.note?.state == "saved" } }; nghi(1500)
        assertEquals("mất tệp vì bấm Bỏ lúc đang lưu", 1, runBlocking { r.dao.get(nhap)!!.files.size })
    }
    /** Màn hình bị ẩn lúc van đang đóng: luồng chính không được đứng chờ cơ sở dữ liệu. */
    @Test fun anAppLucVanDongKhongTreoLuongChinh() {
        val nhap = runBlocking { r.newDraft() }; ui.moManThat { NhoTheme { Editor(app, nhap, onSaved = {}, onClose = {}) } }; cho("Nội dung, mô tả"); ui.waitForIdle(); dong()
        ui.onNode(hasSetTextAction()).performTextInput("chữ gõ sát lúc khóa màn hình")
        val t = System.currentTimeMillis(); Handler(Looper.getMainLooper()).post { ui.activity.moveTaskToBack(true) }; Thread.sleep(200)
        var nhip = 0L; val h = Handler(Looper.getMainLooper()); repeat(20) { val a = System.currentTimeMillis(); val xong = java.util.concurrent.CountDownLatch(1); h.post { xong.countDown() }; xong.await(6, java.util.concurrent.TimeUnit.SECONDS); nhip = maxOf(nhip, System.currentTimeMillis() - a); Thread.sleep(50) }
        r.unseal(); android.util.Log.i("NNDO", "LUONG CHINH dung lau nhat ${nhip}ms luc van dong")
        assertTrue("luồng chính đứng $nhip ms", nhip < 2500); den("chữ vào nháp") { runBlocking { r.dao.get(nhap)!!.note.body == "chữ gõ sát lúc khóa màn hình" } }; assertTrue(t > 0)
        sh("am start -n ${app.packageName}/androidx.activity.ComponentActivity")
    }
    private fun mic() { sh("pm grant ${app.packageName} ${Manifest.permission.RECORD_AUDIO}"); if (android.os.Build.VERSION.SDK_INT >= 33) sh("pm grant ${app.packageName} ${Manifest.permission.POST_NOTIFICATIONS}") }
    private fun pha(p: RecPhase) = den("$p, đang ${app.rec.value}") { app.rec.value.phase == p }
    /** Bấm ghi mới lúc bản trước còn đang cất. Không bản nào được mất hay lẫn ID. */
    @Test fun ghiMoiLucDangCatBanTruocKhongMatBan() {
        mic(); val a = "a-${System.nanoTime()}"; val b = "b-${System.nanoTime()}"; ui.moManThat { androidx.compose.material3.Text("đang thử") }
        RecordService.send(app, RecordService.START, a); pha(RecPhase.RECORDING); nghi(1500); dong(); RecordService.send(app, RecordService.STOP); pha(RecPhase.SAVING); nghi(300)
        RecordService.send(app, RecordService.START, b); nghi(1800); val daGhiB = File(RecordService.dir(app), "$b.aac").length(); r.unseal(); nghi(4000)
        val coB = runBlocking { r.dao.session(b) != null } || File(RecordService.dir(app), "$b.aac").exists()
        android.util.Log.i("NNDO", "GHI MOI LUC DANG CAT: ban B da ghi $daGhiB byte, con: $coB")
        assertTrue("bản A phải vào ghi nhớ đúng một lần", runBlocking { r.dao.get(a)?.files?.size == 1 }); assertTrue("bản B đã ghi $daGhiB byte rồi mất", daGhiB == 0L || coB)
    }
    /** Cất hỏng vì thiếu chỗ, bấm Thử lại khi máy vẫn thiếu chỗ: tệp gốc không được bị ghi đè. */
    @Test fun thuLaiKhiVanThieuChoGiuNguyenBanGoc() {
        mic(); val a = "c-${System.nanoTime()}"; val goc = File(RecordService.dir(app), "$a.aac"); val cu = r.files.free
        ui.moManThat { NhoTheme { RecordScreen(app, a, {}, {}) } }; pha(RecPhase.RECORDING); nghi(2500)
        try {
            r.files.free = { 1000 }; ui.onNodeWithText("Dừng").performClick(); pha(RecPhase.FAILED); val ma = Book.sha(goc); cho("Thử lại"); ui.onNodeWithText("Thử lại").performClick(); nghi(3500)
            assertEquals("bản gốc bị ghi đè khi bấm Thử lại", ma, Book.sha(goc))
        } finally { r.files.free = cu; if (app.rec.value.phase == RecPhase.RECORDING) { RecordService.send(app, RecordService.STOP); nghi(2000) } }
        app.retryRaw(); den("cất được khi đã đủ chỗ") { runBlocking { r.dao.get(a)?.files?.size == 1 } }; den("tệp gốc được dọn sau khi đã nằm an toàn trong ghi nhớ") { !goc.exists() }
    }

    // ---- 3. Bộ lọc ngày ----

    @Test fun bayNgayTinhTheoNgayCuaMay() {
        for (z in listOf("Asia/Ho_Chi_Minh", "Asia/Seoul", "America/Los_Angeles")) {
            TimeZone.setDefault(TimeZone.getTimeZone(z)); val zone = ZoneId.of(z); val nay = LocalDate.now(zone)
            fun luc(d: LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
            runBlocking { mapOf("sáu ngày trước" to luc(nay.minusDays(6), 0, 1), "bảy ngày trước" to luc(nay.minusDays(7), 23, 59)).forEach { (t, l) -> val i = ghi("$t ${z.takeLast(5)}"); r.edit(i) { it.copy(createdAt = l) } } }
        }
        var z by mutableStateOf("Asia/Ho_Chi_Minh"); TimeZone.setDefault(TimeZone.getTimeZone(z))
        ui.moManThat { key(z) { NhoTheme { Find(app) {} } } }
        for (x in listOf("Asia/Ho_Chi_Minh", "Asia/Seoul", "America/Los_Angeles")) {
            TimeZone.setDefault(TimeZone.getTimeZone(x)); z = x; ui.waitForIdle()
            ui.onNode(hasSetTextAction()).performTextClearance(); ui.onNode(hasSetTextAction()).performTextInput("ngay truoc ${x.takeLast(5)}"); cho("Bộ lọc"); ui.onAllNodesWithText("Bộ lọc", substring = true)[0].performClick(); cho("Ngày lưu"); ui.onNodeWithText("7 ngày").performScrollTo().performClick(); ui.onNodeWithText("Xem kết quả").performClick()
            cho("7 ngày"); nghi(1500); cho("sáu ngày trước ${x.takeLast(5)}"); assertFalse("$x: lấy cả ghi nhớ của bảy ngày trước", co("bảy ngày trước ${x.takeLast(5)}"))
        }
    }

    // ---- 4. Kết quả của từ khóa cũ ----

    @Test fun chamKetQuaCuLucDangTimTuMoi() {
        runBlocking { ghi("Báo giá lốp xe"); ghi("Hộ chiếu của mẹ") }; val mo = ArrayList<String>()
        ui.moManThat { NhoTheme { Find(app) { mo += it } } }; ui.onNode(hasSetTextAction()).performTextInput("bao gia"); cho("1 kết quả"); dong()
        ui.onNode(hasSetTextAction()).performTextReplacement("ho chieu"); nghi(400); if (co("Báo giá lốp xe")) ui.onAllNodesWithText("Báo giá lốp xe", substring = true)[0].performClick(); nghi(300)
        val luc = mo.toList(); val nho = app.prefs.searches.value; r.unseal(); assertTrue("mở kết quả cũ $luc, ghi nhầm từ khóa $nho", luc.isEmpty() && nho.isEmpty())
        cho("Hộ chiếu của mẹ"); ui.onAllNodesWithText("Hộ chiếu của mẹ", substring = true)[0].performClick(); ui.waitForIdle(); assertEquals(1, mo.size); assertEquals(listOf("ho chieu"), app.prefs.searches.value)
    }
    @Test fun goXoaDoiLocLienTucKhongDung() {
        runBlocking { val n = r.dao.collections().first(); List(30) { ghi("Báo giá số $it") }.forEachIndexed { i, x -> r.move(listOf(x), n[i % 3].id) } }; var mo = 0
        ui.moManThat { NhoTheme { Find(app) { mo++ } } }
        repeat(25) { i -> ui.onNode(hasSetTextAction()).performTextReplacement(listOf("bao", "bao gia", "", "so 1", "khong co")[i % 5]); nghi((i % 4) * 60L); ui.onAllNodesWithText("Báo giá số", substring = true).fetchSemanticsNodes().let { if (it.isNotEmpty()) runCatching { ui.onAllNodesWithText("Báo giá số", substring = true)[0].performClick() } } }
        ui.onNode(hasSetTextAction()).performTextReplacement("so 17"); cho("1 kết quả"); assertTrue(co("Báo giá số 17"))
    }

    // ---- 5. Bản sao của ghi nhớ thiếu tệp ----

    @Test fun banSaoCuaGhiNhoThieuTepVanBaoThieu() = runBlocking {
        val g = r.newDraft(); r.receive(g, List(2) { tep("co $it.bin", it + 3) } + List(3) { android.net.Uri.parse("content://${app.packageName}.files/khong/co$it.bin") }); r.copyWaiting(); r.save(g, "Hồ sơ năm tệp", "")
        fun thieu(l: List<Intake>) = l.count { it.state == Intake.FAILED }
        assertEquals(2, r.dao.get(g)!!.files.size); assertEquals(3, thieu(r.dao.intakeOf(g)))
        val s = r.duplicate(g)!!; assertEquals(2, r.dao.get(s)!!.files.size); assertEquals("bản sao không báo còn thiếu tệp", 3, thieu(r.dao.intakeOf(s))); assertEquals(5, r.dao.intakeOf(s).size)
        val truoc = r.dao.intakeOf(g); r.giveUp(s); assertEquals("bỏ phần thiếu ở bản sao mà đổi bản gốc", truoc, r.dao.intakeOf(g)); r.purge(s)
        assertEquals(truoc, r.dao.intakeOf(g)); assertEquals(2, r.dao.get(g)!!.files.size); r.dao.get(g)!!.files.forEach { assertTrue(r.files.file(it.sha256).exists()); assertEquals(it.sha256, Book.sha(r.files.file(it.sha256))) }
    }

    // ---- Chỉ có từ RC2 ----

    @Test fun bamDoiChiMotLanLuuVaChupNoiDungLucBam() {
        val nhap = runBlocking { r.newDraft() }; dong(); assertTrue(app.save(nhap, "", "nội dung lúc bấm", "")); repeat(5) { assertFalse("bấm đôi tạo lần lưu thứ hai", app.save(nhap, "", "nội dung khác", "")) }
        assertEquals(SaveState.SAVING, app.saves.value[nhap]!!.state); r.unseal(); den("lưu xong") { app.saves.value[nhap]!!.state == SaveState.DONE }
        val o = app.saves.value[nhap]!!; assertTrue(app.take(o)); assertFalse("kết quả chỉ được nhận một lần", app.take(o)); assertEquals("nội dung lúc bấm", runBlocking { r.dao.active().first().single() }.note.body)
    }
    @Test fun luuHongGiuNoiDungVaThuLaiDuoc() {
        val nhap = runBlocking { r.newDraft() }; ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("edit:$nhap:") }) } }; cho("Nội dung, mô tả"); ui.onNode(hasSetTextAction()).performTextInput("không được mất"); ui.waitForIdle()
        // Giả một lần lưu hỏng, đúng như khi máy hết chỗ.
        app.saves.value = mapOf(nhap to SaveOp(-1, nhap, "", "không được mất", "", false, SaveState.FAILED)); cho("Chưa lưu được"); ui.onNode(hasSetTextAction()).assertTextContains("không được mất"); ui.onNodeWithText("Lưu").performClick(); cho("Đã lưu")
        assertEquals("không được mất", runBlocking { r.dao.active().first().single() }.note.body)
    }
    @Test fun trangThaiDangLuuHienRoVaRoiManDuoc() {
        val nhap = runBlocking { r.newDraft() }; ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("edit:$nhap:") }) } }; cho("Nội dung, mô tả"); ui.onNode(hasSetTextAction()).performTextInput("lưu khi máy chậm"); ui.waitForIdle(); dong()
        ui.onNodeWithText("Lưu").performClick(); cho("Đang lưu…"); ui.onNodeWithText("Đang lưu…").assertIsNotEnabled(); cho("Máy đang ghi chậm"); ui.onNodeWithContentDescription("Đóng").performClick(); ui.waitForIdle(); assertFalse(co("Đang lưu…")); r.unseal()
        cho("Đã lưu ghi nhớ đang viết"); den("lưu xong") { runBlocking { r.dao.active().first().size == 1 } }; assertTrue("đang ở Tổng quan thì vẫn ở Tổng quan", co("Bạn muốn tìm lại điều gì?")); assertEquals(1, runBlocking { r.dao.active().first().size })
    }
    @Test fun nutDungCuaPhienCuKhongDungPhienMoi() {
        mic(); val a = "p1-${System.nanoTime()}"; val b = "p2-${System.nanoTime()}"; ui.moManThat { androidx.compose.material3.Text("đang thử") }
        RecordService.send(app, RecordService.START, a); pha(RecPhase.RECORDING); val nm = app.getSystemService(android.app.NotificationManager::class.java); den("thông báo") { nm.activeNotifications.any { it.id == 2 } }; val nutCu = nm.activeNotifications.first { it.id == 2 }.notification.actions[0].actionIntent
        nghi(1200); RecordService.send(app, RecordService.STOP, a); pha(RecPhase.DONE); RecordService.send(app, RecordService.START, b); den("phiên mới") { app.rec.value.run { phase == RecPhase.RECORDING && noteId == b } }
        nutCu.send(); nghi(1000); assertEquals(RecPhase.RECORDING, app.rec.value.phase); RecordService.send(app, RecordService.STOP, b); pha(RecPhase.DONE)
        runBlocking { listOf(a, b).forEach { i -> val f = r.dao.get(i)!!.files.single(); assertEquals(f.sha256, Book.sha(r.files.file(f.sha256))) }; assertNotEquals(r.dao.get(a)!!.files[0].sha256, r.dao.get(b)!!.files[0].sha256) }
    }
    @Test fun nutThemTepDeTimTuNutGhiNho() {
        ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf(null) }) } }; listOf("Chụp ảnh", "Chọn ảnh", "Ghi chú", "Ghi âm").forEach { cho(it) }; ui.onNodeWithText("Ghi nhớ").performClick(); cho("Nội dung, mô tả"); ui.onNodeWithText("Thêm tệp").assertIsDisplayed().assertHasClickAction()
    }
    @Test fun saoGhiNhoThieuTepHoiTruoc() {
        val g = runBlocking { r.newDraft().also { r.receive(it, listOf(tep("co.bin", 3), android.net.Uri.parse("content://${app.packageName}.files/khong/co.bin"))); r.copyWaiting(); r.save(it, "Hồ sơ hai tệp", "") } }
        ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("note:$g") }) } }; cho("Đã lưu 1/2 tệp"); ui.onNodeWithContentDescription("Tùy chọn khác").performClick(); ui.onNodeWithText("Tạo bản sao").performClick(); cho("Bản sao cũng sẽ thiếu 1 tệp"); ui.onNodeWithText("Không").performClick(); ui.waitForIdle(); assertEquals(1, runBlocking { r.dao.active().first().size })
        ui.onNodeWithContentDescription("Tùy chọn khác").performClick(); ui.onNodeWithText("Tạo bản sao").performClick(); cho("Vẫn tạo bản sao"); ui.onNodeWithText("Vẫn tạo bản sao").performClick(); cho("(bản sao)"); cho("Đã lưu 1/2 tệp")
    }
    /** Đúng lệnh TalkBack gửi khi chạm hai lần: ACTION_CLICK lên nút đang có tiêu điểm. Chữ 200% nên thanh bốn mục dùng bố cục xuống dòng. */
    @Test fun bonMucBamDuocBangTroNangKhiChuLon() {
        ui.moManThat { DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) { NhoTheme { Main(app, remember { mutableStateOf(null) }) } } }; cho("Bạn muốn tìm lại")
        // Tiêu đề màn có thể trùng tên với mục, nên chỉ lấy ô nằm thấp nhất.
        fun het(n: android.view.accessibility.AccessibilityNodeInfo?, t: String): List<android.view.accessibility.AccessibilityNodeInfo> = if (n == null) emptyList() else (0 until n.childCount).flatMap { het(n.getChild(it), t) } + (if (n.text?.toString() == t || n.contentDescription?.toString() == t) listOf(n) else emptyList())
        fun nut(n: android.view.accessibility.AccessibilityNodeInfo?, t: String) = het(n, t).maxByOrNull { x -> android.graphics.Rect().also { x.getBoundsInScreen(it) }.bottom }
        for ((t, dau) in listOf("Thư viện" to "Mọi loại", "Nhắc lại" to "Chưa có", "Tìm kiếm" to "Bộ lọc", "Tổng quan" to "Bạn muốn tìm lại")) {
            var n: android.view.accessibility.AccessibilityNodeInfo? = null; den("nút $t") { n = nut(ins.uiAutomation.tren(), t); n != null }
            while (n != null && !n!!.isClickable && !n!!.isSelected) n = n!!.parent
            assertNotNull("$t không bấm được bằng trợ năng", n); assertTrue("$t: lệnh bấm bị từ chối", n!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)); if (t != "Nhắc lại") cho(dau) else nghi(800)
            den("$t được báo là đang chọn") { var m = nut(ins.uiAutomation.tren(), t); while (m != null && !m.isSelected) m = m.parent; m != null }
        }
    }
    /** Phím Quay lại đến muộn hoặc chạm nhầm ra ngoài không được làm mất kết quả khôi phục. */
    @Test fun ketQuaKhoiPhucChiDongBangNutDong() {
        app.swapNews.value = "Đã khôi phục: 4 ghi nhớ."; ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf(null) }); SwapNews(app) } }; cho("Dữ liệu của app")
        try { sh("input keyevent 4"); sh("input keyevent 4"); nghi(800); assertTrue("bấm Quay lại làm mất kết quả", co("Đã khôi phục: 4 ghi nhớ.")); ui.onNodeWithText("Đóng").performClick(); nghi(300); assertNull(app.swapNews.value) } finally { app.swapNews.value = null }
    }

    /** App bị tắt đúng lúc đang đọc chữ, không còn tệp nào khác chờ đọc. Mở lại thì phải đọc tiếp, không đứng mãi ở "Đang đọc". */
    @Test fun batTatGiuaLucDocChuThiMoLaiDocTiep() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App; val r = app.repo; val k = System.nanoTime()
        val f = java.io.File(java.io.File(app.cacheDir, "cam").apply { mkdirs() }, "do$k.pdf")
        android.graphics.pdf.PdfDocument().run {
            repeat(4) { i -> val p = startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(600, 300, i + 1).create())
                val b = android.graphics.Bitmap.createBitmap(1200, 600, android.graphics.Bitmap.Config.ARGB_8888)   // trang scan: chữ nằm trong ảnh
                android.graphics.Canvas(b).apply { drawColor(-1); drawText("SERIAL ${i + 1}${i + 1}0${i + 1}${i + 1}", 60f, 300f, android.graphics.Paint().apply { textSize = 130f }) }
                p.canvas.drawBitmap(b, null, android.graphics.Rect(0, 0, 600, 300), null); finishPage(p) }
            f.outputStream().use { writeTo(it) }; close()
        }
        val id = r.newDraft(); r.attach(id, androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.files", f)).getOrThrow(); r.save(id, "", "đọc dở $k")
        suspend fun xong() = withTimeoutOrNull(60_000) { while (r.dao.get(id)!!.files.single().textState != TextState.DONE) delay(100); true } ?: false
        app.read(); assertTrue(xong()); val a = r.dao.get(id)!!.files.single()
        // Đúng những gì còn trong sổ khi tiến trình chết lúc đọc trang 2: trang 1 xong, trang 2 đang đọc, hai trang sau chờ.
        r.dao.running(a.id)
        for (p in 1..3) r.dao.put(r.dao.piece(a.id, p)!!.copy(machineText = null, state = if (p == 1) PageState.READING else PageState.WAITING, tries = if (p == 1) 1 else 0))
        assertNull("không còn tệp nào khác chờ đọc", r.dao.nextPending())
        app.read(); assertTrue("đứng mãi ở Đang đọc", xong())
        assertEquals(List(4) { PageState.DONE }, r.dao.pagesOf(a.id).sortedBy { it.page }.map { it.state })
        r.purge(id)
    }
}
