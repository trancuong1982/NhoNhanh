package vn.tomtom.nhonhanh

import android.app.NotificationManager
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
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

const val PDF_KHOA = "JVBERi0xLjMKJeLjz9MKMSAwIG9iago8PAovUHJvZHVjZXIgPDdjOTk0YTVlYzA+Cj4+CmVuZG9iagoyIDAgb2JqCjw8Ci9UeXBlIC9QYWdlcwovQ291bnQgMQovS2lkcyBbIDQgMCBSIF0KPj4KZW5kb2JqCjMgMCBvYmoKPDwKL1R5cGUgL0NhdGFsb2cKL1BhZ2VzIDIgMCBSCj4+CmVuZG9iago0IDAgb2JqCjw8Ci9UeXBlIC9QYWdlCi9SZXNvdXJjZXMgPDwKPj4KL01lZGlhQm94IFsgMC4wIDAuMCAxMDAgMTAwIF0KL1BhcmVudCAyIDAgUgo+PgplbmRvYmoKNSAwIG9iago8PAovViAyCi9SIDMKL0xlbmd0aCAxMjgKL1AgNDI5NDk2NzI5MgovRmlsdGVyIC9TdGFuZGFyZAovTyA8YzQyYjU1NTk3MWE1YWMxYTE1OTRmMDM4NjZlMjY0ZjEyZDFlM2I2MTdlMzU3NzYyZTNiZTIwMzZlYjA5Yjc1MT4KL1UgPDEwN2I0NDg0OTMyMTBiZmJlYWUyMzdhODQ0NDcxNTg3MjhiZjRlNWU0ZTc1OGE0MTY0MDA0ZTU2ZmZmYTAxMDg+Cj4+CmVuZG9iagp4cmVmCjAgNgowMDAwMDAwMDAwIDY1NTM1IGYgCjAwMDAwMDAwMTUgMDAwMDAgbiAKMDAwMDAwMDA1OSAwMDAwMCBuIAowMDAwMDAwMTE4IDAwMDAwIG4gCjAwMDAwMDAxNjcgMDAwMDAgbiAKMDAwMDAwMDI2MSAwMDAwMCBuIAp0cmFpbGVyCjw8Ci9TaXplIDYKL1Jvb3QgMyAwIFIKL0luZm8gMSAwIFIKL0lEIFsgPDMwMzkzNTMzMzE2NjYzMzg2MTM3MzAzMTYzMzczMDYyMzc2MzM3MzIzMzMwMzAzNjM4MzUzNjMyMzYzODY0NjM+IDwzMDM5MzUzMzMxNjY2MzM4NjEzNzMwMzE2MzM3MzA2MjM3NjMzNzMyMzMzMDMwMzYzODM1MzYzMjM2Mzg2NDYzPiBdCi9FbmNyeXB0IDUgMCBSCj4+CnN0YXJ0eHJlZgo0NzYKJSVFT0YK"

