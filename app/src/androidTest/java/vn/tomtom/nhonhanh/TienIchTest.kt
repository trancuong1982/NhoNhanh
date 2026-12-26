package vn.tomtom.nhonhanh

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.*
import androidx.compose.ui.graphics.toPixelMap
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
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
import java.io.File

/** Sáu tiện ích nhỏ và bốn màn dùng nhiều nhất. Dữ liệu giả. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class TienIchTest {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private val r get() = app.repo
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    private fun chup(ten: String) { ui.waitForIdle(); Thread.sleep(600); sh("screencap -p /sdcard/nnshot/$ten.png") }
    private fun cho(s: String) = try { ui.waitUntil(15_000) { ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) {
        throw AssertionError("chờ '$s' không thấy; đang có: " + ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }) }
    private fun tep(ten: String, b: ByteArray): Uri = FileProvider.getUriForFile(app, "${app.packageName}.files", File(File(app.cacheDir, "cam").apply { mkdirs() }, ten).apply { writeBytes(b) })
    private fun anh(i: Int) = java.io.ByteArrayOutputStream().also { o -> Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(Color.rgb(i * 37 % 256, 120, 200)); drawText("anh $i", 40f, 100f, Paint().apply { textSize = 60f }) } }.compress(Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()
    private fun pdf(n: Int) = java.io.ByteArrayOutputStream().also { o -> PdfDocument().apply { repeat(n) { i -> val p = startPage(PdfDocument.PageInfo.Builder(300, 400, i + 1).create()); p.canvas.drawText("trang so ${i + 1}", 40f, 80f, Paint().apply { textSize = 24f }); finishPage(p) }; writeTo(o); close() } }.toByteArray()
    private suspend fun ghi(t: String, b: String = "", tags: String? = null) = r.newDraft().also { r.save(it, t, b, tags) }
    private fun nut(t: String) = ui.onAllNodesWithText(t)[0]

    @Before fun sach() = runBlocking { (r.dao.active().first() + r.dao.drafts().first() + r.dao.trash().first() + r.dao.archived().first()).forEach { r.purge(it.note.id) }; app.prefs.run { setPins(null); setQuick(Prefs.QUICK); setKeepSearch(true); setSearches(emptyList()); setShowSeen(true) }; sh("mkdir -p /sdcard/nnshot"); Unit }
    @After fun don() { sach() }

    @Test fun banSaoDocLapVaDungChungTep() = runBlocking {
        val a = r.newDraft(); r.attach(a, tep("goc.png", anh(1))).getOrThrow(); r.save(a, "Hồ sơ mẫu", "☐ việc một\n☑ việc hai", "Mẫu"); r.edit(a) { it.copy(pinned = true) }
        val t = r.dao.get(a)!!.files[0]; r.machineText(t.id, 0, "ocr", "chữ trong ảnh gốc", null); r.textDone(t.id, TextState.DONE)
        val b = r.duplicate(a)!!; val x = r.dao.get(b)!!
        assertEquals("Hồ sơ mẫu (bản sao)", x.note.title); assertFalse(x.note.pinned); assertEquals(listOf("Mẫu"), x.tags.map { it.name }); assertEquals(t.sha256, x.files[0].sha256); assertNotEquals(t.id, x.files[0].id)
        assertEquals("chữ đã đọc theo sang", setOf(a, b), r.search("chu trong anh goc").hits.map { it.full.note.id }.toSet())
        // Sửa bản sao: bản gốc không đổi.
        val e = r.startEdit(b)!!; r.save(e, "Bản mới", "khác hẳn", ""); r.userText(r.dao.get(b)!!.files[0].id, 0, "sửa riêng")
        r.dao.get(a)!!.let { assertEquals("☐ việc một\n☑ việc hai", it.note.body); assertEquals(1, it.tags.size) }; assertEquals("chữ trong ảnh gốc", r.dao.piece(t.id, 0)!!.text)
        // Xóa bản gốc: tệp vẫn còn cho bản sao. Xóa nốt bản sao: tệp mới được dọn.
        r.purge(a); assertTrue(r.files.file(t.sha256).exists()); r.purge(b); assertFalse(r.files.file(t.sha256).exists())
    }
    @Test fun nhapTrongKhongBaoNhapCoNoiDungThiBao() = runBlocking {
        suspend fun ds() = r.dao.drafts().first().map { it.note.id }.toSet()
        r.newDraft(); assertEquals("mở ra chưa gõ gì", emptySet<String>(), ds())
        val chu = r.newDraft(body = "viết dở"); val coTep = r.newDraft(); r.attach(coTep, tep("nhap.png", anh(4))).getOrThrow()
        val sua = r.startEdit(ghi("Đã lưu"))!!; 
        // Tệp gửi tới mà không chép được, hoặc chỉ điền ô của mẫu: cũng là nháp có nội dung.
        val hong = r.newDraft(); r.receive(hong, listOf(Uri.parse("content://khong.ton.tai/1"))); r.copyWaiting(); val mau = r.newDraft(); r.form(mau, Form.entries.first()); r.typing(mau, "", "", null, mapOf(Form.entries.first().slots.first().key to "AB12"))
        assertEquals(setOf(chu, coTep, sua, hong, mau), ds())
    }
    @Test fun donHopDenHangLoatVaHoanTac() = runBlocking {
        val ids = List(5) { ghi("Mục $it", tags = if (it == 0) "Xe" else null) }; val nhom = r.dao.collections().first()[0].id
        val them = r.addTags(ids, "xe, Hóa đơn"); assertEquals("mục đầu đã có tag Xe", 9, them.size); assertEquals(5, r.search("hoa don").total)
        r.removeTags(them); assertEquals(listOf("Xe"), r.dao.get(ids[0])!!.tags.map { it.name }); assertEquals(0, r.search("hoa don").total); assertEquals(1, r.search("xe").total)
        val cu = ids.associateWith { r.dao.get(it)!!.note.collectionId }; r.move(ids, nhom); r.moveBack(cu); assertTrue(ids.all { r.dao.get(it)!!.note.collectionId == null })
    }
    @Test fun boLocNgayTagNguonVaLocKhongCanTuKhoa() = runBlocking {
        val a = r.newDraft(source = "Zalo"); r.save(a, "Báo giá lốp", "", "Xe"); val b = ghi("Báo giá mâm"); val now = System.currentTimeMillis(); val ngay = 86_400_000L
        r.edit(b) { it.copy(createdAt = now - 40 * ngay) }
        fun t(f: Filter, q: String = "bao gia") = runBlocking { r.search(q, f).hits.map { it.full.note.id } }
        assertEquals(listOf(a), t(Filter(source = "Zalo"))); assertEquals(listOf(a), t(Filter(tag = "xe"))); assertEquals(listOf(b), t(Filter(from = now - 41 * ngay, to = now - 39 * ngay))); assertEquals(listOf(a, b), t(Filter(newest = true)))
        assertEquals(listOf(a), t(Filter(tag = "xe"), "")); assertEquals("chưa gõ và chưa lọc thì không liệt kê", 0, t(Filter(), "").size); assertEquals(listOf("Zalo"), r.dao.sources().first())
    }
    @Test fun tuyChonNutVaTuKhoa() {
        val p = app.prefs; p.setQuick(listOf("pic", "cam", "note")); assertEquals("phải đủ bốn nút", Prefs.QUICK, p.quick.value); p.setQuick(listOf("pic", "paste", "talk", "rec")); assertEquals(listOf("pic", "paste", "talk", "rec"), Prefs(app).quick.value)
        listOf("báo giá", "lốp", "BAO GIA", "  ").forEach { p.searched(it) }; assertEquals("không lặp dù khác dấu", listOf("BAO GIA", "lốp"), Prefs(app).searches.value); repeat(12) { p.searched("từ $it") }; assertEquals(8, p.searches.value.size)
        p.setKeepSearch(false); assertTrue(p.searches.value.isEmpty()); p.searched("bí mật"); assertTrue("đã tắt thì không ghi", Prefs(app).searches.value.isEmpty())
    }

    @Test fun danTuClipboardChiKhiBam() {
        ui.runOnUiThread { app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", "Serial ABX-778899")) }
        app.prefs.setQuick(listOf("paste", "note", "cam", "file"))
        ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf(null) }) } }; cho("Dán")
        nut("Ghi chú").performClick(); cho("Nội dung, mô tả"); Thread.sleep(700); ui.onNodeWithText("Serial ABX-778899").assertDoesNotExist()
        ui.onNodeWithText("Dán").performClick(); cho("Serial ABX-778899"); ui.chamKhiYen("Lưu"); cho("Đã lưu"); cho("Ghi tiếp"); chup("30-da-luu-ghi-tiep")
        Thread.sleep(1600); nut("Dán").performClick(); cho("Nội dung, mô tả"); cho("Serial ABX-778899"); ui.chamKhiYen("Lưu"); ui.waitUntil(8000) { runBlocking { r.dao.active().first().size == 2 } }
    }
    @Test fun timRoiMoRoiQuayLaiGiuNguyenCho() {
        val nhom = runBlocking { List(60) { ghi("Báo giá số $it") }.also { l -> r.move(l, r.dao.collections().first()[0].id) }; r.dao.collections().first()[0].name }
        ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("do:find") }) } }
        cho("Nhóm hay dùng"); ui.onNode(hasSetTextAction()).performTextInput("bao gia"); cho("60 kết quả")
        ui.onNodeWithText("Bộ lọc").performClick(); cho("Ngày lưu"); chup("31-bo-loc"); ui.onAllNodesWithText(nhom).onLast().performScrollTo().performClick(); ui.onNodeWithText("Xem kết quả").performClick(); cho("Bộ lọc (1)")
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Báo giá số 20")); ui.waitForIdle(); ui.onNodeWithText("Báo giá số 20").performClick(); cho("Chia sẻ")
        ui.onNodeWithContentDescription("Quay lại").performClick(); cho("Báo giá số 20"); ui.onNodeWithText("Báo giá số 20").assertIsDisplayed(); ui.onNode(hasSetTextAction()).assertTextContains("bao gia"); ui.onNodeWithText("Bộ lọc (1)").assertIsDisplayed(); chup("32-quay-lai-tim-kiem")
        ui.onNodeWithContentDescription("Xóa từ khóa").performClick(); ui.onNodeWithContentDescription("Bỏ lọc $nhom", useUnmergedTree = true).performClick(); cho("Tìm gần đây"); ui.onNodeWithText("bao gia").assertIsDisplayed(); chup("33-tim-gan-day")
    }
    @Test fun donHopDenTrenManHinh() {
        val ids = runBlocking { List(4) { ghi("Chưa xếp $it") } }; val nhom = runBlocking { r.dao.collections().first()[1] }
        ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf(null) }) } }
        cho("Dọn Hộp đến (4)"); ui.onNodeWithText("Dọn Hộp đến (4)").performScrollTo().performClick(); cho("Nhấn giữ để chọn"); ui.onNodeWithText("Chưa xếp 2").nhanGiu(ui); cho("Đã chọn 1"); chup("34-chon-nhieu")
        ui.onNodeWithText("Chọn tất cả").performClick(); cho("Đã chọn 4"); ui.onNodeWithText("Đổi nhóm").performClick(); cho("Chuyển sang nhóm"); ui.onAllNodesWithText(nhom.name).onLast().performClick()
        cho("Đã chuyển 4 ghi nhớ sang ${nhom.name}"); assertTrue(runBlocking { ids.all { r.dao.get(it)!!.note.collectionId == nhom.id } }); cho("Mọi ghi nhớ đều đã được xếp nhóm")
        ui.onNodeWithText("Hoàn tác").performClick(); ui.waitUntil(8000) { runBlocking { ids.all { r.dao.get(it)!!.note.collectionId == null } } }
    }
    @Test fun moLaiDungTrangPdfVaDaXemGanDay() {
        val id = runBlocking { r.newDraft().also { r.attach(it, tep("hop-dong.pdf", pdf(6))).getOrThrow(); r.attach(it, tep("anh.png", anh(3))).getOrThrow(); r.save(it, "Hợp đồng thuê", ""); app.reader.drain() } }; val f = runBlocking { r.dao.get(id)!!.files[0] }
        val mo = mutableStateOf<String?>("view:$id:${f.id}:3:0:"); var hien by mutableStateOf(true)
        ui.moManThat { NhoTheme { if (hien) Main(app, mo) } }; cho("Trang 4 trên 6"); ui.waitUntil(5000) { app.prefs.place(f.id) == 3 }
        hien = false; ui.waitForIdle(); ui.runOnUiThread { mo.value = "do:home" }; hien = true   // như mở lại app
        cho("Vừa xem"); chup("35-tong-quan-moi"); ui.onNodeWithText("Hợp đồng thuê").performScrollTo().performClick(); cho("đang xem trang 4"); cho("PDF (1)"); chup("36-chi-tiet-theo-loai")
        ui.onNodeWithContentDescription("PDF hop-dong.pdf").performScrollTo().performClick(); cho("Trang 4 trên 6")
        app.prefs.setShowSeen(false); ui.runOnUiThread { mo.value = "do:home" }; ui.waitForIdle(); cho("Mới lưu"); ui.onNodeWithText("Vừa xem").assertDoesNotExist(); app.prefs.setPlace(f.id, 0)
    }
    @Test fun goiYKhiSoanChamMoiNhan() {
        val id = runBlocking { r.newDraft() }
        ui.moManThat { NhoTheme { Editor(app, id, onSaved = {}, onClose = {}) } }; cho("Nội dung, mô tả")
        ui.onNode(hasSetTextAction()).performTextInput("Hóa đơn bảo hành tủ lạnh, đặt hàng ở siêu thị"); cho("Gợi ý: #Hóa đơn"); chup("37-goi-y-khi-soan")
        assertNull("chưa chạm thì không tự xếp", runBlocking { r.dao.get(id)!!.note.collectionId }); assertTrue(runBlocking { r.dao.get(id)!!.tags.isEmpty() })
        ui.onNodeWithText("Gợi ý: #Hóa đơn").performScrollTo().performClick(); cho("Tag: Hóa đơn"); ui.chamKhiYen("Lưu"); ui.waitUntil(8000) { runBlocking { r.dao.get(id)!!.note.state == "saved" } }; assertEquals(listOf("Hóa đơn"), runBlocking { r.dao.get(id)!!.tags.map { it.name } })
    }

    private data class Co(val w: Int, val chu: Float, val toi: Boolean)
    private val moi = listOf(360, 384, 412).flatMap { w -> listOf(1f, 1.3f, 2f).flatMap { f -> listOf(false, true).map { Co(w, f, it) } } }
    private var matDo = 1f   // khung giả lập đổi cả mật độ điểm ảnh khi rộng hơn máy thật
    /** Mọi chỗ bấm được: có nhãn cho TalkBack, vùng chạm đủ 48dp, không tràn ngang khỏi màn hình (trừ hàng cuộn ngang). */
    private fun kiem(co: Co) {
        val rong = co.w * matDo; val nho = 47.5f * matDo
        ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes().filter { it.boundsInRoot.height > 0 && it.boundsInRoot.width > 0 }.forEach { n ->
            val nhan = "${n.config.getOrNull(SemanticsProperties.Text)} ${n.config.getOrNull(SemanticsProperties.ContentDescription)}"
            assertFalse("$co: nút không nhãn", n.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty() && n.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty() && n.config.getOrNull(SemanticsProperties.EditableText) == null)
            assertTrue("$co: $nhan chỉ cao ${n.touchBoundsInRoot.height}px, cần $nho", n.touchBoundsInRoot.height >= nho || n.boundsInRoot.bottom >= 640 * matDo - 1 || n.boundsInRoot.height < n.size.height - 1)
            assertTrue("$co: $nhan tràn ngang", n.boundsInRoot.left >= -1)
        }
        // Bốn nhãn thanh dưới phải hiện trọn chữ, không đè lên nhau hay ra ngoài màn hình.
        val nhan = listOf("Tổng quan", "Thư viện", "Tìm kiếm", "Nhắc lại").mapNotNull { t -> ui.onAllNodes(hasText(t) and hasClickAction()).fetchSemanticsNodes().firstOrNull { it.config.getOrNull(SemanticsProperties.Selected) != null } }
        nhan.forEach { n ->
            val kq = ArrayList<androidx.compose.ui.text.TextLayoutResult>(); ui.runOnUiThread { n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(kq) }
            // Chữ máy lớn thì nhãn vẫn lớn đúng cỡ, được xuống hai dòng nhưng chỉ ngắt ở chỗ cách từ.
            kq.forEach { l -> assertEquals("$co: nhãn bị thu nhỏ", co.chu, l.layoutInput.density.fontScale); assertTrue("$co: nhãn ${l.lineCount} dòng", l.lineCount <= if (co.chu <= 1.15f) 1 else 2); assertTrue("$co: nhãn bị cắt dưới", l.getLineBottom(l.lineCount - 1) <= n.size.height + 1)
                for (i in 0 until l.lineCount) { assertTrue("$co: '${l.layoutInput.text}' rộng ${l.getLineRight(i) - l.getLineLeft(i)}px, ô ${n.size.width}px", l.getLineRight(i) - l.getLineLeft(i) <= n.size.width + 1); val e = l.getLineEnd(i); assertTrue("$co: ngắt giữa từ '${l.layoutInput.text}'", e == l.layoutInput.text.length || l.layoutInput.text[e - 1] == ' ') } }
        }
        assertTrue(rong > 0)
    }
    private fun moiCo(ten: String, thay: String, noi: @Composable () -> Unit) {
        var co by mutableStateOf(moi[0])
        ui.moManThat { DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(co.w.dp, 640.dp)) then DeviceConfigurationOverride.FontScale(co.chu) then DeviceConfigurationOverride.DarkMode(co.toi)) { matDo = androidx.compose.ui.platform.LocalDensity.current.density; NhoTheme(noi) } }
        moi.forEach { co = it; ui.waitForIdle(); cho(thay); kiem(it); if (it in listOf(Co(384, 1f, false), Co(360, 2f, true))) chup("$ten-${it.w}-${(it.chu * 100).toInt()}") }
    }
    private fun duLieu() = runBlocking {
        val nhom = r.dao.collections().first()
        val a = r.newDraft(); r.attach(a, tep("Screenshot_gia.png", anh(5))).getOrThrow(); r.save(a, "Bảng giá mâm lốp Pajero Sport", "", "Xe"); r.move(listOf(a), nhom[3].id)
        val b = r.newDraft(); r.attach(b, tep("bao-gia.pdf", pdf(3))).getOrThrow(); r.save(b, "Báo giá sửa nhà bếp", "Thợ hẹn thứ bảy", "Nhà"); r.move(listOf(b), nhom[0].id); r.edit(b) { it.copy(pinned = true) }
        ghi("Đồ đi Đà Lạt", "☑ áo ấm\n☐ sạc dự phòng\n☐ thuốc", "Du lịch"); val c = ghi("Wifi nhà bà ngoại", "mật khẩu ghi trong sổ"); r.dao.viewed(c, System.currentTimeMillis()); val t = System.currentTimeMillis() - 1000; r.saveFired(a, Plan(t, Repeat.NONE, null, due = true, dueAt = t)); r.newDraft(body = "nháp đang viết"); app.reader.drain(); b
    }
    @Test fun tongQuanOMoiCo() { duLieu(); moiCo("40-tong-quan", "Cần xử lý") { Main(app, remember { mutableStateOf(null) }) } }
    @Test fun thuVienOMoiCo() { duLieu(); moiCo("41-thu-vien", "Mọi loại") { Main(app, remember { mutableStateOf("do:pin".let { "lib" }) }) } }
    @Test fun timKiemOMoiCo() { duLieu(); app.prefs.searched("báo giá"); app.prefs.searched("wifi"); moiCo("42-tim-kiem", "Tìm gần đây") { Main(app, remember { mutableStateOf("find") }) } }
    @Test fun chiTietOMoiCo() { val b = duLieu(); moiCo("43-chi-tiet", "Báo giá sửa nhà bếp") { Main(app, remember { mutableStateOf("note:$b") }) } }
    @Test fun nhacLaiOMoiCo() { duLieu(); moiCo("44-nhac-lai", "Đến hạn") { Main(app, remember { mutableStateOf("due") }) } }
    @Test fun caiDatOMoiCo() { moiCo("45-cai-dat", "Nút ghi nhanh") { Main(app, remember { mutableStateOf("settings") }) } }

    /** Nền tối: chữ của mọi màn phải sáng hơn nền rõ rệt, đo trên điểm ảnh thật. */
    @Test fun chuKhongLanVaoNenToi() {
        duLieu(); val man = mutableStateOf<String?>(null)
        ui.moManThat { DeviceConfigurationOverride(DeviceConfigurationOverride.DarkMode(true)) { NhoTheme { Main(app, man) } } }
        listOf("settings" to "Cài đặt", "backup" to "Khôi phục từ tệp", "unread" to "Tệp chưa đọc xong", "drafts" to "Bản nháp").forEach { (m, t) ->
            ui.runOnUiThread { man.value = m }; cho(t)
            val px = ui.onAllNodesWithText(t)[0].captureToImage().toPixelMap().buffer
            val sang = px.map { c -> (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 }
            assertTrue("$m: chữ và nền quá gần nhau, ${sang.min()} tới ${sang.max()}", sang.max() - sang.min() > 110)
        }
    }

    @Test fun muoiNghinGhiNhoVanNhanh() = runBlocking {
        val d = app.repo.dao; val db = Db.open(app, null); val luc = System.currentTimeMillis()
        db.openHelper.writableDatabase.run { beginTransaction(); try { repeat(10_000) { i -> execSQL("INSERT INTO note(id,title,body,source,state,pinned,favorite,archived,isPrivate,suggestOff,createdAt,updatedAt,viewedAt) VALUES(?,?,?,'','saved',0,0,0,0,0,?,?,?)", arrayOf<Any>("n$i", "Tiêu đề $i", "nội dung ".repeat(20), luc - i, luc, luc - i)) }; setTransactionSuccessful() } finally { endTransaction() } }
        suspend fun ms(f: suspend () -> Unit): Long { val t = System.nanoTime(); f(); return (System.nanoTime() - t) / 1_000_000 }
        val x = db.dao(); val trang = ms { x.newest(12).first(); x.pinned(4).first(); x.seen(7).first(); x.dueCount().first(); x.groupCounts().first() }; val het = ms { assertEquals(10_000, x.active().first().size) }
        val rr = Repo(db, FileStore(app, File(app.cacheDir, "10k").apply { mkdirs() })); rr.reindexAll(); val tim = ms { assertEquals(1, rr.search("tieu de 9876").hits.count { it.full.note.id == "n9876" }) }; val loc = ms { rr.search("", Filter(kind = Kind.TEXT)) }
        android.util.Log.i("NNDO", "10000 ghi nho: Tong quan ${trang}ms, Thu vien ${het}ms, tim ${tim}ms, chi loc ${loc}ms"); db.close(); assertTrue("Tổng quan $trang ms", trang < 1500); assertTrue("tìm $tim ms", tim < 5000); assertNotNull(d)
    }
}
