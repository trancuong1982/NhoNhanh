package vn.tomtom.nhonhanh

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.*
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class RecPhase { IDLE, RECORDING, PAUSED, SAVING, DONE, FAILED }
data class Rec(val phase: RecPhase = RecPhase.IDLE, val noteId: String? = null, val ms: Long = 0, val levels: List<Int> = emptyList(), val message: String? = null)

/**
 * Ghi âm chỉ chạy khi người dùng bấm, luôn có thông báo kèm nút Dừng.
 * Âm thanh ghi thẳng ra tệp ADTS: app bị tắt ngang thì phần đã ghi vẫn nghe được và được nhặt lại lúc mở app.
 */
class RecordService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as App
    private val state get() = app.rec
    /** Một phiên ghi. Mọi thứ của phiên nằm chung một chỗ, nên phiên này không thể dùng nhầm tệp hay ID của phiên khác. */
    private class Session(val id: String, val rec: MediaRecorder, val file: File) { var gone = 0L; var from = 0L }
    private var cur: Session? = null
    /** Phiên vừa dừng, đang cất vào ghi nhớ. Chưa cất xong thì chưa nhận phiên mới. */
    private var saving: String? = null
    private var last = 0

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        last = startId
        val id = i?.getStringExtra("id") ?: i?.data?.lastPathSegment
        when {
            i?.action == START && id != null -> start(id)
            cur == null -> if (saving == null) quit()
            // Nút của phiên cũ, ví dụ thông báo bấm muộn, không được đụng tới phiên đang ghi.
            id != null && id != cur!!.id -> {}
            i?.action == PAUSE -> pause(null)
            i?.action == RESUME -> resume()
            i?.action == STOP -> finish(null)
        }
        return START_NOT_STICKY
    }

    private fun start(id: String) {
        if (cur != null || saving != null) { runCatching { front(cur?.id ?: saving!!) }; return }
        var rec: MediaRecorder? = null; var made: File? = null
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("ghiam", "Đang ghi âm", NotificationManager.IMPORTANCE_LOW))
        try {
            front(id)
            if (app.changing.value) throw IllegalStateException("Máy đang thay dữ liệu của Nhớ Nhanh. Đợi xong rồi ghi lại")
            val f = File(dir(this), "$id.aac")
            // Bản gốc của lần ghi trước còn nằm đây nghĩa là chưa cất được. Không bao giờ ghi đè lên nó.
            if (f.length() > 0) throw IllegalStateException("Máy còn giữ bản ghi gốc chưa cất được. Dọn bớt dung lượng rồi bấm Thử lại")
            if (f.parentFile!!.usableSpace < MIN_FREE) throw IllegalStateException("Máy không đủ dung lượng trống để ghi âm")
            @Suppress("DEPRECATION") val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1); r.setAudioSamplingRate(44100); r.setAudioEncodingBitRate(96000)
            r.setOutputFile(f.path)
            r.setOnErrorListener { _, _, _ -> finish("Micro gặp lỗi, đã lưu phần ghi được") }
            rec = r; made = f
            r.prepare(); r.start()
            val s = Session(id, r, f); s.from = SystemClock.elapsedRealtime(); cur = s
            state.value = Rec(RecPhase.RECORDING, id)
            scope.launch { tick(s) }
        } catch (e: Exception) {
            runCatching { rec?.release() }
            made?.delete()
            state.value = Rec(RecPhase.FAILED, id, message = if (e is IllegalStateException && e.message?.startsWith("Máy") == true) e.message else "Không mở được micro. App khác có thể đang dùng, hoặc quyền micro đã tắt.")
            quit()
        }
    }

    private fun front(id: String) = if (Build.VERSION.SDK_INT >= 30) startForeground(2, notice(id), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(2, notice(id))

    private fun elapsed(s: Session) = s.gone + if (state.value.phase == RecPhase.RECORDING) SystemClock.elapsedRealtime() - s.from else 0

    private suspend fun tick(s: Session) {
        val audio = getSystemService(AudioManager::class.java)
        while (cur === s) {
            if (state.value.phase == RecPhase.RECORDING) {
                val a = runCatching { s.rec.maxAmplitude }.getOrDefault(0)
                state.value = state.value.copy(ms = elapsed(s), levels = (state.value.levels + a).takeLast(40))
                if (app.inCall(audio)) pause("Tạm dừng vì có cuộc gọi. Bấm Ghi tiếp khi xong.")
                if (s.file.parentFile!!.usableSpace < MIN_FREE / 2) { finish("Máy gần hết dung lượng, đã dừng và lưu phần ghi được"); return }
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { finish("Quyền micro đã tắt, đã lưu phần ghi được"); return }
            }
            delay(100)
        }
    }

    private fun pause(why: String?) {
        val s = cur ?: return
        if (state.value.phase != RecPhase.RECORDING) return
        val t = elapsed(s)
        runCatching { s.rec.pause() }.onSuccess { s.gone = t; state.value = state.value.copy(phase = RecPhase.PAUSED, ms = t, message = why); renotify() }
    }

    private fun resume() {
        val s = cur ?: return
        if (state.value.phase != RecPhase.PAUSED) return
        runCatching { s.rec.resume() }.onSuccess { s.from = SystemClock.elapsedRealtime(); state.value = state.value.copy(phase = RecPhase.RECORDING, message = null); renotify() }
    }

    private fun finish(why: String?) {
        val s = cur ?: return
        val f = s.file; val id = s.id
        val ms = elapsed(s)
        cur = null; saving = id
        state.value = state.value.copy(phase = RecPhase.SAVING, ms = ms)
        runCatching { s.rec.stop() }; runCatching { s.rec.release() }
        app.scope.launch { val ok = runCatching { keep(app, id, f) }.getOrDefault(false); withContext(Dispatchers.Main) {
            saving = null
            state.value = Rec(if (ok) RecPhase.DONE else RecPhase.FAILED, id, ms, message = why ?: if (ok) null else if (f.exists()) "Chưa hoàn tất: máy thiếu dung lượng hoặc lỗi bộ nhớ. Bản ghi gốc vẫn còn, bấm Thử lại sau khi dọn máy." else "Chưa ghi được âm thanh nào")
            app.countRaw()
            quit()
        } }
    }

    // stopSelf(last): nếu vừa có lệnh mới xếp hàng thì dịch vụ ở lại nhận lệnh đó, không bị tắt ngang.
    private fun quit() { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(last) }
    override fun onDestroy() { finish(null); scope.cancel(); super.onDestroy() }

    private fun renotify() { cur?.let { getSystemService(NotificationManager::class.java).notify(2, notice(it.id)) } }
    private fun notice(id: String): Notification {
        // ID phiên nằm trong địa chỉ của nút, nên nút Dừng chỉ dừng đúng phiên nó thuộc về.
        val stop = PendingIntent.getService(this, 1, Intent(this, RecordService::class.java).setAction(STOP).setData(android.net.Uri.parse("nhonhanh://ghiam/$id")), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "ghiam").setSmallIcon(R.drawable.ic_stat).setContentTitle(if (state.value.phase == RecPhase.PAUSED) "Đã tạm dừng ghi âm" else "Đang ghi âm")
            .setOngoing(true).setContentIntent(open).addAction(Notification.Action.Builder(null, "Dừng", stop).build()).build()
    }

    companion object {
        const val START = "start"; const val PAUSE = "pause"; const val RESUME = "resume"; const val STOP = "stop"
        const val MIN_FREE = 40L * 1024 * 1024
        fun dir(c: Context) = File(c.filesDir, "rec").apply { mkdirs() }

        fun send(c: Context, action: String, id: String? = null) {
            val i = Intent(c, RecordService::class.java).setAction(action).putExtra("id", id)
            if (action == START) c.startForegroundService(i) else c.startService(i)
        }

        private val keeping = kotlinx.coroutines.sync.Mutex()
        /** Đưa bản ghi vào ghi nhớ. Tệp thô chỉ bị xóa sau khi bản trong ghi nhớ đã nằm an toàn. Mỗi lúc chỉ cất một bản. */
        suspend fun keep(app: App, id: String, raw: File): Boolean = withContext(Dispatchers.IO) { keeping.lock(); try { put(app, id, raw) } finally { keeping.unlock() } }
        private suspend fun put(app: App, id: String, raw: File): Boolean = withContext(Dispatchers.IO) {
            require(raw.name == "$id.aac") { "Tệp ghi âm không thuộc phiên này" }
            if (!raw.exists()) return@withContext app.repo.dao.session(id) != null
            if (raw.length() < 200) { raw.delete(); return@withContext false }
            // Phiên này đã nằm trong ghi nhớ: app chết trước khi kịp xóa tệp thô. Chỉ dọn tệp, không thêm lần nữa.
            app.repo.dao.session(id)?.let { s ->
                if (app.repo.dao.refs(s.sha256) == 0 || app.repo.files.file(s.sha256).exists()) raw.delete()
                return@withContext true
            }
            val stamp = SimpleDateFormat("dd-MM-yyyy HH.mm", Locale.US).format(Date(raw.lastModified()))
            val m4a = File(raw.path + ".m4a")
            val good = runCatching { remux(raw, m4a) }.getOrDefault(false)
            var r = if (good) app.repo.attachRecording(id, id, m4a, "Ghi âm $stamp.m4a", "audio/mp4") else Result.failure(java.io.IOException())
            if (r.isFailure) { m4a.delete(); r = app.repo.attachRecording(id, id, raw, "Ghi âm $stamp.aac", "audio/aac") }
            m4a.delete()
            if (r.isSuccess) raw.delete()
            r.isSuccess
        }

        /** Nhặt lại bản ghi âm dở khi app từng bị tắt ngang. */
        suspend fun recover(app: App) {
            dir(app).listFiles()?.forEach { f ->
            if (f.name.endsWith(".m4a")) f.delete()
            else if (f.name.endsWith(".aac") && !(app.rec.value.noteId == f.name.removeSuffix(".aac") && app.rec.value.phase in setOf(RecPhase.RECORDING, RecPhase.PAUSED, RecPhase.SAVING))) {
                val id = f.name.removeSuffix(".aac")
                if (app.repo.dao.session(id) == null && f.length() >= 200) app.repo.newDraft(id = id, body = "Bản ghi âm bị ngắt giữa chừng")
                keep(app, id, f)
            }
        }
            app.countRaw()
        }

        /** Chuyển vỏ ADTS sang M4A để tua chính xác. Không nén lại nên âm thanh giữ nguyên từng khung; thiếu khung nào thì bỏ, dùng tệp thô. */
        fun remux(src: File, dst: File): Boolean {
            val ex = MediaExtractor()
            try {
                ex.setDataSource(src.path)
                if (ex.trackCount < 1) return false
                ex.selectTrack(0)
                val mux = MediaMuxer(dst.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val t = mux.addTrack(ex.getTrackFormat(0))
                mux.start()
                val buf = ByteBuffer.allocate(256 * 1024)
                val info = MediaCodec.BufferInfo()
                var bytes = 0L
                var frames = 0
                while (true) {
                    val n = ex.readSampleData(buf, 0)
                    if (n < 0) break
                    info.set(0, n, ex.sampleTime, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    mux.writeSampleData(t, buf, info)
                    bytes += n; frames++
                    ex.advance()
                }
                mux.stop(); mux.release()
                // Tệp thô = các khung + 7 byte đầu mỗi khung; khung cuối có thể dở nếu app bị tắt ngang.
                return frames > 0 && src.length() - (bytes + frames * 7L) in 0..2048 && dst.length() > bytes
            } finally { ex.release() }
        }
    }
}
