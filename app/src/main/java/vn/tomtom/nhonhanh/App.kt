package vn.tomtom.nhonhanh

import android.app.Application
import android.net.Uri
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import vn.tomtom.nhonhanh.data.Db
import vn.tomtom.nhonhanh.data.FileStore
import vn.tomtom.nhonhanh.data.Repo

data class Import(val pending: Int = 0, val errors: List<String> = emptyList())

class App : Application() {
    /** Việc lưu chạy ở đây để không bị hủy khi màn hình đóng. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val repo: Repo by lazy { Repo(Db.open(this), FileStore(this), { remind.sync(it) }, { read() }) }
    val reader by lazy { Reader(repo) }
    val remind by lazy { Remind(this) }
    val rec = MutableStateFlow(Rec())

    /** Tiến độ chép tệp theo từng ghi nhớ. */
    val imports = MutableStateFlow<Map<String, Import>>(emptyMap())

    override fun onCreate() {
        super.onCreate()
        remind.channel()
        scope.launch {
            runCatching { remind.syncAll() }
            runCatching { RecordService.recover(this@App) }
            read()
            delay(5000)
            runCatching { repo.sweep() }
        }
    }

    /** Đọc chữ ngay nếu app đang mở, đồng thời nhờ hệ thống đọc nốt nếu app bị đóng. */
    fun read() {
        scope.launch {
            if (repo.dao.nextPending() == null) return@launch
            runCatching { ReadJob.schedule(this@App) }
            runCatching { reader.drain() }
        }
    }

    fun import(noteId: String, uris: List<Uri>) {
        if (uris.isEmpty()) return
        fun set(f: (Import) -> Import) = imports.update { m -> m + (noteId to f(m[noteId] ?: Import())) }
        set { it.copy(pending = it.pending + uris.size) }
        scope.launch {
            for (u in uris) {
                val r = repo.attach(noteId, u)
                set { i ->
                    val e = r.exceptionOrNull()
                    i.copy(pending = i.pending - 1, errors = if (e == null) i.errors else i.errors + ((e as? java.io.IOException)?.message ?: "App gửi không cho đọc tệp này nữa"))
                }
            }
        }
    }

    fun clearErrors(noteId: String) = imports.update { m -> m[noteId]?.let { m + (noteId to it.copy(errors = emptyList())) } ?: m }
}
