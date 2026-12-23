package vn.tomtom.nhonhanh

import android.app.Application
import android.media.AudioManager
import android.net.Uri
import kotlinx.coroutines.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import vn.tomtom.nhonhanh.data.Backup
import vn.tomtom.nhonhanh.data.Db
import vn.tomtom.nhonhanh.data.Place
import vn.tomtom.nhonhanh.data.FileStore
import vn.tomtom.nhonhanh.data.Repo

class App : Application() {
    /** Việc lưu chạy ở đây để không bị hủy khi màn hình đóng. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** Khác null: dữ liệu chưa sẵn sàng. Mọi lối vào phải dừng lại, không mở và không tạo cơ sở dữ liệu mới. */
    var broken: String? = null
        private set

    /** Kết quả lần đổi sổ vừa rồi, sau khi đã băm lại toàn bộ tệp. */
    val swapNews = MutableStateFlow<String?>(null)
    private suspend fun confirm() {
        val (ok, text) = backup.swap.result() ?: return
        if (!ok) { swapNews.value = text; return }
        val bad = repo.dao.allSha().count { s -> repo.files.file(s).let { !it.exists() || vn.tomtom.nhonhanh.data.Book.sha(it) != s } }
        swapNews.value = text + if (bad == 0) " Đã kiểm lại từng tệp, tất cả khớp." else " Có $bad tệp thiếu hoặc không khớp mã băm. Có thể vào Sao lưu và khôi phục để quay lại sổ trước."
    }

    /** Lý do chưa được sao lưu hay đổi sổ lúc này; null là được. */
    suspend fun busy(forBackup: Boolean): String? = when {
        rec.value.phase in setOf(RecPhase.RECORDING, RecPhase.PAUSED, RecPhase.SAVING) -> "Đang ghi âm. Hãy bấm Dừng rồi thử lại."
        repo.dao.waitingCount() > 0 -> "Đang chép tệp vào ghi nhớ. Đợi chép xong rồi thử lại."
        forBackup && rawCount.value > 0 -> "Còn ${rawCount.value} bản ghi âm chưa cất vào ghi nhớ nên bản sao lưu sẽ thiếu. Bấm Thử lại ở Tổng quan trước."
        else -> null
    }

    private val db by lazy { Db.open(this) }
    val repo: Repo by lazy { Repo(db, FileStore(this), { remind.sync(it) }, { read() }) }
    val lock by lazy { Lock(this) }
    val backup by lazy { Backup(this, Place(getDatabasePath("nhonhanh.db"), java.io.File(filesDir, "blob"), java.io.File(filesDir, "restore"), java.io.File(filesDir, "rec"))) }
    val backupJob by lazy { vn.tomtom.nhonhanh.ui.BackupJob(this) }
    val reader by lazy { Reader(repo) }
    val remind by lazy { Remind(this) }
    private val watch = object : androidx.room.InvalidationTracker.Observer(arrayOf("note", "attachment", "reminder")) { override fun onInvalidated(tables: Set<String>) = Widgets.refresh(this@App) }

    /** Mở lại app bằng tiến trình mới để dữ liệu vừa khôi phục được nạp từ đầu. */
    fun restart() {
        startActivity(android.content.Intent.makeRestartActivityTask(android.content.ComponentName(this, MainActivity::class.java)))
        Runtime.getRuntime().exit(0)
    }
    val rec = MutableStateFlow(Rec())

    /** Số bản ghi âm gốc chưa đưa được vào ghi nhớ. */
    val rawCount = MutableStateFlow(0)
    fun countRaw() { rawCount.value = RecordService.dir(this).listFiles()?.count { it.name.endsWith(".aac") && it.name.removeSuffix(".aac") != rec.value.takeIf { r -> r.phase in setOf(RecPhase.RECORDING, RecPhase.PAUSED, RecPhase.SAVING) }?.noteId } ?: 0 }

    /** Đưa lại các bản ghi gốc còn sót. done nhận true nếu bản vừa ghi đã vào ghi nhớ. */
    fun retryRaw(done: (Boolean) -> Unit = {}) {
        val id = rec.value.noteId
        val had = id != null && java.io.File(RecordService.dir(this), "$id.aac").exists()
        if (rec.value.phase == RecPhase.FAILED) rec.value = Rec()
        scope.launch { RecordService.recover(this@App); val ok = had && repo.dao.session(id!!) != null; withContext(Dispatchers.Main) { done(ok) } }
    }

    /** Tách ra để bài thử giả lập được cuộc gọi. */
    var inCall: (AudioManager) -> Boolean = { it.mode == AudioManager.MODE_IN_CALL || it.mode == AudioManager.MODE_IN_COMMUNICATION }

    override fun onCreate() {
        super.onCreate()
        // Phải xong trước khi bất cứ ai mở cơ sở dữ liệu.
        if (BuildConfig.DEBUG) backup.swap.hook = { at -> java.io.File(filesDir, "ngat-o").let { if (it.exists() && it.readText() == at) { it.delete(); android.os.Process.killProcess(android.os.Process.myPid()); Thread.sleep(5000) } } }
        broken = runCatching { backup.swap.resume() }.getOrElse { "Chưa mở được dữ liệu (${it.message})." }
        registerActivityLifecycleCallbacks(lock)
        if (broken != null) return
        scope.launch(Dispatchers.IO) { runCatching { backup.swap.tidy() }; confirm() }
        remind.channel()
        scope.launch { runCatching { db.invalidationTracker.addObserver(watch) } }
        scope.launch {
            runCatching { remind.syncAll() }
            runCatching { repo.copyWaiting() }
            runCatching { RecordService.recover(this@App) }
            read()
            delay(5000)
            runCatching { repo.sweep() }
        }
    }

    private var reading: Job? = null
    fun stopReading() { reading?.cancel() }

    /** Đọc chữ ngay nếu app đang mở, đồng thời nhờ hệ thống đọc nốt nếu app bị đóng. */
    fun read() {
        val before = reading
        reading = scope.launch {
            before?.join()
            if (repo.dao.nextPending() == null) return@launch
            runCatching { ReadJob.schedule(this@App) }
            runCatching { reader.drain() }
        }
    }

    /** Ghi sổ xong mới chép; app bị dừng lúc nào thì sổ cũng còn. */
    fun import(noteId: String, uris: List<Uri>, source: String = "", title: String = "", body: String = "") {
        scope.launch { repo.receive(noteId, uris, source, title, body); repo.copyWaiting() }
    }
}
