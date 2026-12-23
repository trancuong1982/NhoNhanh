package vn.tomtom.nhonhanh.data

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.File

/** Đọc PDF bằng bộ đọc có sẵn của Android, từng trang một. Bộ đọc không an toàn đa luồng nên mọi thao tác xếp hàng. */
object Pdf {
    class Locked : Exception("PDF có mật khẩu, chưa đọc được")

    /** Android 15 trở lên lấy được chữ thật trong PDF. Máy cũ hơn chỉ đọc được qua nhận dạng ảnh trang. */
    val realText get() = Build.VERSION.SDK_INT >= 35

    /**
     * Android 8, 9: đưa một PDF hỏng hoặc có khóa vào thư viện hệ thống sẽ làm mọi PDF sau đó không mở được cho tới khi khởi động lại app.
     * Vì vậy tự soát trước hai trường hợp này, không để tệp như thế chạm tới thư viện.
     */
    private fun precheck(f: File) {
        if (Build.VERSION.SDK_INT > 28) return
        var tail = ""
        var locked = false
        f.inputStream().buffered(1 shl 16).use { i ->
            val b = ByteArray(1 shl 16)
            while (true) {
                val n = i.read(b)
                if (n < 0) break
                val s = tail + String(b, 0, n, Charsets.ISO_8859_1)
                if (s.contains("/Encrypt")) locked = true
                tail = s.takeLast(2048)
            }
        }
        if (!tail.contains("startxref") || !tail.contains("%%EOF")) throw java.io.IOException("PDF thiếu phần cuối")
        if (locked) throw Locked()
    }

    private fun <T> open(f: File, use: (PdfRenderer) -> T): T = synchronized(this) {
        precheck(f)
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            val r = try { PdfRenderer(fd) } catch (e: SecurityException) { throw Locked() }
            try { use(r) } finally { r.close() }
        }
    }

    fun pages(f: File): Int = open(f) { it.pageCount }

    fun text(f: File, page: Int): String? {
        if (Build.VERSION.SDK_INT < 35) return null
        return open(f) { r -> r.openPage(page).use { p -> p.textContents.joinToString("\n") { it.text } } }
    }

    /** width: bề ngang ảnh trang tính bằng điểm ảnh. null nếu tệp hỏng hoặc thiếu bộ nhớ. */
    fun render(f: File, page: Int, width: Int): Bitmap? = try {
        open(f) { r -> r.openPage(page).use { p ->
            var w = width
            var h = (width.toLong() * p.height / p.width).toInt().coerceAtLeast(1)
            if (h > 6000) { w = (w.toLong() * 6000 / h).toInt().coerceAtLeast(1); h = 6000 }
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
        } }
    } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
}
