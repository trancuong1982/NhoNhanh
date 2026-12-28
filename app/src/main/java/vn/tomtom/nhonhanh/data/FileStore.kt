package vn.tomtom.nhonhanh.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.CancellationSignal
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import vn.tomtom.nhonhanh.core.Magic
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

class Imported(val sha: String, val name: String, val mime: String, val size: Long, val tmp: File)

/** Tệp gốc được chép nguyên vẹn vào vùng riêng của app, đặt tên theo SHA-256 nên tệp giống nhau chỉ lưu một lần. */
class FileStore(private val c: Context, root: File = c.filesDir, var free: () -> Long = { root.usableSpace }) {
    val blobs = File(root, "blob").apply { mkdirs() }
    private val tmp = File(root, "tmp").apply { mkdirs() }
    private val thumbs = File(c.cacheDir, "thumb").apply { mkdirs() }

    fun file(sha: String) = File(blobs, sha)

    /** Tên và kích thước do app gửi khai, nếu có. */
    fun info(uri: Uri, stop: CancellationSignal? = null): Pair<String?, Long?>? = runCatching {
        c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null, stop)?.use {
            if (!it.moveToFirst()) null else (if (it.isNull(0)) null else it.getString(0)) to (if (it.isNull(1)) null else it.getLong(1))
        }
    }.getOrNull()

    /** beat được gọi mỗi khi có thêm dữ liệu, để nơi gọi biết nguồn còn sống. */
    fun read(uri: Uri, stop: CancellationSignal? = null, beat: () -> Unit = {}): Imported {
        // Không cho app khác đẩy đường dẫn trỏ vào chính vùng dữ liệu riêng của Nhớ Nhanh.
        if (uri.scheme != "content") throw IOException("Nguồn tệp không được hỗ trợ")
        val i = info(uri, stop); beat()
        val name = i?.first ?: "tệp"
        val declaredSize = i?.second ?: -1L
        if (declaredSize > MAX) throw IOException("Tệp lớn hơn 500 MB")
        val input = (try { c.contentResolver.openAssetFileDescriptor(uri, "r", stop)?.createInputStream() } catch (e: SecurityException) { throw IOException("App gửi không cho đọc tệp này nữa") }) ?: throw IOException("Không mở được tệp")
        return take(input, name.substringAfterLast('/').take(120), c.contentResolver.getType(uri), declaredSize, beat)
    }

    fun readLocal(f: File, name: String, mime: String): Imported = take(f.inputStream(), name, mime, f.length())

    private fun take(input: java.io.InputStream, name: String, declared: String?, declaredSize: Long, beat: () -> Unit = {}): Imported {
        if (maxOf(declaredSize, 0) + RESERVE > free()) { input.close(); throw IOException("Máy không đủ dung lượng trống") }
        val out = File.createTempFile("nhap", null, tmp)
        try {
            val md = MessageDigest.getInstance("SHA-256")
            var size = 0L
            val head = ByteArray(16)
            var headLen = 0
            input.use { i ->
                FileOutputStream(out).use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        beat()
                        for (k in 0 until n) { if (headLen >= head.size) break; head[headLen++] = buf[k] }
                        size += n
                        if (size > MAX) throw IOException("Tệp lớn hơn 500 MB")
                        if (size and 0xFFFFF < n && free() < RESERVE / 2) throw IOException("Máy không đủ dung lượng trống")
                        md.update(buf, 0, n)
                        o.write(buf, 0, n)
                    }
                    o.fd.sync()
                }
            }
            if (size == 0L) throw IOException("Tệp rỗng")
            if (declaredSize > 0 && size < declaredSize) throw IOException("Tệp chép chưa đủ")
            val sha = md.digest().joinToString("") { "%02x".format(it) }
            return Imported(sha, name, Magic.mime(head.copyOf(headLen), declared), size, out)
        } catch (e: Throwable) {
            out.delete()
            throw e
        }
    }

    fun duration(sha: String): Long? = try {
        android.media.MediaMetadataRetriever().run {
            try { setDataSource(file(sha).path); extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() } finally { release() }
        }
    } catch (e: Exception) { null }

    /** Gọi khi đang giữ khóa tệp. */
    fun commit(i: Imported) {
        val f = file(i.sha)
        if (f.exists() && f.length() == i.size) { i.tmp.delete(); return }
        if (!i.tmp.renameTo(f)) throw IOException("Không ghi được tệp vào bộ nhớ")
    }

    fun deleteBlob(sha: String) {
        file(sha).delete()
        File(thumbs, sha).delete()
    }

    /** Dọn tệp mồ côi do app bị tắt giữa chừng. Chỉ đụng tệp cũ hơn một ngày. */
    fun sweep(used: Set<String>, age: Long = 86_400_000) {
        val old = System.currentTimeMillis() - 86_400_000
        val gone = System.currentTimeMillis() - age
        tmp.listFiles()?.forEach { if (it.lastModified() < old) it.delete() }
        blobs.listFiles()?.forEach { if (it.name !in used && it.lastModified() <= gone) it.delete() }
        listOf("cam", "share").forEach { d -> File(c.cacheDir, d).listFiles()?.forEach { if (it.lastModified() < old) it.deleteRecursively() } }
    }

    fun usedBytes(): Long = blobs.listFiles()?.sumOf { it.length() } ?: 0L

    /** null khi ảnh hỏng hoặc máy không đọc được định dạng; tệp gốc vẫn còn. */
    fun thumb(sha: String, pdf: Boolean = false): Bitmap? {
        val t = File(thumbs, sha)
        if (t.exists()) BitmapFactory.decodeFile(t.path)?.let { return it }
        val b = (if (pdf) Pdf.render(file(sha), 0, 480) else decode(sha, 480)) ?: return null
        runCatching {
            val p = File(thumbs, "$sha.part")
            FileOutputStream(p).use { b.compress(Bitmap.CompressFormat.JPEG, 82, it) }
            p.renameTo(t)
        }
        return b
    }

    /** Ảnh để đọc chữ: giữ nét tối đa trong giới hạn khoảng 16 triệu điểm ảnh, ảnh màn hình dài không bị thu nhỏ quá mức. */
    fun decodeForText(sha: String): Bitmap? = decode(sha) { w, h, s -> w.toLong() / s * (h / s) > 16_000_000L }
    fun decode(sha: String, edge: Int): Bitmap? = decode(sha) { w, h, s -> maxOf(w, h) / (s * 2) >= edge }

    private fun decode(sha: String, more: (Int, Int, Int) -> Boolean): Bitmap? = try {
        val path = file(sha).path
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        if (o.outWidth <= 0) null else {
            var s = 1
            while (more(o.outWidth, o.outHeight, s)) s *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })?.let { b ->
                val deg = runCatching { ExifInterface(path).rotationDegrees }.getOrDefault(0)
                if (deg == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
            }
        }
    } catch (e: OutOfMemoryError) { null }

    /** Bản sao tạm mang tên thật để mở hoặc chia sẻ ra app khác. */
    fun export(a: Attachment): File {
        val dir = File(c.cacheDir, "share/${a.id}").apply { mkdirs() }
        val safe = a.name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trimStart('.').ifBlank { "tep" }
        val f = File(dir, safe)
        file(a.sha256).copyTo(f, overwrite = true)
        return f
    }

    companion object {
        const val MAX = 500L * 1024 * 1024
        const val RESERVE = 50L * 1024 * 1024
    }
}
