package vn.tomtom.nhonhanh

import android.Manifest
import android.app.NotificationManager
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.core.*
import vn.tomtom.nhonhanh.data.*
import java.io.File

/** Đọc chữ, PDF, ghi âm, nhắc: chạy bằng thư viện và hệ thống thật trên máy ảo, dữ liệu giả. */
@RunWith(AndroidJUnit4::class)
class Chang2Test {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private val repo get() = app.repo
    private fun uri(ten: String, ghi: (java.io.OutputStream) -> Unit): Uri = FileProvider.getUriForFile(app, "${app.packageName}.files",
        File(File(app.cacheDir, "cam").apply { mkdirs() }, ten).also { f -> f.outputStream().use(ghi) })
    private fun ve(w: Int, h: Int, dong: List<Triple<String, Float, Float>>, co: Float = 46f): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b).apply { drawColor(Color.WHITE) }; val p = Paint().apply { textSize = co; isAntiAlias = true }
        dong.forEach { (s, x, y) -> c.drawText(s, x, y, p) }
    }
    private fun anh(ten: String, b: Bitmap) = uri(ten) { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private suspend fun luu(vararg u: Uri, body: String = ""): String { val id = repo.newDraft(); u.forEach { repo.attach(id, it).getOrThrow() }; repo.save(id, "", body); return id }
    private suspend fun doc(id: String) { withTimeout(120_000) { app.reader.drain(); while (repo.dao.get(id)!!.files.any { it.textState in setOf("pending", "running") }) { delay(100); app.reader.drain() } } }

    private fun cap(q: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("pm grant ${app.packageName} android.permission.$q")).use { it.readBytes() }

    @Before fun sach() = runBlocking {
        if (Build.VERSION.SDK_INT >= 33) cap("POST_NOTIFICATIONS")
        cap("RECORD_AUDIO")
        (repo.dao.active().first() + repo.dao.drafts().first() + repo.dao.trash().first() + repo.dao.archived().first()).forEach { repo.purge(it.note.id) }
    }

    @Test fun ocrTimDungAnhThuHai() = runBlocking {
        val bang = ve(1080, 900, listOf("Kích cỡ" to 0, "265/65R17" to 1, "265/60R18" to 2).flatMap { (s, i) -> listOf(Triple(s, 60f, 200f + i * 160), Triple(listOf("Giá bán", "2.900.000", "3.400.000")[i], 640f, 200f + i * 160)) })
        val id = luu(anh("a.png", ve(1080, 700, listOf(Triple("Bánh căn Phan Rang", 60f, 200f), Triple("Địa chỉ quán ăn sáng", 60f, 320f)))), anh("b.png", bang), body = "tài liệu xe")
        val sha = repo.dao.get(id)!!.files.map { it.sha256 }
        doc(id)
        val p = repo.dao.pieces(id); p.forEach { Log.i("NNDO", "OCR: " + it.text.replace("\n", " | ")) }
        val h = repo.search("265/60R18").hits.single(); assertEquals(repo.dao.get(id)!!.files[1].id, h.fileId); assertTrue(h.where.contains("ảnh số 2"))
        assertEquals("tìm không dấu trong ảnh", repo.dao.get(id)!!.files[0].id, repo.search("banh can").hits.single().fileId)
        assertTrue("bảng giá phải giữ cùng hàng", repo.dao.pieces(id).any { x -> x.text.lines().any { it.contains("265/60R18") && it.contains("3.400.000") } })
        assertTrue(Layout.unpack(p.last().boxes).isNotEmpty())
        assertEquals("ảnh gốc không đổi", sha, repo.dao.get(id)!!.files.map { it.sha256 }); sha.forEach { assertTrue(repo.files.file(it).exists()) }
    }
    @Test fun suaChuKhongBiDocLaiDe() = runBlocking {
        val id = luu(anh("s.png", ve(900, 400, listOf(Triple("Serial 12345", 60f, 200f))))); doc(id)
        val a = repo.dao.get(id)!!.files.single()
        repo.userText(a.id, 0, "Serial 12345 của tủ lạnh"); repo.readAgain(a.id); doc(id)
        val p = repo.dao.piece(a.id, 0)!!; assertEquals("Serial 12345 của tủ lạnh", p.userText); assertTrue(p.machineText!!.contains("12345"))
        assertEquals(id, repo.search("tu lanh").hits.single().full.note.id)
    }
    @Test fun anhDaiVanDocDuCuoi() = runBlocking {
        val id = luu(anh("dai.png", ve(1080, 9000, List(28) { Triple("Dòng số ${100 + it} trong ảnh dài", 60f, 200f + it * 310) }, 40f))); doc(id)
        val t = repo.dao.pieces(id).single().text; val thieu = (100..127).filter { "$it" !in t }
        assertTrue("thiếu dòng $thieu", thieu.isEmpty()); assertEquals("dòng ở chỗ nối không được lặp", 28, t.lines().size)
    }
    @Test fun ocrLoiVanConAnh() = runBlocking {
        val id = luu(uri("hong.png") { it.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)) }, body = "ảnh hỏng"); doc(id)
        val a = repo.dao.get(id)!!.files.single(); assertEquals("failed", a.textState); assertTrue(repo.files.file(a.sha256).exists())
        assertEquals(id, repo.search("anh hong").hits.single().full.note.id)
    }
    private fun pdf(trang: Int, chu: (Int, Canvas) -> Unit) = PdfDocument().run { repeat(trang) { n -> startPage(PdfDocument.PageInfo.Builder(595, 842, n + 1).create()).also { chu(n, it.canvas); finishPage(it) } }; java.io.ByteArrayOutputStream().also { writeTo(it); close() }.toByteArray() }
    @Test fun pdfCoChuTimDungTrang() = runBlocking {
        val b = pdf(3) { n, c -> c.drawText(listOf("Trang bìa hồ sơ xe", "Bảo hành động cơ", "Lốp 265/60R18 chính hãng")[n], 50f, 120f, Paint().apply { textSize = 26f }) }
        val id = luu(uri("hoso.pdf") { it.write(b) }); doc(id)
        repo.dao.pieces(id).forEach { Log.i("NNDO", "PDF ${it.source} ${it.page}: ${it.text}") }
        val h = repo.search("265/60R18").hits.single(); assertEquals(2, h.page); assertTrue(h.where, h.where.startsWith("PDF trang 3"))
        assertEquals(3, repo.dao.get(id)!!.files.single().pages)
        if (Pdf.realText) assertTrue(repo.dao.pieces(id).all { it.source == "pdf" })
    }
    @Test fun pdfScanNhieuTrangChoYeuCau() = runBlocking {
        val b = pdf(7) { n, c -> c.drawBitmap(ve(1190, 600, listOf(Triple("Hợp đồng số ${700 + n}", 80f, 300f)), 60f), null, RectF(0f, 0f, 595f, 300f), Paint(Paint.FILTER_BITMAP_FLAG)) }
        val id = luu(uri("scan.pdf") { it.write(b) }); doc(id)
        val a = repo.dao.get(id)!!.files.single(); assertEquals("partial", a.textState); assertTrue(repo.dao.pieces(id).all { it.state == PageState.WAITING && it.text.isEmpty() }); assertEquals(7, repo.dao.unfinished().first().single().waiting)
        repo.readAgain(a.id, Reader.ASKED); doc(id)
        assertEquals("done", repo.dao.get(id)!!.files.single().textState); assertEquals(6, repo.search("hop dong 706").hits.single().page)
    }
    @Test fun pdfHongVanGiu() = runBlocking {
        val id = luu(uri("hong.pdf") { it.write("%PDF-1.7 hong".toByteArray()) }); doc(id)
        val a = repo.dao.get(id)!!.files.single(); assertEquals("failed", a.textState); assertTrue(repo.files.file(a.sha256).exists())
    }

    private suspend fun cho(p: RecPhase) = withTimeout(15_000) { app.rec.first { it.phase == p } }
    @Test fun ghiAmTamDungDungVaNhatLaiKhiBiTat() = runBlocking {
        val id = "ghi-${System.nanoTime()}"
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use {
            RecordService.send(app, RecordService.START, id); cho(RecPhase.RECORDING); delay(2500)
            RecordService.send(app, RecordService.PAUSE); cho(RecPhase.PAUSED); delay(1500)
            RecordService.send(app, RecordService.RESUME); cho(RecPhase.RECORDING); delay(1500)
            // Giả lập app bị tắt ngang: tệp thô dở dang nằm lại trong máy.
            File(RecordService.dir(app), "$id.aac").copyTo(File(RecordService.dir(app), "$id-dut.aac"), true)
            RecordService.send(app, RecordService.STOP); cho(RecPhase.DONE)
        }
        val a = repo.dao.get(id)!!.files.single(); Log.i("NNDO", "GHI AM ${a.mime} ${a.size} byte ${a.durationMs}ms")
        assertTrue(a.isAudio); assertTrue("dài ${a.durationMs}", a.durationMs!! in 3000..5500)
        assertEquals("none", a.textState)
        RecordService.recover(app)
        val r = repo.dao.get("$id-dut")!!; assertTrue(r.files.single().durationMs!! > 2500); assertTrue(RecordService.dir(app).listFiles()!!.isEmpty())
        android.media.MediaPlayer().apply { setDataSource(repo.files.file(a.sha256).path); prepare(); assertTrue(duration > 3000); release() }
        // Không có chép lời: tóm tắt tay vẫn tìm được.
        repo.save(id, "", ""); repo.userText(a.id, 0, "họp đầu năm"); assertEquals(id, repo.search("hop dau nam").hits.single().full.note.id)
    }

    private val nm get() = app.getSystemService(NotificationManager::class.java)
    private suspend fun baoSau(id: String, plan: Plan) { repo.remind(id, plan) }
    @Test fun nhacDungGhiNhoKhongTrung() = runBlocking {
        val a = luu(body = "báo giá máy lạnh"); val b = luu(body = "việc khác"); val now = System.currentTimeMillis()
        baoSau(a, Plan(now + 60_000, Repeat.NONE, now + 60_000)); baoSau(b, Plan(now + 3_600_000, Repeat.NONE, now + 3_600_000))
        assertTrue(app.remind.scheduled(a))
        repeat(3) { app.remind.sync(a, now + 61_000) }   // tới hạn, rồi hệ thống gọi lại nhiều lần
        delay(500)
        val n = nm.activeNotifications.filter { it.id == 1 }; assertEquals(1, n.size); assertEquals(a, n[0].tag)
        assertTrue(repo.dao.get(a)!!.reminder!!.due); assertFalse(app.remind.scheduled(a)); assertFalse(repo.dao.get(b)!!.reminder!!.due)
        app.remind.seen(a); delay(500)
        assertTrue(nm.activeNotifications.none { it.tag == a }); assertNotNull("Đã xem không được xóa ghi nhớ", repo.dao.get(a)); assertNull(repo.dao.get(a)!!.note.deletedAt)
    }
    @Test fun xoaLuuTruHuyNhacKhoiPhucDatLai() = runBlocking {
        val a = luu(body = "nhắc rồi xóa"); val t = System.currentTimeMillis() + 3_600_000
        baoSau(a, Plan(t, Repeat.NONE, t)); assertTrue(app.remind.scheduled(a))
        repo.trash(listOf(a)); assertFalse(app.remind.scheduled(a))
        repo.restore(a); assertTrue(app.remind.scheduled(a))
        repo.archive(listOf(a), true); assertFalse(app.remind.scheduled(a)); repo.archive(listOf(a), false); assertTrue(app.remind.scheduled(a))
        repo.startEdit(a)!!.let { repo.save(it, "đổi", "nội dung") }; assertTrue("sửa không làm mất nhắc", app.remind.scheduled(a)); assertEquals(t, repo.dao.get(a)!!.reminder!!.at)
        repo.remind(a, null); assertFalse(app.remind.scheduled(a))
    }
    @Test fun batRiengTuGoTenKhoiThongBaoDangTreo() = runBlocking {
        val a = luu(body = "lương tháng này"); val t = System.currentTimeMillis() + 60_000; baoSau(a, Plan(t, Repeat.NONE, t)); app.remind.sync(a, t + 1000); delay(500)
        fun ten() = nm.activeNotifications.first { it.tag == a }.notification.extras.getCharSequence("android.text")?.toString()
        assertEquals("lương tháng này", ten()); repo.edit(a) { it.copy(isPrivate = true) }; delay(500); assertNull(ten()); repo.edit(a) { it.copy(isPrivate = false) }; delay(500); assertEquals("lương tháng này", ten())
        try { ins.runOnMainSync { app.lock.set(true) }; delay(1500); assertNull("bật khóa phải gỡ tên ngay", ten()) } finally { ins.runOnMainSync { app.lock.set(false) } }
        repo.purge(a); delay(500); assertTrue(nm.activeNotifications.none { it.tag == a })
    }
    @Test fun nhacSau31ThangVanGiu() = runBlocking {
        val a = luu(body = "xa"); val t = java.time.ZonedDateTime.now().plusMonths(31).toInstant().toEpochMilli(); baoSau(a, Plan(t, Repeat.NONE, t)); assertTrue(app.remind.scheduled(a)); app.remind.syncAll(); assertEquals(t, repo.dao.get(a)!!.reminder!!.at); assertFalse(repo.dao.get(a)!!.reminder!!.due)
    }
    @Test fun ocrAnhXoayVaNghieng() = runBlocking {
        val b = ve(1000, 600, listOf(Triple("Số seri ABX 778899", 60f, 200f), Triple("Bảo hành tủ lạnh", 60f, 340f)), 64f)
        fun xoay(d: Float) = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(d) }, true).let { r -> Bitmap.createBitmap(r.width, r.height, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(r, 0f, 0f, null) } } }
        for (d in listOf(90f, 180f, 270f, 8f)) { val id = luu(anh("x$d.png", xoay(d))); doc(id); Log.i("NNDO", "OCR XOAY $d: " + repo.dao.pieces(id).single().text.replace("\n", " | ")); assertEquals("xoay $d", 1, repo.search("778899").total); repo.purge(id) }
        val mo = luu(anh("mo.png", Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, 40, 24, true), 1000, 600, true))); doc(mo); assertTrue(repo.dao.get(mo)!!.files.single().let { it.textState == "done" && repo.files.file(it.sha256).exists() })
    }
    /** Mạng chỉ dành cho việc hỏi bản mới. Thư viện đi kèm không còn nơi gửi, và chưa bấm thì app không gửi byte nào. */
    @Test fun mangChiDeHoiBanMoi() {
        val p = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions!!.toList()
        Log.i("NNDO", "QUYEN $p"); assertTrue(Manifest.permission.INTERNET in p); assertFalse(Manifest.permission.ACCESS_NETWORK_STATE in p)
        val s = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_SERVICES).services.orEmpty().map { it.name }
        assertTrue("còn đường gửi thống kê: $s", s.none { "TransportBackendDiscovery" in it })
        val id = runBlocking { val i = luu(anh("mang.png", ve(1000, 600, listOf(Triple("Số seri ABX 778899", 60f, 200f)), 64f))); doc(i); i }
        val gui = android.net.TrafficStats.getUidTxBytes(android.os.Process.myUid()); Log.i("NNDO", "MANG đã gửi $gui byte trước khi bấm"); assertTrue("đã gửi $gui byte", gui <= 0)
        // Máy chủ khác api.github.com không được tin, dù app có quyền mạng.
        val khac = runCatching { (java.net.URL("https://www.google.com/").openConnection() as java.net.HttpURLConnection).run { connectTimeout = 8000; readTimeout = 8000; responseCode } }
        Log.i("NNDO", "MANG máy chủ khác: $khac"); assertTrue("nối được máy chủ khác: $khac", khac.isFailure)
        runBlocking { repo.purge(id) }
    }
}
