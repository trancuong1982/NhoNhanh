package vn.tomtom.nhonhanh

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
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
import java.io.*
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Tranh chấp thật quanh lúc xác nhận thay sổ: nhiều luồng ghi, chia sẻ, widget, nhắc việc, chữ đang gõ. Chỉ bước khởi động lại tiến trình được thay bằng cờ. */
@RunWith(AndroidJUnit4::class)
class DoiSoTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private val goc = File(app.cacheDir, "doiso-${System.nanoTime()}").apply { mkdirs() }
    private val that = Place(app.getDatabasePath("nhonhanh.db"), File(app.filesDir, "blob"), File(app.filesDir, "restore"), File(app.filesDir, "rec"))
    private val cu = app.restart
    private val khoiDong = CountDownLatch(1)
    @Before fun sach() { runBlocking { don() }; app.restart = { khoiDong.countDown() } }
    @After fun tra() { app.restart = cu; File(that.work, "nhat-ky.json").delete(); app.resume(); app.backup.cancel(); app.backupJob.state.value = ""; runBlocking { don() }; goc.deleteRecursively() }
    private suspend fun don() { app.repo.dao.drafts().first().forEach { app.repo.discard(it.note.id) }; app.repo.dao.active().first().forEach { app.repo.purge(it.note.id) } }
    private fun doi(gi: String, ms: Long = 15_000, f: () -> Boolean) { val t = System.currentTimeMillis(); while (!f()) { if (System.currentTimeMillis() - t > ms) fail("chờ mãi: $gi, trạng thái ${app.backupJob.state.value}, cửa sổ trên cùng: ${ins.uiAutomation.rootInActiveWindow?.let { r -> "${r.packageName} " + chuTren(r).take(8) }}"); Thread.sleep(20) } }
    private fun tep(ten: String, b: ByteArray): Uri = FileProvider.getUriForFile(app, "${app.packageName}.files", File(File(app.cacheDir, "cam").apply { mkdirs() }, ten).apply { writeBytes(b) })
    private fun soB(): ByteArray = runBlocking { val d = File(goc, "b${System.nanoTime()}").apply { mkdirs() }; val p = Place(File(d, "b.db"), File(d, "blob"), File(d, "restore")); val db = Db.open(app, p.db.path); val r = Repo(db, FileStore(app, d)); r.save(r.newDraft(), "", "chỉ có trong sổ B"); ByteArrayOutputStream().also { Backup(app, p).export(r, it, null) }.toByteArray().also { db.close() } }
    private fun bam(m: Manifest?) = ins.runOnMainSync { app.backupJob.state.value = ""; app.backupJob.change(m) }
    private fun chia(t: String) = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t).setClass(app, ShareActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    private fun o(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? { if (n == null) return null; if (n.isEditable) return n; for (i in 0 until n.childCount) o(n.getChild(i))?.let { return it }; return null }
    private fun chuTren(n: AccessibilityNodeInfo?): List<String> = if (n == null) emptyList() else listOfNotNull(n.text?.toString()) + (0 until n.childCount).flatMap { chuTren(n.getChild(it)) }
    private fun chep(): Place { val d = File(goc, "chep${System.nanoTime()}").apply { mkdirs() }; for (s in listOf("", "-wal")) File(that.db.path + s).let { if (it.exists()) it.copyTo(File(d, "nhonhanh.db$s")) }; that.blobs.takeIf { it.exists() }?.copyRecursively(File(d, "blob")); that.work.copyRecursively(File(d, "restore")); return Place(File(d, "nhonhanh.db"), File(d, "blob"), File(d, "restore"), File(d, "rec")) }
    private fun chu(p: Place) = Db.open(app, p.db.path).let { db -> try { runBlocking { (db.dao().active().first() + db.dao().drafts().first()).map { it.note.body } } } finally { db.close() } }

    @Test fun chenNgangKhiXacNhanKhongLanHaiSo() {
        val nhac = runBlocking { app.repo.save(app.repo.newDraft(), "", "ghi nhớ sổ A có nhắc")!!.also { val t = System.currentTimeMillis() + 400; app.repo.remind(it, Plan(t, Repeat.DAY, t)) } }
        ActivityScenario.launch<ShareActivity>(chia("mở đầu")).use { s ->
            lateinit var n: AccessibilityNodeInfo; doi("ô nhập", 30_000) { o(ins.uiAutomation.tren())?.also { n = it } != null }; Thread.sleep(600)
            val m = app.backup.prepare(soB().inputStream(), null)
            n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "chữ gõ sát lúc thay sổ") }); Thread.sleep(60)
            bam(m); assertTrue(app.changing.value)
            val baoXong = Collections.synchronizedList(ArrayList<String>()); var dung = false
            val luong = List(4) { k -> thread(isDaemon = true) { runBlocking { var i = 0; while (!dung) { val t = "chen $k.${i++}"; if (app.repo.save(app.repo.newDraft(), "", t) != null) baoXong += t } } } } +
                thread(isDaemon = true) { while (!dung) { app.sendBroadcast(Intent(app, RemindReceiver::class.java).setAction(Remind.FIRE).setData(Uri.parse("nhonhanh://nhac/$nhac"))); Widgets.refresh(app, 0); app.read(); Thread.sleep(15) } }
            // Chia sẻ mới từ app khác và Back đúng lúc này.
            app.startActivity(chia("chia sẻ lúc đang thay sổ")); ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            assertTrue("không tới được bước mở lại app: ${app.backupJob.state.value}", khoiDong.await(40, TimeUnit.SECONDS))
            assertTrue(app.changing.value); assertTrue(File(that.work, "nhat-ky.json").exists())
            fun dau() = listOf("", "-wal").map { File(that.db.path + it).let { f -> if (f.exists()) Book.sha(f) else "" } }
            val luc = dau(); Thread.sleep(1500); assertEquals("còn thao tác ghi sau khi đã chốt đổi sổ", luc, dau())
            // Bấm xác nhận lần hai không tạo lần đổi thứ hai.
            val nk = File(that.work, "nhat-ky.json").readText(); bam(null); Thread.sleep(300); assertEquals(nk, File(that.work, "nhat-ky.json").readText())
            val xong = synchronized(baoXong) { baoXong.toList() }
            // Chạy nốt đúng những gì app làm ở lần mở kế tiếp, trên bản chép nguyên trạng đĩa.
            val p = chep(); val b = Backup(app, p); val ma0 = b.swap.current; assertNull(b.swap.resume()); assertTrue(b.swap.result()!!.first); assertEquals(listOf("chỉ có trong sổ B"), chu(p))
            // Kết quả gắn với đúng phiên, có số liệu sổ trước, và còn nguyên qua các lần mở app cho tới khi người dùng bấm Đóng.
            val tin = b.swap.news()!!; val ma1 = b.swap.current; assertNotEquals(ma0, ma1); assertEquals(ma1, tin.id); assertNull("chưa băm lại thì không được nói đã kiểm", tin.bad); assertTrue(tin.text, "Sổ trước đó có" in tin.text); b.swap.verified(0); assertEquals(0, Backup(app, p).swap.news()!!.bad); assertEquals(ma1, Backup(app, p).swap.news()!!.id)
            b.undo(); assertEquals("chưa đổi xong thì mã sổ chưa đổi", ma1, b.swap.current); assertNull(Backup(app, p).swap.resume()); assertNotEquals(ma1, b.swap.current); val a = chu(p)
            assertTrue("mất chữ đang gõ: $a", "chữ gõ sát lúc thay sổ" in a); assertTrue("đã báo lưu mà không có trong sổ cũ", a.containsAll(xong)); assertFalse("nhận chia sẻ khi đang thay sổ", a.any { "chia sẻ lúc đang" in it }); assertTrue("ghi nhớ sổ A có nhắc" in a)
            android.util.Log.i("NNDO", "CHEN NGANG: ${xong.size} viec bao xong truoc luc chot, deu con du")
            dung = true; File(that.work, "nhat-ky.json").delete(); app.resume(); luong.forEach { it.join(10_000) }; assertTrue(luong.none { it.isAlive })
        }
    }

    @Test fun dangChepTepThiTuChoiVaChepTiep() {
        val m = app.backup.prepare(soB().inputStream(), null); val id = "chep-${System.nanoTime()}"
        val giu = CountDownLatch(1); val vao = CountDownLatch(1); val t = thread { runBlocking { app.repo.freeze { vao.countDown(); giu.await(20, TimeUnit.SECONDS) }; app.repo.thaw() } }; vao.await()
        ins.runOnMainSync { app.import(id, listOf(tep("dang chep.png", Mau.anh(8)))) }; Thread.sleep(100); bam(m); giu.countDown(); t.join()
        // Hoặc từ chối vì còn tệp chưa chép, hoặc chép xong hẳn rồi mới đổi. Không được đổi khi tệp còn dở.
        doi("có kết luận") { khoiDong.count == 0L || "Chưa đổi được" in app.backupJob.state.value.toString() }
        if (khoiDong.count == 0L) assertEquals(0, app.repo.waitingNow()) else { assertFalse(app.changing.value); assertFalse(File(that.work, "nhat-ky.json").exists()) }
        File(that.work, "nhat-ky.json").delete(); app.resume()
        doi("tệp vào đủ") { runBlocking { app.repo.dao.get(id)?.files?.size == 1 } }
    }

    /** Chen chia sẻ, widget, thông báo và nút của lời nhắc đúng từng mốc của một lần đổi sổ. */
    @Test fun chenDungTungMocDoiSo() {
        // Như thật: người dùng xác nhận trong app, nên màn chính đang mở phía sau.
        ActivityScenario.launch(MainActivity::class.java).use {
        val nhac = runBlocking { app.repo.save(app.repo.newDraft(), "", "ghi nhớ sổ A")!! }; val h = android.os.Handler(android.os.Looper.getMainLooper())
        for (moc in listOf("xac-nhan", "cat-chu-dang-go", "truoc-dong-van", "da-dong-van", "da-ghi-nhat-ky", "mo-lai")) {
            val thuTu = Collections.synchronizedList(ArrayList<String>()); val xong = CountDownLatch(1); app.restart = { xong.countDown() }; var dung = 0L; var thay = false
            val m = app.backup.prepare(soB().inputStream(), null)
            app.at = { s -> thuTu += s; if (s == moc) {
                // Màn cấu hình widget và lệnh mở ghi nhớ trước, chia sẻ sau cùng, để màn chia sẻ là màn người dùng đang nhìn.
                app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("nhonhanh://nhac/$nhac"), app, WidgetSetup::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("nhonhanh://nhac/$nhac"), app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)); Thread.sleep(400)
                app.startActivity(chia("chen ở mốc $moc").addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK)); app.sendBroadcast(Intent(app, RemindReceiver::class.java).setAction(Remind.SEEN).setData(Uri.parse("nhonhanh://nhac/$nhac"))); Widgets.refresh(app, 0)
                val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < 15_000 && !thay) { val a = System.currentTimeMillis(); val n = CountDownLatch(1); h.post { n.countDown() }; n.await(10, TimeUnit.SECONDS); dung = maxOf(dung, System.currentTimeMillis() - a); thay = chuTren(ins.uiAutomation.tren()).any { "Chưa nhận nội dung này" in it }; Thread.sleep(40) }
            } }
            try {
                bam(m); assertTrue("$moc: không tới bước mở lại, ${app.backupJob.state.value}, thứ tự $thuTu", xong.await(60, TimeUnit.SECONDS)); assertTrue("$moc: chia sẻ không được báo từ chối, thứ tự $thuTu, trên cùng ${chuTren(ins.uiAutomation.tren()).take(8)}", thay); assertTrue("$moc: luồng chính đứng $dung ms", dung < 3000)
                assertEquals(listOf("xac-nhan", "cat-chu-dang-go", "truoc-dong-van", "da-dong-van", "da-ghi-nhat-ky", "mo-lai"), thuTu.filter { !it.startsWith("chia-se") }); assertEquals(1, thuTu.count { it == "chia-se-refused" })
                val p = chep(); val b = Backup(app, p); assertNull(b.swap.resume()); assertEquals(listOf("chỉ có trong sổ B"), chu(p)); b.undo(); assertNull(Backup(app, p).swap.resume()); assertEquals("$moc: sổ cũ lẫn nội dung chen", listOf("ghi nhớ sổ A"), chu(p))
                android.util.Log.i("NNDO", "MOC $moc: $thuTu, luong chinh cham nhat ${dung}ms")
            } finally { app.at = {}; ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); File(that.work, "nhat-ky.json").delete(); app.resume(); app.backup.cancel(); Thread.sleep(300) }
        }
    } }
    private fun thay(s: String) = doi("thấy '$s'") { chuTren(ins.uiAutomation.tren()).any { s in it } }
    /** Tiến trình mới đã lên nhưng còn đang băm từng tệp: chia sẻ phải đợi, xong mới nhận, và nói rõ là vào dữ liệu mới. */
    @Test fun chiaSeLucDangKiemTungTepThiDoi() {
        app.settling.value = true
        try { ActivityScenario.launch<ShareActivity>(chia("chia sẻ lúc đang kiểm")).use {
            thay("Đang kiểm dữ liệu vừa thay"); Thread.sleep(500); assertTrue(runBlocking { app.repo.dao.drafts().first() }.isEmpty()); app.swapNews.value = "Đã khôi phục"; app.settling.value = false
            thay("được lưu vào dữ liệu mới"); doi("nhận") { runBlocking { app.repo.dao.drafts().first() }.map { it.note.body } == listOf("chia sẻ lúc đang kiểm") }; assertNotNull("kết quả khôi phục bị mất vì màn chia sẻ", app.swapNews.value)
        } } finally { app.settling.value = false; app.swapNews.value = null }
    }
    /** Android dựng lại màn chia sẻ cũ sau khi sổ đã đổi: không dùng tiếp nháp của sổ trước, không tự nhận lại. */
    @Test fun manChiaSeCuaSoTruocKhongDungTiep() {
        val cuBook = app.book; val cb = object : android.app.Application.ActivityLifecycleCallbacks { override fun onActivityDestroyed(a: android.app.Activity) { app.book = "so-khac" }
            override fun onActivityCreated(a: android.app.Activity, b: Bundle?) {} ; override fun onActivityStarted(a: android.app.Activity) {} ; override fun onActivityResumed(a: android.app.Activity) {} ; override fun onActivityPaused(a: android.app.Activity) {} ; override fun onActivityStopped(a: android.app.Activity) {} ; override fun onActivitySaveInstanceState(a: android.app.Activity, b: Bundle) {} }
        try { ActivityScenario.launch<ShareActivity>(chia("thuộc sổ trước")).use { s -> thay("thuộc sổ trước"); app.registerActivityLifecycleCallbacks(cb); s.recreate(); app.unregisterActivityLifecycleCallbacks(cb); thay("Dữ liệu vừa được thay"); assertEquals(1, runBlocking { app.repo.dao.drafts().first() }.size) } } finally { app.unregisterActivityLifecycleCallbacks(cb); app.book = cuBook }
    }

    @Test fun dangGhiAmThiTuChoiVaMoiThuChayTiep() {
        val m = app.backup.prepare(soB().inputStream(), null)
        app.rec.value = Rec(RecPhase.RECORDING, "gia"); try { bam(m); doi("từ chối") { "Đang ghi âm" in app.backupJob.state.value.toString() } } finally { app.rec.value = Rec() }
        doi("mở lại") { !app.changing.value }; assertEquals(1L, khoiDong.count); assertFalse(File(that.work, "nhat-ky.json").exists())
        runBlocking { val id = app.repo.save(app.repo.newDraft(), "", "vẫn ghi được")!!; assertEquals("vẫn ghi được", app.repo.dao.get(id)!!.note.body) }
    }
}
