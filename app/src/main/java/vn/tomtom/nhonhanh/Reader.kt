package vn.tomtom.nhonhanh

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.core.Layout
import vn.tomtom.nhonhanh.core.Line
import vn.tomtom.nhonhanh.data.*

/**
 * Đọc chữ ngay trong máy, mỗi lần một tệp. Tệp gốc đã nằm an toàn trước khi tới đây:
 * đọc lỗi chỉ đổi trạng thái đọc chữ, không bao giờ đụng tới tệp hay ghi nhớ.
 */
class Reader(private val repo: Repo) {
    private val lock = Mutex()
    private val ocr by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun drain() = lock.withLock {
        withContext(Dispatchers.IO) {
            repo.dao.recoverRunning()
            while (true) one(repo.dao.nextPending() ?: break)
        }
    }

    private suspend fun one(a: Attachment) {
        // Đánh dấu trước khi đọc: nếu app chết giữa chừng ba lần vì tệp này thì thôi, không lặp vô tận.
        repo.dao.running(a.id)
        try {
            if (a.isPdf) pdf(a) else {
                val b = repo.files.decodeForText(a.sha256)
                if (b == null) repo.textDone(a.id, TextState.FAILED, "Máy không mở được ảnh này")
                else { page(a, 0, b); repo.textDone(a.id, TextState.DONE) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Throwable) {
            repo.textDone(a.id, TextState.FAILED, if (e is Pdf.Locked) e.message else "Không đọc được chữ từ tệp này")
        }
    }

    private suspend fun page(a: Attachment, n: Int, b: Bitmap): Boolean {
        val lines = try { recognize(b) } finally { b.recycle() }
        return repo.machineText(a.id, n, "ocr", Layout.rows(lines), Layout.pack(lines))
    }

    /** Chữ có thật thì lấy ngay. Trang scan: ít thì đọc luôn, nhiều thì chờ người dùng yêu cầu (attempts tính lại từ nút Đọc). */
    private suspend fun pdf(a: Attachment) {
        val f = repo.files.file(a.sha256)
        val count = Pdf.pages(f)
        val scan = ArrayList<Int>()
        for (n in 0 until count) {
            val had = repo.dao.piece(a.id, n)
            if (had?.source == "pdf") continue
            val t = Pdf.text(f, n)?.trim().orEmpty()
            if (t.count { it.isLetterOrDigit() } >= 8) { if (!repo.machineText(a.id, n, "pdf", t, null)) return } else if (had?.machineText == null) scan += n
        }
        val asked = a.textError == ASKED
        if (scan.isNotEmpty() && !asked && scan.size > AUTO) { repo.textDone(a.id, TextState.PARTIAL, pages = count); return }
        for (n in scan) {
            val b = Pdf.render(f, n, 1700) ?: continue
            if (!page(a, n, b)) return
            repo.textDone(a.id, TextState.RUNNING, ASKED, count)
        }
        repo.textDone(a.id, TextState.DONE, pages = count)
    }

    /** Ảnh rất dài được cắt khúc có phần chồng nhau để chữ không bị thu nhỏ. */
    fun recognize(b: Bitmap): List<Line> {
        val out = ArrayList<Line>()
        val step = if (b.height > 3200 && b.height > b.width * 2) 2400 else b.height
        val lap = if (step == b.height) 0 else 160
        var y = 0
        while (true) {
            val h = minOf(step, b.height - y)
            val part = if (step == b.height) b else Bitmap.createBitmap(b, 0, y, b.width, h)
            val r = try { Tasks.await(ocr.process(InputImage.fromBitmap(part, 0))) } finally { if (part !== b) part.recycle() }
            val top = if (y == 0) 0 else lap / 2
            val end = y + h >= b.height
            for (l in r.textBlocks.flatMap { it.lines }) {
                val x = l.boundingBox ?: continue
                val c = x.centerY()
                if (c < top || (!end && c >= h - lap / 2)) continue
                out += Line(l.text, x.left / b.width.toFloat(), (x.top + y) / b.height.toFloat(), x.right / b.width.toFloat(), (x.bottom + y) / b.height.toFloat())
            }
            if (end) return out
            y += step - lap
        }
    }

    companion object {
        const val AUTO = 5
        const val ASKED = "Đang đọc các trang scan"
    }
}

/** Để đọc nốt khi người dùng đã rời app. Chạy một lần rồi thôi, không chạy nền liên tục. */
class ReadJob : JobService() {
    private var job: Job? = null
    override fun onStartJob(p: JobParameters): Boolean {
        val app = application as App
        job = app.scope.launch { val ok = runCatching { app.reader.drain() }.isSuccess; jobFinished(p, !ok) }
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { job?.cancel(); return true }

    companion object {
        fun schedule(c: Context) {
            c.getSystemService(JobScheduler::class.java).schedule(
                JobInfo.Builder(1, ComponentName(c, ReadJob::class.java)).setMinimumLatency(200).setOverrideDeadline(3000).build())
        }
    }
}
