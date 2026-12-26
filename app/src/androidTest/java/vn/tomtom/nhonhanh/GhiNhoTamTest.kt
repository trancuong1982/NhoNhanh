package vn.tomtom.nhonhanh

import android.app.NotificationManager
import android.database.sqlite.SQLiteDatabase
import android.graphics.*
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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

/** Ghi nhớ tạm: giữ đến khi người dùng xác nhận hoàn thành, rồi vào Thùng rác và hoàn tác được. Dữ liệu giả. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class GhiNhoTamTest {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private val r get() = app.repo
    private val tb = app.getSystemService(NotificationManager::class.java)
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    private fun chup(ten: String) { ui.waitForIdle(); Thread.sleep(500); sh("screencap -p /sdcard/nnshot/$ten.png") }
    private fun co(s: String) = ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun cho(s: String, ms: Long = 15_000) = try { ui.waitUntil(ms) { co(s) } } catch (e: Throwable) {
        throw AssertionError("chờ '$s' không thấy; đang có: " + ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }) }
    private fun het(s: String, ms: Long = 8000) = try { ui.waitUntil(ms) { !co(s) } } catch (e: Throwable) { throw AssertionError("'$s' vẫn còn trên màn") }
    private fun doi(ms: Long = 8000, f: suspend () -> Boolean) { val t = System.currentTimeMillis(); while (!runBlocking { f() }) { if (System.currentTimeMillis() - t > ms) throw AssertionError("đợi quá lâu"); Thread.sleep(60) } }
    private fun anh(ten: String, s: String): Uri = FileProvider.getUriForFile(app, "${app.packageName}.files", File(File(app.cacheDir, "cam").apply { mkdirs() }, ten).apply {
        writeBytes(ByteArrayOutputStream().also { o -> Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(Color.WHITE); drawText(s, 40f, 120f, Paint().apply { textSize = 40f; isAntiAlias = true }) } }.compress(Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()) })
    private suspend fun ghi(b: String, temp: Boolean = true, p: Plan? = null) = r.newDraft().also { r.save(it, "", b, plan = p, temp = temp) }
    private suspend fun f(id: String) = r.dao.get(id)!!
    private suspend fun trongRac(id: String) = f(id).note.deletedAt != null
    private fun treo(id: String, so: Int = 1) = tb.activeNotifications.firstOrNull { it.tag == id && it.id == so }?.notification
    private fun nut(id: String, so: Int = 1) = treo(id, so)?.actions?.map { "${it.title}" }.orEmpty()
    private fun bam(id: String, nut: String, so: Int = 1) = treo(id, so)!!.actions.first { "${it.title}" == nut }.actionIntent.send()
    private fun man(route: String?) { ui.moManThat { }; ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf(route) }) } } }
    private val sangMai get() = LocalDate.now().plusDays(1).atTime(9, 0)
    private fun gio(x: Full) = x.reminder?.at?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() }
    private fun sql(s: String) = SQLiteDatabase.openDatabase(app.getDatabasePath("nhonhanh.db").path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING).use { it.execSQL(s) }
    private val H = 3_600_000L
    private fun khoa(on: Boolean) = ins.runOnMainSync { app.lock.set(on) }

    @Before fun sach() = runBlocking {
        sql("DROP TRIGGER IF EXISTS thu_hong"); app.saves.value = emptyMap(); khoa(false); tb.cancelAll()
        (r.dao.active().first() + r.dao.drafts().first() + r.dao.trash().first() + r.dao.archived().first()).forEach { r.purge(it.note.id) }
        if (android.os.Build.VERSION.SDK_INT >= 33) ins.uiAutomation.grantRuntimePermission(app.packageName, android.Manifest.permission.POST_NOTIFICATIONS); sh("mkdir -p /sdcard/nnshot"); Unit
    }
    @After fun don() { sach() }

    // ---- Nghiệm thu 1, 2, 3: nhắc xong không tự mất, hoàn thành thì hết nhắc ----

    @Test fun lauDaiNhacXongVanConTamCungVanCon() = runBlocking {
        val now = System.currentTimeMillis(); val p = Plan(now + 60_000, Repeat.NONE, now + 60_000)
        val dai = ghi("hợp đồng thuê nhà", false, p); val tam = ghi("gọi thợ sửa máy lạnh", true, p)
        listOf(dai, tam).forEach { app.remind.sync(it, now + 61_000) }; doi { treo(dai) != null && treo(tam) != null }
        assertEquals(listOf("Đã xem", "Nhắc sau 1 giờ"), nut(dai)); assertEquals(listOf("Hoàn thành", "Đã xem", "Nhắc sau 1 giờ"), nut(tam))
        // Mở ghi nhớ, bấm Đã xem, rồi gạt thông báo: đều không phải hoàn thành.
        r.dao.viewed(tam, now); bam(tam, "Đã xem"); bam(dai, "Đã xem"); doi { f(tam).reminder?.due == false && f(dai).reminder?.due == false }
        app.remind.syncAll(); assertFalse(trongRac(tam)); assertFalse(trongRac(dai)); assertFalse(app.remind.scheduled(tam)); assertEquals("hết lượt nhắc thì vẫn được đếm là chưa xong", 1, r.dao.openTemps().first())
    }
    @Test fun nhacLapHoanThanhTuThongBaoThiHetNhac() = runBlocking {
        val now = System.currentTimeMillis(); val a = ghi("uống thuốc cho mèo", true, Plan(now + 60_000, Repeat.DAY, now + 60_000)); val b = ghi("ghi nhớ khác", true, Plan(now + 5 * H, Repeat.DAY, now + 5 * H))
        app.remind.sync(a, now + 61_000); doi { "Hoàn thành" in nut(a) }; assertTrue(app.remind.scheduled(a)); bam(a, "Hoàn thành"); doi { trongRac(a) && treo(a, 2) != null }
        assertNull(f(a).reminder); assertFalse(app.remind.scheduled(a)); assertNull(treo(a)); app.remind.sync(a, now + 40 * 24 * H); app.remind.syncAll(); assertNull("hoàn thành rồi thì không còn thông báo", treo(a))
        assertFalse(trongRac(b)); assertTrue("không đụng lịch của ghi nhớ khác", app.remind.scheduled(b))
        bam(a, "Hoàn tác", 2); doi { !trongRac(a) }; assertEquals(Repeat.DAY, f(a).reminder!!.plan.repeat); doi { app.remind.scheduled(a) }; assertTrue(f(a).note.temp)
    }
    @Test fun thongBaoCuVaBamDonKhongLamSai() = runBlocking {
        val now = System.currentTimeMillis(); val a = ghi("nộp tiền điện", true, Plan(now + 60_000, Repeat.DAY, now + 60_000)); app.remind.sync(a, now + 61_000); doi { "Hoàn thành" in nut(a) }
        val cu = treo(a)!!.actions.first { "${it.title}" == "Hoàn thành" }.actionIntent; app.remind.seen(a); app.remind.sync(a, now + 60_000 + 24 * H + 1000); doi { f(a).reminder!!.due }
        cu.send(); delay(1200); assertFalse("nút của lần nhắc cũ không được hoàn thành kỳ mới", trongRac(a))
        val l = (1..8).map { async(Dispatchers.IO) { r.finish(a) } }.awaitAll(); assertEquals("bấm dồn chỉ tính một lần", 1, l.count { it != null }); val x = l.first { it != null }!!
        val u = (1..5).map { async(Dispatchers.IO) { r.unfinish(x) } }.awaitAll(); assertEquals(1, u.count { it != null }); assertFalse(trongRac(a))
        val y = r.finish(a)!!; assertNull("hoàn tác của lần trước không gỡ lần sau", r.unfinish(x)); assertTrue(trongRac(a)); r.purge(a); assertNull(r.unfinish(y)); assertNull(r.dao.get(a))
        val dai = ghi("lâu dài", false); assertNull("ghi nhớ lâu dài không có hoàn thành", r.finish(dai)); assertFalse(trongRac(dai))
    }
    /** Báo thức tới đúng lúc người dùng bấm hoàn thành: không được dựng lại lịch vừa dừng. */
    @Test fun baoThucChenNgangKhongDungLaiLich() = runBlocking {
        repeat(20) { i -> val now = System.currentTimeMillis(); val a = ghi("chen $i", true, Plan(now + 60_000, Repeat.DAY, now + 60_000))
            listOf(async(Dispatchers.IO) { app.remind.sync(a, now + 61_000) }, async(Dispatchers.IO) { r.finish(a) }).awaitAll(); app.remind.sync(a)
            assertTrue(trongRac(a)); assertNull("lượt $i", f(a).reminder); assertFalse(app.remind.scheduled(a)); doi { treo(a) == null } }
    }
    @Test fun batKhoaAppThiThongBaoKhongCoNutHoanThanh() = runBlocking {
        val now = System.currentTimeMillis(); val a = ghi("việc riêng", true, Plan(now + 60_000, Repeat.NONE, now + 60_000)); app.remind.sync(a, now + 61_000); doi { "Hoàn thành" in nut(a) }
        val cu = treo(a)!!.actions.first { "${it.title}" == "Hoàn thành" }.actionIntent; khoa(true); doi { treo(a) != null && "Hoàn thành" !in nut(a) }; cu.send(); delay(1000); assertFalse("đang khóa thì nút cũ cũng không làm gì", trongRac(a))
    }

    // ---- 4, 5, 6, 7: hoàn thành, hoàn tác, giữ lại, đổi qua lại ----

    @Test fun hoanThanhRoiHoanTacDuNguyen() = runBlocking {
        val now = System.currentTimeMillis(); val id = r.newDraft(); r.attach(id, anh("t1.png", "PHIEU HEN 5521")).getOrThrow(); val ten = r.dao.addedDossier(); r.link(ten, listOf(id)); val p = Plan(now + 5 * H, Repeat.NONE, now + 5 * H)
        r.save(id, "Lấy kính", "ở tiệm đầu phố", "Kính", plan = p, temp = true); val truoc = f(id); val chung = r.newDraft(); r.attach(chung, anh("t1.png", "PHIEU HEN 5521")).getOrThrow(); r.save(chung, "Ảnh dùng chung", "")
        assertEquals(1, r.search("lay kinh").total); val x = r.finish(id)!!
        assertEquals("rời tìm kiếm", 0, r.search("lay kinh").total); assertTrue(r.dao.active().first().none { it.note.id == id }); assertTrue(r.dao.widgetDue(now + 9 * 24 * H, 50).none { it.note.id == id }); assertTrue(r.dao.widgetRecent(50).none { it.note.id == id })
        assertTrue(r.dao.trash().first().any { it.note.id == id }); assertTrue("không xóa tệp", r.files.file(truoc.files[0].sha256).exists()); assertFalse(app.remind.scheduled(id)); assertEquals(1, f(chung).files.size)
        assertEquals(false, r.unfinish(x)); val sau = f(id); assertEquals(truoc.note, sau.note); assertEquals(truoc.files.map { it.sha256 }, sau.files.map { it.sha256 }); assertEquals(truoc.tags, sau.tags); assertEquals(truoc.reminder, sau.reminder); assertEquals(listOf(ten), r.dao.dossiersOf(id)); assertTrue(app.remind.scheduled(id)); assertEquals(1, r.search("lay kinh").total)
        r.removeDossier(ten); Unit
    }
    private suspend fun NoteDao.addedDossier() = r.addDossier("Hồ sơ thử")
    @Test fun hoanTacKhiGioDaQuaThiHoiLaiLapThiDiTiep() = runBlocking {
        val now = System.currentTimeMillis(); suspend fun thu(p: Plan) = ghi("x ${p.repeat}").let { a -> r.edit(a) { it.copy(deletedAt = 777) }; a to r.unfinish(Finished(a, 777, p)) }
        val (a, hoi) = thu(Plan(now - 5000, Repeat.NONE, now - 5000)); assertEquals("giờ đã qua phải hỏi lại", true, hoi); assertNull(f(a).reminder); assertFalse(trongRac(a)); assertNull("không báo ngay lập tức", treo(a))
        val (b, tiep) = thu(Plan(now - 5000, Repeat.DAY, now - 5000)); assertEquals(false, tiep); assertTrue(f(b).reminder!!.at!! > now); assertFalse(f(b).reminder!!.due); assertTrue(app.remind.scheduled(b))
        val (c, han) = thu(Plan(now - 5000, Repeat.NONE, null, due = true, dueAt = now - 5000)); assertEquals("đang đến hạn thì trở lại đúng là đang đến hạn", false, han); assertTrue(f(c).reminder!!.due)
    }
    @Test fun khoiPhucTuThungRacKhongTuNhacLai() = runBlocking {
        val now = System.currentTimeMillis(); val p = Plan(now + 5 * H, Repeat.WEEK, now + 5 * H); val a = ghi("tạm", true, p); r.finish(a); r.recover(a); assertFalse(trongRac(a)); assertNull(f(a).reminder); assertFalse(app.remind.scheduled(a)); assertTrue(f(a).note.temp)
        r.remind(a, p); assertTrue("đặt nhắc lại được", app.remind.scheduled(a)); r.trash(listOf(a)); assertFalse(app.remind.scheduled(a)); r.recover(a); assertFalse(app.remind.scheduled(a))
    }
    @Test fun giuGhiNhoVaDoiQuaLaiKhongMatGi() = runBlocking {
        val now = System.currentTimeMillis(); val id = r.newDraft(); r.attach(id, anh("t2.png", "GIU LAI 9912")).getOrThrow(); r.save(id, "Vé gửi xe", "tầng hầm B2", "Xe", plan = Plan(now + 5 * H, Repeat.DAY, now + 5 * H), temp = true); doi(60_000) { !r.dao.hasUnread() }; val goc = f(id)   // máy đọc chữ xong rồi mới so từng chi tiết
        repeat(3) { r.mode(id, false); assertFalse(f(id).note.temp); r.mode(id, true); assertTrue(f(id).note.temp) }; assertEquals(goc, f(id)); assertTrue(app.remind.scheduled(id))
        val lui = r.keep(id)!!; val s = f(id); assertFalse(s.note.temp); assertNull(s.reminder); assertFalse(app.remind.scheduled(id)); assertFalse(trongRac(id)); assertEquals(goc.files, s.files); assertEquals(goc.note.body, s.note.body); assertNull("giữ rồi thì nút Hoàn thành hết tác dụng", r.finish(id))
        assertFalse(lui()); assertEquals(goc, f(id)); assertTrue(app.remind.scheduled(id))
        // Đang sửa dở mà đổi chế độ ở ngoài: lưu nháp không được đảo ngược.
        val n = r.startEdit(id)!!; assertTrue(f(n).note.temp); r.keep(id); assertFalse(r.changed(n)); r.save(n, "Vé gửi xe", "tầng hầm B3"); assertFalse(f(id).note.temp); assertEquals("tầng hầm B3", f(id).note.body)
        val m = r.startEdit(id)!!; r.mode(m, true); assertTrue("chỉ đổi chế độ cũng là có sửa", r.changed(m)); assertFalse("bản gốc chỉ đổi khi bấm Lưu", f(id).note.temp); r.discard(m); assertFalse(f(id).note.temp)
        val c = r.duplicate(id)!!; assertFalse(f(c).note.temp)
        assertEquals(setOf(id, c), r.search("", Filter(temp = false)).hits.map { it.full.note.id }.toSet()); r.mode(id, true); assertEquals(listOf(id), r.search("", Filter(temp = true)).hits.map { it.full.note.id }); assertEquals(1, r.search("gui xe", Filter(temp = true)).total)
    }

    // ---- 10: nâng cấp, sao lưu ----

    @Test fun soCuNangCapLaLuuLauDaiSaoLuuGiuCheDo() = runBlocking {
        val d = File(app.cacheDir, "thu-tam").apply { deleteRecursively(); mkdirs() }; fun cho(t: String) = File(d, t).let { Place(File(it, "db/nhonhanh.db").apply { parentFile!!.mkdirs() }, File(it, "blob"), File(it, "restore"), File(it, "rec")) }
        val p = cho("a"); val now = System.currentTimeMillis()
        Db.open(app, p.db.path).let { b -> val x = Repo(b, FileStore(app, p.blobs.parentFile!!)); val i = x.newDraft(); x.attach(i, anh("s.png", "SO CU")).getOrThrow(); x.save(i, "Sổ rc3", "có nhắc", plan = Plan(now + 5 * H, Repeat.MONTH, now + 5 * H)); x.newDraft(body = "nháp cũ"); b.openHelper.writableDatabase.run { boCot(this, "temp"); version = 8 }; b.close() }
        val f8 = File(d, "cu.nnbk"); Db.open(app, p.db.path).let { b -> val x = Repo(b, FileStore(app, p.blobs.parentFile!!)); val l = x.dao.active().first() + x.dao.drafts().first(); assertEquals(2, l.size); assertTrue("dữ liệu cũ đều là lưu lâu dài", l.none { it.note.temp }); assertEquals(Repeat.MONTH, l.first { it.note.title == "Sổ rc3" }.reminder!!.plan.repeat)
            x.mode(l.first { it.note.title == "Sổ rc3" }.note.id, true); f8.outputStream().use { Backup(app, p).export(x, it, "matkhau2027".toCharArray()) }; b.close() }
        val q = cho("b"); val bk = Backup(app, q); val m = f8.inputStream().use { bk.prepare(it, "matkhau2027".toCharArray()) }; assertEquals(9, m.schema); bk.commit(m); assertNull(bk.swap.resume())
        Db.open(app, q.db.path).let { b -> val x = Repo(b, FileStore(app, q.blobs.parentFile!!)); val s = x.dao.active().first().single(); assertTrue("bản sao lưu giữ chế độ tạm", s.note.temp); assertNotNull(s.reminder); assertTrue(x.files.file(s.files[0].sha256).exists()); assertFalse(x.dao.drafts().first().single().note.temp); b.close() }
        d.deleteRecursively(); Unit
    }
    // ---- Màn hình ----

    private fun moNhap(id: String) { man("edit:$id:"); cho("Lưu nhanh"); cho("Lưu & nhắc") }
    private fun xacNhan() = ui.onNode(hasText("Lưu & nhắc") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()

    @Test fun luuTamHoanThanhHoanTacTrenMan() {
        val dai = runBlocking { r.newDraft(body = "mặc định lâu dài") }; moNhap(dai); ui.chamKhiYen("Lưu & nhắc"); cho("Lưu lâu dài"); cho("Nhắc xong vẫn giữ ghi nhớ."); cho("Hoàn thành thì chuyển vào Thùng rác."); chup("85-chon-che-do")
        ui.onNodeWithText("Sáng mai 9:00").performClick(); xacNhan(); cho("Đã lưu, sẽ nhắc"); runBlocking { assertFalse("không chọn gì thì là lâu dài", f(dai).note.temp); assertEquals(sangMai, gio(f(dai))) }
        val id = runBlocking { r.newDraft(body = "Lấy đồ ở tiệm giặt") }; moNhap(id); ui.chamKhiYen("Lưu & nhắc"); cho("Sáng mai 9:00"); ui.onNodeWithText("Sáng mai 9:00").performClick(); ui.onNodeWithText("Lưu tạm đến khi hoàn thành").performScrollTo().performClick(); xacNhan(); cho("Đã lưu, sẽ nhắc")
        runBlocking { assertTrue(f(id).note.temp); assertEquals(sangMai, gio(f(id))) }
        man("note:$id"); cho("Đã hoàn thành"); cho("lưu tạm"); chup("86-chi-tiet-tam"); ui.onNodeWithText("Đã hoàn thành").performClick(); cho("Đã hoàn thành và chuyển vào Thùng rác"); runBlocking { assertTrue(trongRac(id)); assertFalse(trongRac(dai)) }; chup("87-da-hoan-thanh")
        ui.onNodeWithText("Hoàn tác").performClick(); doi { !trongRac(id) && f(id).reminder != null }; runBlocking { assertEquals(sangMai, gio(f(id))) }
        man("note:$dai"); cho("lưu lâu dài"); assertFalse(co("Đã hoàn thành"))
    }
    @Test fun manNhacLaiPhanBietDaXemVaDaHoanThanh() {
        val now = System.currentTimeMillis(); val (a, b, c) = runBlocking { listOf(ghi("Gọi bảo hành tủ lạnh"), ghi("Ký giấy ở trường", false), ghi("Mua pin đồng hồ")).also { (a, b, _) -> listOf(a, b).forEach { r.saveFired(it, Plan(now - 1000, Repeat.NONE, null, due = true, dueAt = now - 1000)) } } }
        man("do:home"); cho("ghi nhớ tạm cần hoàn thành"); man("do:due"); cho("Đến hạn"); cho("Cần hoàn thành"); cho("Chưa đặt nhắc"); chup("88-nhac-lai-tam")
        assertEquals("chỉ hai ghi nhớ tạm có nút này", 2, ui.onAllNodesWithText("Đã hoàn thành").fetchSemanticsNodes().size)
        // Đã xem ghi nhớ tạm: chỉ hết đến hạn, chuyển sang Cần hoàn thành.
        ui.onAllNodesWithText("Đã xem")[if (runBlocking { r.dao.active().first().filter { it.reminder != null }.sortedBy { it.reminder!!.dueAt }.first().note.id } == a) 0 else 1].performScrollTo().performClick(); cho("Đã nhắc xong, chưa hoàn thành"); runBlocking { assertFalse(trongRac(a)); assertTrue(f(b).reminder!!.due) }
        ui.onAllNodesWithText(KEEP)[0].performScrollTo().performClick(); cho("Đã chuyển sang lưu lâu dài và tắt nhắc"); doi { listOf(a, c).count { !f(it).note.temp } == 1 }; runBlocking { listOf(a, b, c).forEach { assertFalse(trongRac(it)) } }
        ui.onNodeWithText("Đã hoàn thành").performScrollTo().performClick(); doi { listOf(a, c).count { trongRac(it) } == 1 }; het("Cần hoàn thành")
    }
    @Test fun doiCheDoKhiSuaVaLocTrongThuVien() {
        val id = runBlocking { ghi("Chỗ gửi xe tầng 3", false) }; runBlocking { ghi("Sổ hộ khẩu", false) }; man("lib"); man("change:$id"); cho("Sửa ghi nhớ"); if (!co("Lưu lâu dài")) { ui.onNodeWithText("Thêm thông tin").performScrollTo().performClick(); cho("Lưu lâu dài") }
        ui.onNodeWithText("Lưu lâu dài").performScrollTo().performClick(); cho("Chế độ lưu"); ui.onNodeWithText("Lưu tạm đến khi hoàn thành").performClick(); ui.onNodeWithText("Xong").performClick(); cho("Lưu tạm"); chup("89-them-thong-tin-tam"); ui.chamKhiYen("Lưu"); doi { f(id).note.temp }
        runBlocking { r.mode(id, true) }; man("do:pin"); ui.waitForIdle(); man("lib:*"); cho("Chế độ lưu ▾"); cho("Sổ hộ khẩu"); cho("Tạm"); chup("90-thu-vien-tam")
        ui.onNodeWithText("Chế độ lưu ▾").performScrollTo().performClick(); ui.waitForIdle(); ui.onNode(hasText("Tạm") and hasClickAction() and hasAnyAncestor(isPopup())).performClick(); het("Sổ hộ khẩu"); cho("Chỗ gửi xe tầng 3"); ui.onNodeWithContentDescription("Bỏ lọc").performClick(); cho("Sổ hộ khẩu")
    }
    @Test fun luuLoiRoiMoLaiNhapConCheDoVaGio() {
        val id = runBlocking { r.newDraft(body = "Trả sách thư viện") }; moNhap(id); sql("CREATE TRIGGER thu_hong BEFORE UPDATE ON note WHEN NEW.state='saved' BEGIN SELECT RAISE(ABORT,'thu luu loi'); END")
        ui.chamKhiYen("Lưu & nhắc"); cho("Sáng mai 9:00"); ui.onNodeWithText("Sáng mai 9:00").performClick(); ui.onNodeWithText("Lưu tạm đến khi hoàn thành").performScrollTo().performClick(); xacNhan(); cho("Chưa lưu được"); assertFalse(app.remind.scheduled(id))
        ui.moManThat { }; app.saves.value = emptyMap(); sql("DROP TRIGGER thu_hong"); moNhap(id); cho("Nhắc: Ngày mai, 09:00"); cho("Lưu tạm đến khi hoàn thành"); ui.chamKhiYen("Lưu"); cho("Đã lưu"); runBlocking { assertTrue(f(id).note.temp); assertEquals(sangMai, gio(f(id))) }; doi { app.remind.scheduled(id) }
    }
    @Test fun hoanTacGioDaQuaMoSanHopChonGio() {
        val id = runBlocking { ghi("Đón em lúc bốn giờ", true, (System.currentTimeMillis() + 6000).let { Plan(it, Repeat.NONE, it) }) }; man("do:due"); cho("Sắp tới"); ui.onNodeWithContentDescription("Tùy chọn nhắc của Đón em lúc bốn giờ").performClick(); cho("Đã hoàn thành"); ui.onNodeWithText("Đã hoàn thành").performClick(); cho("chuyển vào Thùng rác")
        Thread.sleep(6500); ui.onNodeWithText("Hoàn tác").performClick(); cho("Chọn lúc cần xem lại"); cho("Sáng mai 9:00"); runBlocking { assertFalse(trongRac(id)); assertNull(f(id).reminder) }; assertNull(treo(id))
        ui.onNodeWithText("Sáng mai 9:00").performClick(); ui.onNodeWithText("Lưu nhắc").performClick(); doi { f(id).reminder != null }; runBlocking { assertTrue(f(id).note.temp); assertEquals(sangMai, gio(f(id))) }
    }
    /** Chữ 200% trên màn hẹp: hai lựa chọn và các nút vẫn đủ chữ, bấm được. */
    @Test fun chuLonManHep() {
        val now = System.currentTimeMillis(); val id = runBlocking { ghi("Gia hạn thẻ xe buýt").also { r.saveFired(it, Plan(now - 1000, Repeat.NONE, null, due = true, dueAt = now - 1000)) } }
        fun hep(toi: Boolean, noi: @Composable () -> Unit) { ui.moManThat { }; ui.moManThat { DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 760.dp)) then DeviceConfigurationOverride.FontScale(2f) then DeviceConfigurationOverride.DarkMode(toi)) { NhoTheme(noi) } } }
        hep(false) { Main(app, remember { mutableStateOf<String?>("do:due") }) }; cho("Đã hoàn thành"); chup("91-nhac-lai-200")
        hep(true) { Main(app, remember { mutableStateOf<String?>("note:$id") }) }; cho("Đã hoàn thành"); ui.onNodeWithText(KEEP).performScrollTo().assertIsDisplayed(); chup("92-chi-tiet-200")
        hep(false) { PlanDialog(app, runBlocking { f(id) }, save = { _, _ -> }) {} }; cho("Lưu tạm đến khi hoàn thành"); ui.onNodeWithText("Lưu lâu dài").performScrollTo(); ui.onNodeWithText("Lưu tạm đến khi hoàn thành").performScrollTo().assertIsDisplayed(); chup("93-chon-che-do-200")
    }

    // ---- Màn Tìm kiếm đang mở thì ghi nhớ đổi trạng thái từ thông báo ----

    private fun denHan(b: String, p: Repeat = Repeat.NONE) = runBlocking { val now = System.currentTimeMillis(); ghi(b, true, Plan(now + 60_000, p, now + 60_000)).also { a -> app.remind.sync(a, now + 61_000); doi { "Hoàn thành" in nut(a) } } }
    private fun tim(q: String?) { man("do:find"); cho("Bộ lọc"); if (q != null) ui.onNode(hasSetTextAction()).performTextInput(q) }
    private fun loc(che: String) { ui.onNode(hasText("Bộ lọc", substring = true) and hasClickAction()).performClick(); cho("Xem kết quả"); ui.onNodeWithText(che).performScrollTo().performClick(); ui.onNodeWithText("Xem kết quả").performClick(); het("Xem kết quả") }
    @Test fun dangTimMaHoanThanhTuThongBaoThiKetQuaTheoKip() {
        val a = denHan("Kiểm quỳnh lấy áo mưa"); runBlocking { ghi("Kiểm quỳnh sổ đỏ", false) }
        tim("quỳnh"); cho("2 kết quả"); cho("lấy áo mưa"); bam(a, "Hoàn thành"); doi { trongRac(a) && treo(a, 2) != null }
        het("lấy áo mưa"); cho("1 kết quả"); cho("sổ đỏ"); chup("94-tim-sau-hoan-thanh")
        bam(a, "Hoàn tác", 2); doi { !trongRac(a) }; cho("lấy áo mưa"); cho("2 kết quả"); ui.onNodeWithText("lấy áo mưa", substring = true).performClick(); cho("Đã hoàn thành"); cho("lưu tạm")
    }
    @Test fun dangLocTamLauDaiMaHoanThanhTuThongBao() {
        val a = denHan("Lọc quỳnh trả áo", Repeat.DAY); runBlocking { ghi("Lọc quỳnh hộ khẩu", false) }
        // Không gõ từ khóa, chỉ lọc: danh sách cũng phải theo kịp.
        tim(null); loc("Tạm"); cho("1 kết quả"); cho("trả áo"); assertFalse(co("hộ khẩu")); bam(a, "Hoàn thành"); doi { trongRac(a) && treo(a, 2) != null }; het("trả áo"); cho("Không có kết quả"); chup("95-loc-tam-sau-hoan-thanh")
        bam(a, "Hoàn tác", 2); cho("trả áo"); cho("1 kết quả")
        val b = denHan("Lọc quỳnh gửi thư"); cho("2 kết quả"); tim("quỳnh"); loc("Lâu dài"); cho("1 kết quả"); cho("hộ khẩu"); assertFalse(co("gửi thư")); bam(b, "Hoàn thành"); doi { trongRac(b) && treo(b, 2) != null }; Thread.sleep(800); assertTrue(co("1 kết quả")); assertTrue(co("hộ khẩu"))
        bam(b, "Hoàn tác", 2); doi { !trongRac(b) }; Thread.sleep(800); assertTrue(co("1 kết quả")); assertFalse("hoàn tác không đưa ghi nhớ tạm vào bộ lọc Lâu dài", co("gửi thư"))
        // Đổi chế độ ở nơi khác: hai bộ lọc đổi theo.
        runBlocking { r.mode(b, false) }; cho("2 kết quả"); cho("gửi thư")
    }
    /** Đúng khoảnh khắc danh sách chưa kịp đổi: sửa sổ từ một kết nối khác nên màn không được báo. Chạm vào cũng không được mở ghi nhớ trong Thùng rác. */
    @Test fun chamKetQuaCuKhongMoGhiNhoTrongThungRac() {
        val a = runBlocking { ghi("Chạm quỳnh lấy bánh") }; tim("quỳnh"); cho("1 kết quả"); sql("UPDATE note SET deletedAt=5 WHERE id='$a'"); assertTrue(co("lấy bánh"))
        ui.onNodeWithText("lấy bánh", substring = true).performClick(); cho("Không có kết quả"); assertFalse(co("Khôi phục")); assertFalse(co("lấy bánh"))
    }
}
