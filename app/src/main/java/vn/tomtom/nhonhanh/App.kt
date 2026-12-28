package vn.tomtom.nhonhanh

import android.app.Application
import android.media.AudioManager
import android.net.Uri
import kotlinx.coroutines.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import vn.tomtom.nhonhanh.data.Backup
import vn.tomtom.nhonhanh.data.Db
import vn.tomtom.nhonhanh.data.Place
import vn.tomtom.nhonhanh.data.FileStore
import vn.tomtom.nhonhanh.data.Repo

/** NOFILES: nháp chỉ có tệp mà không tệp nào chép được, nên chưa lưu và chưa hẹn gì. */
enum class SaveState { SAVING, DONE, EMPTY, FAILED, NOFILES }

/** Một lần bấm Lưu: mang số riêng và giữ đúng nội dung tại lúc bấm. Sống ngoài màn hình nên màn nào đang mở cũng không ảnh hưởng. */
data class SaveOp(val no: Long, val draft: String, val title: String, val body: String, val tags: String, val shared: Boolean, val state: SaveState = SaveState.SAVING, val saved: String? = null, val fields: Map<String, String>? = null,
    /** Lịch nhắc chọn cùng lúc với bấm Lưu & nhắc. Đi theo lần lưu này để lưu hỏng rồi thử lại vẫn còn. */
    val plan: vn.tomtom.nhonhanh.core.Plan? = null,
    /** Chế độ lưu chọn cùng lúc đó; null là theo nháp. */
    val temp: Boolean? = null) {
    val busy get() = state == SaveState.SAVING || state == SaveState.DONE
}

class App : Application() {
    /** Việc lưu chạy ở đây để không bị hủy khi màn hình đóng. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** Khác null: dữ liệu chưa sẵn sàng. Mọi lối vào phải dừng lại, không mở và không tạo cơ sở dữ liệu mới. */
    var broken: String? = null
        private set

    /** Kết quả lần đổi sổ vừa rồi, sau khi đã băm lại toàn bộ tệp. */
    val swapNews = MutableStateFlow<String?>(null)
    /** Vừa đổi sổ xong nhưng còn đang băm lại từng tệp. Nội dung chia sẻ tới lúc này phải đợi. */
    val settling = MutableStateFlow(false)
    /** Mã của sổ đang dùng. Màn hình giữ lại từ sổ khác thì không được dùng tiếp. */
    var book = ""
        internal set
    private suspend fun confirm() {
        val n = backup.swap.news() ?: return
        if (!n.ok) { swapNews.value = n.text; return }
        // Đã kiểm ở lần mở trước mà người dùng chưa bấm Đóng: báo lại đúng kết quả đó, không băm lại.
        val bad = n.bad ?: repo.dao.allSha().count { s -> repo.files.file(s).let { !it.exists() || vn.tomtom.nhonhanh.data.Book.sha(it) != s } && repo.dao.refs(s) > 0 }.also { backup.swap.verified(it); mark("da-kiem-tung-tep") }
        swapNews.value = n.text + if (bad == 0) " Đã kiểm lại từng tệp, tất cả khớp." else " Có $bad tệp thiếu hoặc không khớp mã băm. Có thể vào Sao lưu và khôi phục để quay lại sổ trước."
    }

    /** Lý do chưa được sao lưu hay đổi sổ lúc này; null là được. */
    suspend fun busy(forBackup: Boolean): String? = when {
        rec.value.phase in setOf(RecPhase.RECORDING, RecPhase.PAUSED, RecPhase.SAVING) -> "Đang ghi âm. Hãy bấm Dừng rồi thử lại."
        repo.dao.waitingCount() > 0 -> "Đang chép tệp vào ghi nhớ. Đợi chép xong rồi thử lại."
        forBackup && rawCount.value > 0 -> "Còn ${rawCount.value} bản ghi âm chưa cất vào ghi nhớ nên bản sao lưu sẽ thiếu. Bấm Thử lại ở Tổng quan trước."
        else -> null
    }