/** Các ca biên trong báo cáo 0.2.0. "Tắt tiến trình" được giả lập bằng cách ngắt ngang rồi mở lại cùng cơ sở dữ liệu. */
@RunWith(AndroidJUnit4::class)
class LoiBienTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val c = ins.targetContext
    private val app = c.applicationContext as App
    private val dir = File(c.cacheDir, "bien-${System.nanoTime()}").apply { mkdirs() }
    private fun sh(q: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(q)).use { String(it.readBytes()) }
    @After fun don() { dir.deleteRecursively() }

    private fun nguon(ten: String) = File(File(c.cacheDir, "cam").apply { mkdirs() }, ten)
    private fun uri(f: File): Uri = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
    private fun nam() = List(5) { nguon("n$it-${System.nanoTime()}.txt").apply { writeText("tệp số $it ${System.nanoTime()}") } }
    private fun mo(free: () -> Long = { Long.MAX_VALUE }) = Repo(Db.open(c, File(dir, "x.db").path), FileStore(c, dir, free))

    // ---- P0: nhập dở
    private fun ngatO(k: Int, conQuyen: Boolean) = runBlocking {
        val f = nam(); val id = "n$k$conQuyen"; var n = 0
        val r1 = mo { if (n++ >= k) throw CancellationException("tắt máy") else Long.MAX_VALUE }
        r1.receive(id, f.map(::uri), "Zalo", "", "năm tệp")
        runCatching { r1.copyWaiting() }
        assertEquals(k, r1.dao.get(id)!!.files.size)
        if (k < 5) assertEquals("sổ phải còn đủ năm dòng", listOf(k, 5 - k), r1.dao.intakeOf(id).let { l -> listOf(l.count { it.state == "done" }, l.count { it.state == "waiting" }) })
        if (!conQuyen) f.forEach { it.delete() }
        val r2 = mo(); r2.copyWaiting(); r2.copyWaiting()   // mở lại app, hai lần
        val x = r2.dao.get(id)!!; val so = r2.dao.intakeOf(id)
        if (conQuyen || k == 5) { assertEquals(5, x.files.size); assertEquals(5, x.files.map { it.sha256 }.distinct().size); assertTrue(so.isEmpty()) }
        else {
            assertEquals(k, x.files.size); assertEquals(5 - k, so.count { it.state == "failed" }); assertEquals(k, so.count { it.state == "done" })
            assertEquals("lưu rồi vẫn phải nhớ là thiếu", id, r2.save(id, "", "năm tệp")); assertEquals(5 - k, r2.dao.intakeOf(id).count { it.state == "failed" })
            r2.refillMany(id, nam().take(5 - k).map(::uri))
            assertEquals("chọn lại phần thiếu", 5, r2.dao.get(id)!!.files.size); assertEquals("năm tệp", r2.dao.get(id)!!.note.body); assertTrue(r2.dao.intakeOf(id).isEmpty())
        }
    }
    @Test fun nhapNgatO0() = ngatO(0, true)
    @Test fun nhapNgatO2() = ngatO(2, true)
    @Test fun nhapNgatO5() = ngatO(5, true)
    @Test fun nhapNgatO0MatQuyen() = ngatO(0, false)
    @Test fun nhapNgatO2MatQuyen() = ngatO(2, false)
    @Test fun chonLaiTungTepGiuPhanConThieu() = runBlocking {
        val f = nam(); var n = 0; val r1 = mo { if (n++ >= 2) throw CancellationException("tắt") else Long.MAX_VALUE }; r1.receive("m", f.map(::uri)); runCatching { r1.copyWaiting() }; f.drop(2).forEach { it.delete() }
        var r = mo(); r.copyWaiting(); r.save("m", "", "năm tệp")
        fun thieu() = runBlocking { r.dao.intakeOf("m").filter { it.state == "failed" } }
        assertEquals(3, thieu().size); assertEquals("nhớ tên tệp thiếu", f[2].name, thieu()[0].name); assertNotNull(thieu()[0].size)
        r.refill(thieu()[0].id, uri(nam()[0])); assertEquals(3, r.dao.get("m")!!.files.size); assertEquals(2, thieu().size); assertEquals(5, r.dao.intakeOf("m").size)
        r = mo(); r.copyWaiting(); assertEquals("mở lại app vẫn nhớ còn thiếu 2", 2, thieu().size)
        r.refill(thieu()[0].id, uri(f[0])); assertEquals("chọn nhầm tệp đã có thì không nhân đôi", 3, r.dao.get("m")!!.files.size); assertEquals(2, thieu().size); assertTrue(thieu().any { it.error!!.contains("đã có") })
        r.refillMany("m", nam().take(1).map(::uri)); assertEquals(1, thieu().size); r.giveUp("m"); assertTrue(r.dao.intakeOf("m").isEmpty()); assertEquals(4, r.dao.get("m")!!.files.size)
    }
    @Test fun nhapThieuDungLuong() = runBlocking {
        var n = 0; val r = mo { if (n++ >= 3) 1000 else Long.MAX_VALUE }
        r.receive("d", nam().map(::uri)); r.copyWaiting()
        assertEquals(3, r.dao.get("d")!!.files.size); val loi = r.dao.intakeOf("d").filter { it.state == "failed" }; assertEquals(2, loi.size); assertTrue(loi[0].error!!.contains("dung lượng"))
        r.files.free = { Long.MAX_VALUE }; r.retryIntake("d"); assertEquals(5, r.dao.get("d")!!.files.size)
    }
    @Test fun bamLuuVaBoTrongLucNhap() = runBlocking {
        val cho = CompletableDeferred<Unit>(); val vao = CompletableDeferred<Unit>(); var n = 0
        val r = mo { if (n++ == 1) runBlocking { vao.complete(Unit); cho.await() }; Long.MAX_VALUE }
        val goc = r.newDraft(); r.save(goc, "", "gốc"); val e = r.startEdit(goc)!!
        r.receive(e, nam().map(::uri)); val j = launch(Dispatchers.IO) { r.copyWaiting() }; vao.await()
        assertEquals(goc, r.save(e, "", "đã lưu giữa chừng")); cho.complete(Unit); j.join()
        assertEquals("tệp chép dở phải theo sang ghi nhớ thật", 5, r.dao.get(goc)!!.files.size); assertNull(r.dao.get(e))
        val b = r.newDraft(); val cho2 = CompletableDeferred<Unit>(); val vao2 = CompletableDeferred<Unit>(); var m = 0
        r.files.free = { if (m++ == 1) runBlocking { vao2.complete(Unit); cho2.await() }; Long.MAX_VALUE }
        r.receive(b, nam().map(::uri)); val j2 = launch(Dispatchers.IO) { r.copyWaiting() }; vao2.await(); r.discard(b); cho2.complete(Unit); j2.join()
        assertNull(r.dao.get(b)); assertEquals("không để tệp mồ côi", 5, File(dir, "blob").list()!!.size)
    }

    // ---- P1: PDF từng trang
    private fun ve(s: String) = Bitmap.createBitmap(1190, 700, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(Color.WHITE); drawText(s, 80f, 300f, Paint().apply { textSize = 60f }) } }
    private fun pdf(n: Int) = PdfDocument().run {
        repeat(n) { i -> val p = startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
            if (i % 2 == 0) p.canvas.drawText("Điều khoản số ${500 + i} của hợp đồng", 40f, 120f, Paint().apply { textSize = 24f }) else p.canvas.drawBitmap(ve("Phụ lục ${500 + i}"), null, RectF(0f, 0f, 595f, 350f), Paint(Paint.FILTER_BITMAP_FLAG)); finishPage(p) }
        nguon("p$n-x${System.nanoTime()}.pdf").also { f -> f.outputStream().use { writeTo(it) }; close() }
    }
    @Test fun pdf40TrangLoiMotTrangKhongBaoDu() = runBlocking {
        val r = mo(); val id = r.newDraft(); r.attach(id, uri(pdf(40))).getOrThrow(); r.save(id, "", "hồ sơ"); var hong = true
        val doc = Reader(r) { f, n, w -> if (n == 7 && hong) null else Pdf.render(f, n, w) }
        doc.drain(); val a = r.dao.get(id)!!.files.single()
        if (a.textState == "partial" && r.dao.pagesOf(a.id).any { it.state == "waiting" }) { r.readAgain(a.id, Repo.ASKED); doc.drain() }
        val p = r.dao.pagesOf(a.id); assertEquals(40, p.size); assertEquals(listOf(7), p.filter { it.state == "failed" }.map { it.page })
        assertEquals("còn trang lỗi thì không được báo xong", "partial", r.dao.get(id)!!.files.single().textState); assertEquals(1, r.dao.unfinished().first().single().failed)
        assertEquals(39, r.search("538").hits.single().page + 1); assertEquals(0, r.search("507").total)
        hong = false; r.readPage(a.id, 7); doc.drain()
        assertEquals("done", r.dao.get(id)!!.files.single().textState); assertEquals(7, r.search("507").hits.single().page); assertTrue(r.dao.unfinished().first().isEmpty())
    }
    @Test fun pdfNgatGiuaChungVanTimDuocPhanDaDoc() = runBlocking {
        val r = mo(); val id = r.newDraft(); r.attach(id, uri(pdf(12))).getOrThrow(); r.save(id, "", ""); val a = r.dao.get(id)!!.files.single(); r.readAgain(a.id, Repo.ASKED); var dem = 0
        runCatching { Reader(r) { f, n, w -> if (dem++ == 3) throw CancellationException("tắt") else Pdf.render(f, n, w) }.drain() }
        val xong = r.dao.pagesOf(a.id).filter { it.text.isNotBlank() }; assertTrue(xong.size in 3..11)
        assertEquals(xong[1].page, r.search("${500 + xong[1].page}").hits.single().page)
        val r2 = mo(); Reader(r2).drain(); assertEquals("done", r2.dao.get(id)!!.files.single().textState); assertTrue(r2.dao.pagesOf(a.id).all { it.state == "done" })
    }
    @Test fun trangLamChetAppHaiLanBiCachLy() = runBlocking {
        val r = mo(); val id = r.newDraft(); r.attach(id, uri(pdf(4))).getOrThrow(); r.save(id, "", ""); val a = r.dao.get(id)!!.files.single()
        repeat(2) { runCatching { Reader(r) { f, n, w -> if (n == 1) throw CancellationException("chết") else Pdf.render(f, n, w) }.drain() } }
        Reader(r).drain(); assertEquals(listOf(1), r.dao.pagesOf(a.id).filter { it.state == "failed" }.map { it.page }); assertEquals(3, r.search("503").hits.single().page)
    }
    @Test fun pdfCoMatKhauNoiRo() = runBlocking {
        val r = mo(); val f = nguon("khoa.pdf").apply { writeBytes(android.util.Base64.decode(PDF_KHOA, 0)) }; val id = r.newDraft(); r.attach(id, uri(f)).getOrThrow(); r.save(id, "", ""); Reader(r).drain()
        val a = r.dao.get(id)!!.files.single(); assertEquals("failed", a.textState); assertTrue(a.textError!!, a.textError!!.contains("mật khẩu")); assertTrue(r.files.file(a.sha256).exists())
    }

    // ---- P1: nút của lần nhắc cũ
    @Test fun nutThongBaoCuKhongDungKyMoi() = runBlocking {
        sh("pm grant ${c.packageName} android.permission.POST_NOTIFICATIONS")
        val r = app.repo; val id = r.newDraft(); r.save(id, "", "nhắc lặp"); val now = System.currentTimeMillis(); val nm = app.getSystemService(NotificationManager::class.java)
        r.remind(id, Plan(now + 60_000, Repeat.DAY, now + 60_000)); app.remind.sync(id, now + 61_000); delay(400)
        val cu = nm.activeNotifications.first { it.tag == id }.notification.actions.first { it.title == "Đã xem" }.actionIntent
        app.remind.seen(id); app.remind.sync(id, now + 60_000 + 86_401_000); delay(400)
        val truoc = r.dao.get(id)!!.reminder!!; assertTrue(truoc.due)
        cu.send(); delay(1500)
        assertEquals("bấm nút cũ không được tắt kỳ mới", truoc, r.dao.get(id)!!.reminder)
        nm.activeNotifications.first { it.tag == id }.notification.actions.first { it.title == "Nhắc sau 1 giờ" }.actionIntent.send(); delay(1500)
        val sau = r.dao.get(id)!!.reminder!!; assertFalse(sau.due); assertNotNull(sau.snooze); assertEquals(truoc.base, sau.base); assertEquals(truoc.at, sau.at)
        r.purge(id)
    }

    // ---- P1: ghi âm
    private suspend fun cho(p: RecPhase) = withTimeout(20_000) { app.rec.first { it.phase == p } }
    private fun tho(id: String) = File(RecordService.dir(app), "$id.aac")
    @Test fun ghiAmDungTuThongBaoKhoaManHinhVaCuocGoi() = runBlocking {
        listOf("RECORD_AUDIO", "POST_NOTIFICATIONS").forEach { sh("pm grant ${c.packageName} android.permission.$it") }
        val id = "tb${System.nanoTime()}"; val nm = app.getSystemService(NotificationManager::class.java); val that = app.inCall
        try { ActivityScenario.launch(MainActivity::class.java).use {
            RecordService.send(app, RecordService.START, id); cho(RecPhase.RECORDING); sh("input keyevent 223"); delay(3000)
            assertTrue("tắt màn hình vẫn phải ghi", app.rec.value.ms > 2500); sh("input keyevent 224"); sh("wm dismiss-keyguard")
            app.inCall = { true }; cho(RecPhase.PAUSED); assertTrue(app.rec.value.message!!.contains("cuộc gọi")); val luc = app.rec.value.ms; delay(1000); assertEquals(luc, app.rec.value.ms)
            app.inCall = { false }; RecordService.send(app, RecordService.RESUME); cho(RecPhase.RECORDING); delay(800)
            val tho = tho(id).readBytes()
            nm.activeNotifications.first { it.id == 2 }.notification.actions.first { it.title == "Dừng" }.actionIntent.send(); cho(RecPhase.DONE)
            // App chết sau khi đã vào ghi nhớ nhưng trước khi xóa tệp thô: tệp thô còn nằm lại.
            repeat(3) { tho(id).writeBytes(tho); RecordService.recover(app) }
        } } finally { app.inCall = that; sh("input keyevent 224") }
        assertEquals("phục hồi nhiều lần vẫn chỉ một bản", 1, app.repo.dao.get(id)!!.files.size); assertFalse(tho(id).exists()); assertEquals(0, app.rawCount.value)
        app.repo.purge(id)
    }
    @Test fun ghiAmThieuDungLuongGiuTepGoc() = runBlocking {
        sh("pm grant ${c.packageName} android.permission.RECORD_AUDIO"); val id = "het${System.nanoTime()}"; val that = app.repo.files.free
        try { ActivityScenario.launch(MainActivity::class.java).use {
            RecordService.send(app, RecordService.START, id); cho(RecPhase.RECORDING); delay(1500); app.repo.files.free = { 1000 }
            RecordService.send(app, RecordService.STOP); cho(RecPhase.FAILED)
        } } finally { app.repo.files.free = that }
        assertTrue(tho(id).length() > 1000); assertTrue(app.rec.value.message!!.contains("Bản ghi gốc vẫn còn")); assertEquals(1, app.rawCount.value)
        val ok = CompletableDeferred<Boolean>(); app.retryRaw { ok.complete(it) }; assertTrue(ok.await()); assertFalse(tho(id).exists()); assertEquals(1, app.repo.dao.get(id)!!.files.size); app.repo.purge(id)
    }
}