    val prefs by lazy { Prefs(this) }
    val update by lazy { Update(this, scope) }

    // ---- Đổi sổ ----

    /** true từ lúc người dùng xác nhận thay sổ cho tới khi app mở lại (hoặc đổi không được). Mọi màn hình phủ hộp chờ, mọi lối vào từ chối việc mới. */
    val changing = MutableStateFlow(false)
    /** Màn hình đang có chữ chưa lưu đăng ký ở đây. Chỉ dùng trên luồng chính. */
    val flushers = LinkedHashSet<() -> Unit>()
    private val writes = java.util.concurrent.ConcurrentHashMap.newKeySet<Job>()
    /** Ghi chữ đang gõ vào nháp. Đổi sổ sẽ đợi hết các việc này rồi mới đóng van. */
    fun write(f: suspend () -> Unit): Job = scope.launch(start = CoroutineStart.LAZY) { f() }.also { j -> writes += j; j.invokeOnCompletion { writes -= j }; j.start() }

    /** Mốc của một lần đổi sổ. Chỉ ghi tên mốc, không ghi nội dung. Bài thử gắn vào đây để chen thao tác đúng chỗ. */
    var at: (String) -> Unit = {}
    fun mark(s: String) { android.util.Log.i("NhoNhanh", "DOI SO $s"); at(s) }

    // ---- Lưu ----

    val saves = MutableStateFlow<Map<String, SaveOp>>(emptyMap())
    private val count = java.util.concurrent.atomic.AtomicLong()
    /** Trả về false nếu nháp này đang được lưu: bấm đôi không tạo lần lưu thứ hai. */
    fun save(draft: String, title: String, body: String, tags: String, shared: Boolean = false, fields: Map<String, String>? = null, taken: Map<String, vn.tomtom.nhonhanh.core.Fact> = emptyMap(), plan: vn.tomtom.nhonhanh.core.Plan? = null, temp: Boolean? = null): Boolean {
        val op = SaveOp(count.incrementAndGet(), draft, title, body, tags, shared, fields = fields, plan = plan, temp = temp); var mine = false
        saves.update { m -> mine = m[draft]?.busy != true; if (mine) m + (draft to op) else m }
        if (!mine) return false
        scope.launch {
            // Cất chữ vào nháp trước, để lưu hỏng thì nội dung vẫn nằm trong nháp.
            val kept = runCatching { repo.typing(draft, title, body, tags, fields, taken) }
            // Giờ nhắc cũng cất vào nháp trước: lưu hỏng, màn hình bị dựng lại hay app bị tắt thì mở nháp ra vẫn thấy. Lịch của nháp không bao giờ được hẹn.
            if (plan != null) runCatching { repo.remind(draft, plan, temp) }
            // Nháp chỉ có tệp thì đợi biết chắc có tệp vào được rồi mới lưu, để không báo đã lưu và hẹn nhắc cho một ghi nhớ rỗng.
            val none = kept.mapCatching { repo.noFileCame(draft, body, fields) }
            val r = none.mapCatching { if (it) null else repo.save(draft, title, body, tags, fields, taken, plan, temp) }
            val id = r.getOrNull()
            val end = if (r.isFailure) SaveState.FAILED else if (none.getOrNull() == true) SaveState.NOFILES else if (id == null) SaveState.EMPTY else SaveState.DONE
            if (end == SaveState.EMPTY && plan != null) runCatching { repo.remind(draft, null, temp?.let { false }) }
            saves.update { m -> if (m[draft]?.no == op.no) m + (draft to op.copy(state = end, saved = id)) else m }
        }
        return true
    }
    /** Nhận kết quả của một lần lưu. Chỉ một nơi nhận được, nên không báo hay chuyển màn hai lần. */
    fun take(op: SaveOp): Boolean { var got = false; saves.update { m -> got = m[op.draft]?.no == op.no; if (got) m - op.draft else m }; return got }

    private val importing = java.util.concurrent.atomic.AtomicInteger()

    /** Đưa cả app về trạng thái đứng yên. Xong bước này không còn thao tác nào ghi được vào sổ cho tới khi gọi resume. */
    suspend fun quiet() {
        delay(150)   // cho hộp chờ kịp phủ lên màn hình
        mark("cat-chu-dang-go")
        withContext(Dispatchers.Main) { flushers.toList().forEach { it() } }
        withTimeoutOrNull(20_000) { writes.toList().joinAll(); saves.first { m -> m.values.none { it.state == SaveState.SAVING } } } ?: throw vn.tomtom.nhonhanh.data.BackupError("App đang ghi dở một việc lớn. Đợi một lát rồi thử lại")
        fun recording() = rec.value.phase in setOf(RecPhase.RECORDING, RecPhase.PAUSED, RecPhase.SAVING)
        busy(false)?.let { throw vn.tomtom.nhonhanh.data.BackupError(it) }
        mark("truoc-dong-van")
        if (!repo.seal(20_000)) throw vn.tomtom.nhonhanh.data.BackupError("App đang ghi dở một việc lớn. Đợi một lát rồi thử lại")
        mark("da-dong-van")
        // Có việc chen vào giữa hai lần kiểm thì thôi, không đổi: tệp vừa nhận mà chưa chép xong sẽ mất quyền đọc khi app mở lại.
        if (importing.get() > 0 || repo.waitingNow() > 0) throw vn.tomtom.nhonhanh.data.BackupError("Đang chép tệp vào ghi nhớ. Đợi chép xong rồi thử lại")
        if (recording()) throw vn.tomtom.nhonhanh.data.BackupError("Đang ghi âm. Hãy bấm Dừng rồi thử lại")
    }
    fun resume() { repo.unseal(); changing.value = false; scope.launch { runCatching { remind.syncAll() }; Widgets.refresh(this@App, 0) } }

    private val db by lazy { Db.open(this, valve = vn.tomtom.nhonhanh.data.Valve()) }
    val repo: Repo by lazy { Repo(db, FileStore(this), { remind.sync(it) }, { read() }) }
    val lock by lazy { Lock(this) }
    val backup by lazy { Backup(this, Place(getDatabasePath("nhonhanh.db"), java.io.File(filesDir, "blob"), java.io.File(filesDir, "restore"), java.io.File(filesDir, "rec"))) }
    val backupJob by lazy { vn.tomtom.nhonhanh.ui.BackupJob(this) }
    val reader by lazy { Reader(repo) }
    val remind by lazy { Remind(this) }
    private val watch = object : androidx.room.InvalidationTracker.Observer(arrayOf("note", "attachment", "reminder")) { override fun onInvalidated(tables: Set<String>) = Widgets.refresh(this@App) }

    /** Mở lại app bằng tiến trình mới để dữ liệu vừa khôi phục được nạp từ đầu. Là biến để bài thử dừng lại được ở đây. */
    var restart: () -> Unit = { Reopen.go(this) }
    val rec = MutableStateFlow(Rec())
    /** Nhãn gợi ý đã tính của các ảnh chưa đặt tên, để cuộn danh sách không nháy tên. Chỉ nằm trong bộ nhớ. */
    val labels = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Số bản ghi âm gốc chưa đưa được vào ghi nhớ. */
    val rawCount = MutableStateFlow(0)
    fun countRaw() { rawCount.value = RecordService.dir(this).listFiles()?.count { it.name.endsWith(".aac") && it.name.removeSuffix(".aac") != rec.value.takeIf { r -> r.phase in setOf(RecPhase.RECORDING, RecPhase.PAUSED, RecPhase.SAVING) }?.noteId } ?: 0 }

    /** Đưa lại các bản ghi gốc còn sót. done nhận true nếu bản vừa ghi đã vào ghi nhớ. */
    fun retryRaw(done: (Boolean) -> Unit = {}) {
        val id = rec.value.noteId
        val had = id != null && java.io.File(RecordService.dir(this), "$id.aac").exists()
        if (rec.value.phase == RecPhase.FAILED) rec.value = Rec()
        scope.launch { runCatching { RecordService.recover(this@App) }; val ok = had && runCatching { repo.dao.session(id!!) != null }.getOrDefault(false); withContext(Dispatchers.Main) { done(ok) } }
    }

    /** Thử lại mà vẫn chưa cất được: giữ nguyên bản gốc và báo lại. false nếu không còn bản gốc nào. */
    fun failedAgain(id: String): Boolean {
        if (!java.io.File(RecordService.dir(this), "$id.aac").exists()) return false
        rec.value = Rec(RecPhase.FAILED, id, message = "Vẫn chưa cất được, có thể máy còn thiếu dung lượng. Bản ghi gốc vẫn còn, bấm Thử lại sau khi dọn máy."); return true
    }

    /** Tách ra để bài thử giả lập được cuộc gọi. */
    var inCall: (AudioManager) -> Boolean = { it.mode == AudioManager.MODE_IN_CALL || it.mode == AudioManager.MODE_IN_COMMUNICATION }

    override fun onCreate() {
        super.onCreate()
        if (Reopen.here()) return
        // Phải xong trước khi bất cứ ai mở cơ sở dữ liệu.
        if (BuildConfig.DEBUG) backup.swap.hook = { at -> java.io.File(filesDir, "ngat-o").let { if (it.exists() && it.readText() == at) { it.delete(); android.os.Process.killProcess(android.os.Process.myPid()); Thread.sleep(5000) } } }
        broken = runCatching { backup.swap.resume() }.getOrElse { "Chưa mở được dữ liệu (${it.message})." }
        book = runCatching { backup.swap.current }.getOrDefault("goc")
        registerActivityLifecycleCallbacks(lock)
        if (broken != null) return
        backup.swap.news()?.let { if (it.ok && it.bad == null) { settling.value = true; mark("so-moi-vao-cho") } }
        scope.launch(Dispatchers.IO) { runCatching { backup.swap.tidy() }; try { confirm() } catch (e: Exception) { swapNews.value = "Đã thay dữ liệu nhưng chưa kiểm lại được từng tệp. App sẽ kiểm lại ở lần mở sau." } finally { settling.value = false } }
        remind.channel()
        scope.launch { runCatching { db.invalidationTracker.addObserver(watch) } }
        scope.launch {
            runCatching { remind.syncAll() }
            // Tệp cũ bị kẹt không được giữ chân việc đưa bản ghi âm về và đọc chữ.
            val rest = launch { runCatching { repo.copyWaiting() } }; withTimeoutOrNull(10_000) { rest.join() }
            runCatching { RecordService.recover(this@App) }
            read()
            runCatching { repo.freshenIndex() }
            delay(5000)
            runCatching { repo.sweep() }
        }
    }

    private var reading: Job? = null

    /** Đọc chữ ngay nếu app đang mở, đồng thời nhờ hệ thống đọc nốt nếu app bị đóng. */
    fun read() {
        val before = reading
        reading = scope.launch {
            before?.join()
            if (!repo.dao.hasUnread()) return@launch
            runCatching { ReadJob.schedule(this@App) }
            runCatching { reader.drain() }
        }
    }

    /** Ghi sổ xong mới chép; app bị dừng lúc nào thì sổ cũng còn. */
    fun import(noteId: String, uris: List<Uri>, source: String = "", title: String = "", body: String = "") {
        importing.incrementAndGet()
        scope.launch { try { repo.receive(noteId, uris, source, title, body); repo.copyWaiting() } finally { importing.decrementAndGet() } }
    }
}
