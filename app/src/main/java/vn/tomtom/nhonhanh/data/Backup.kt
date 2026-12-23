package vn.tomtom.nhonhanh.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import org.json.JSONArray
import org.json.JSONObject
import vn.tomtom.nhonhanh.BuildConfig
import java.io.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class BackupError(m: String) : Exception(m)

/** Nơi đặt dữ liệu thật. Tách ra để thử toàn bộ quy trình trên thư mục giả. */
class Place(val db: File, val blobs: File, val work: File)

class Manifest(private val j: JSONObject) {
    val schema get() = j.getInt("schema")
    val createdAt get() = j.getLong("createdAt")
    val app: String get() = j.getString("app")
    val dbSha: String get() = j.getString("dbSha")
    val dbSize get() = j.getLong("dbSize")
    fun count(k: String) = j.getJSONObject("counts").optInt(k)
    val files: Map<String, Long> by lazy { j.getJSONArray("files").let { a -> (0 until a.length()).associate { a.getJSONObject(it).let { o -> o.getString("sha") to o.getLong("size") } } } }
    val missing get() = j.optJSONArray("missing")?.length() ?: 0
    val total get() = dbSize + files.values.sum()
    override fun toString() = j.toString()
}

/**
 * Tệp .nnbk: phần đầu ngắn (muối và tham số khóa), rồi một zip gồm manifest, cơ sở dữ liệu và toàn bộ tệp gốc.
 * Mã hóa bằng Tink (AES-256-GCM theo khối, có xác thực từng khối và chống cắt đuôi), khóa sinh từ mật khẩu bằng PBKDF2-HMAC-SHA256.
 * Mật khẩu không được lưu ở đâu cả.
 */
class Backup(private val c: Context, private val place: Place, private val free: () -> Long = { place.work.parentFile!!.usableSpace }) {
    private val new get() = File(place.work, "new")
    private val old get() = File(place.work, "old")

    // ---- Sao lưu ----

    suspend fun export(repo: Repo, out: OutputStream, password: CharArray?, progress: (Float) -> Unit = {}): Manifest {
        val dir = File(place.work, "out").apply { deleteRecursively(); mkdirs() }
        try {
            val snap = File(dir, "data.db")
            val shas = repo.freeze { copyDb(place.db, snap) }
            val counts = JSONObject()
            SQLiteDatabase.openDatabase(snap.path, null, SQLiteDatabase.OPEN_READWRITE).use { d ->
                one(d, "PRAGMA wal_checkpoint(TRUNCATE)"); one(d, "PRAGMA journal_mode=DELETE")
                if (one(d, "PRAGMA integrity_check") != "ok") throw BackupError("Cơ sở dữ liệu có lỗi, chưa sao lưu được")
                for ((k, q) in COUNTS) counts.put(k, one(d, q).toInt())
            }
            val have = shas.map { place.blobs.resolve(it) }.filter { it.exists() }
            val m = Manifest(JSONObject().put("format", 1).put("app", BuildConfig.VERSION_NAME).put("schema", Db.VERSION).put("createdAt", System.currentTimeMillis())
                .put("dbSha", sha(snap)).put("dbSize", snap.length()).put("counts", counts)
                .put("files", JSONArray(have.map { JSONObject().put("sha", it.name).put("size", it.length()) }))
                .put("missing", JSONArray(shas - have.map { it.name }.toSet())))
            var done = 0L
            seal(out, password).use { s ->
                val z = ZipOutputStream(BufferedOutputStream(s, 1 shl 16)); z.setLevel(Deflater.BEST_SPEED)
                z.putNextEntry(ZipEntry("manifest.json")); z.write(m.toString().toByteArray()); z.closeEntry()
                fun add(name: String, f: File) {
                    z.putNextEntry(ZipEntry(name))
                    val h = MessageDigest.getInstance("SHA-256")
                    f.inputStream().use { i -> pump(i) { b, n -> h.update(b, 0, n); z.write(b, 0, n); done += n; progress(done.toFloat() / m.total.coerceAtLeast(1)) } }
                    z.closeEntry()
                    if (name.startsWith("files/") && hex(h) != f.name) throw BackupError("Tệp ${f.name.take(8)} trong máy bị hỏng, chưa sao lưu được")
                }
                add("data.db", snap)
                have.forEach { add("files/${it.name}", it) }
                z.finish(); z.flush()
            }
            return m
        } finally { repo.thaw(); dir.deleteRecursively() }
    }

    private fun seal(out: OutputStream, password: CharArray?): OutputStream {
        val h = JSONObject().put("v", 1)
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        if (password != null) h.put("kdf", "PBKDF2WithHmacSHA256").put("iter", ITER).put("salt", salt.joinToString("") { "%02x".format(it) }).put("aead", "AES256_GCM_HKDF_1MB")
        val head = h.toString().toByteArray()
        DataOutputStream(out).apply { write(MAGIC); writeInt(head.size); write(head); flush() }
        return if (password == null) out else cipher(password, salt, ITER).newEncryptingStream(out, head)
    }

    // ---- Đọc và kiểm ----

    /** Đọc hết tệp, đối chiếu từng mã băm. dir = null: chỉ kiểm, không ghi gì ra máy. */
    fun scan(input: InputStream, password: CharArray?, dir: File? = null, progress: (Float) -> Unit = {}): Manifest {
        val d = DataInputStream(BufferedInputStream(input, 1 shl 16))
        val head = try {
            val m = ByteArray(MAGIC.size); d.readFully(m)
            if (!m.contentEquals(MAGIC)) throw BackupError("Đây không phải tệp sao lưu của Nhớ Nhanh")
            val n = d.readInt(); if (n !in 2..4096) throw BackupError("Tệp sao lưu bị hỏng")
            ByteArray(n).also { d.readFully(it) }
        } catch (e: EOFException) { throw BackupError("Tệp sao lưu bị hỏng hoặc chưa tải đủ") }
        val h = try { JSONObject(String(head)) } catch (e: Exception) { throw BackupError("Tệp sao lưu bị hỏng") }
        if (h.optInt("v") != 1) throw BackupError("Tệp này do phiên bản Nhớ Nhanh mới hơn tạo. Hãy cập nhật app.")
        val locked = h.has("kdf")
        if (locked && password == null) throw NeedPassword()
        val body: InputStream = if (!locked) d else {
            val iter = h.optInt("iter"); val salt = h.optString("salt")
            if (iter !in 100_000..5_000_000 || !salt.matches(Regex("[0-9a-f]{32}"))) throw BackupError("Tệp sao lưu bị hỏng")
            cipher(password!!, ByteArray(16) { salt.substring(it * 2, it * 2 + 2).toInt(16).toByte() }, iter).newDecryptingStream(d, head)
        }
        var opened = false
        try {
            val z = ZipInputStream(BufferedInputStream(body, 1 shl 16))
            val first = z.nextEntry
            if (first?.name != "manifest.json") throw BackupError(if (locked) WRONG else "Tệp sao lưu bị hỏng")
            val raw = ByteArrayOutputStream()
            pump(z) { b, n -> if (raw.size() + n > 64 shl 20) throw BackupError("Tệp sao lưu bị hỏng"); raw.write(b, 0, n) }
            opened = true
            val m = Manifest(JSONObject(raw.toString("UTF-8")))
            if (m.schema > Db.VERSION) throw BackupError("Tệp này do phiên bản Nhớ Nhanh mới hơn tạo. Hãy cập nhật app.")
            if (m.files.keys.any { !it.matches(SHA) } || m.files.values.any { it < 0 } || m.dbSize < 0) throw BackupError("Tệp sao lưu bị hỏng")
            if (dir != null && m.total + FileStore.RESERVE > free()) throw BackupError("Máy không đủ dung lượng trống để khôi phục")
            // Chỉ nhận đúng các mục có trong manifest: chặn đường dẫn lạ, mục trùng và zip phình to.
            val left = HashMap<String, Pair<String, Long>>()
            left["data.db"] = m.dbSha to m.dbSize
            m.files.forEach { (s, n) -> left["files/$s"] = s to n }
            dir?.resolve("files")?.mkdirs()
            var done = 0L
            while (true) {
                val e = z.nextEntry ?: break
                val (want, size) = left.remove(e.name) ?: throw BackupError("Tệp sao lưu có mục lạ, đã dừng để an toàn")
                val md = MessageDigest.getInstance("SHA-256"); var got = 0L
                val o = dir?.let { FileOutputStream(File(it, e.name)) }
                try {
                    pump(z) { b, n -> got += n; if (got > size) throw BackupError("Tệp sao lưu bị hỏng"); md.update(b, 0, n); o?.write(b, 0, n); done += n; progress(done.toFloat() / m.total.coerceAtLeast(1)) }
                    o?.fd?.sync()
                } finally { o?.close() }
                if (got != size || hex(md) != want) throw BackupError("Tệp sao lưu bị hỏng ở ${e.name.take(14)}")
            }
            if (left.isNotEmpty()) throw BackupError("Tệp sao lưu thiếu ${left.size} mục")
            pump(body) { _, _ -> }   // đọc tới tận cùng để xác thực khối cuối
            return m
        } catch (e: BackupError) { throw e
        } catch (e: Exception) {
            if (e is IOException && e.message?.contains("ENOSPC") == true) throw BackupError("Máy hết dung lượng khi đang khôi phục")
            throw BackupError(if (locked && !opened) WRONG else "Tệp sao lưu bị hỏng hoặc chưa tải đủ")
        }
    }

    class NeedPassword : Exception()

    // ---- Khôi phục ----

    /** Giải nén vào chỗ riêng, kiểm hết, nâng cấp lược đồ nếu cần. Dữ liệu hiện tại chưa bị đụng tới. */
    fun prepare(input: InputStream, password: CharArray?, progress: (Float) -> Unit = {}): Manifest {
        cancel(); new.mkdirs()
        try {
            val m = scan(input, password, new, progress)
            val f = File(new, "data.db")
            SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READWRITE).use { d ->
                if (d.version !in 1..Db.VERSION || one(d, "PRAGMA integrity_check") != "ok") throw BackupError("Cơ sở dữ liệu trong tệp sao lưu bị hỏng")
                if (one(d, "SELECT COUNT(*) FROM sqlite_master WHERE type IN ('trigger','view')") != "0") throw BackupError("Tệp sao lưu có mục lạ, đã dừng để an toàn")
            }
            val db = Db.open(c, f.path)
            try {
                db.openHelper.writableDatabase.query("SELECT DISTINCT sha256 FROM attachment").use { q ->
                    var lost = 0
                    while (q.moveToNext()) if (q.getString(0) !in m.files) lost++
                    if (lost > m.missing) throw BackupError("Tệp sao lưu thiếu $lost tệp đính kèm")
                }
            } finally { db.close() }
            SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READWRITE).use { d ->
                one(d, "PRAGMA journal_mode=DELETE")
                for ((k, q) in COUNTS) if (one(d, q).toInt() != m.count(k)) throw BackupError("Số liệu trong tệp sao lưu không khớp")
            }
            return m
        } catch (e: Throwable) { cancel(); throw if (e is BackupError || e is NeedPassword) e else BackupError("Không khôi phục được tệp này") }
    }

    fun cancel() { new.deleteRecursively(); File(place.work, READY).delete() }

    /** Đánh dấu sẵn sàng. Việc đổi chỗ diễn ra ở lần mở app kế tiếp, trước khi cơ sở dữ liệu được mở. */
    fun commit() { old.deleteRecursively(); mark(READY) }

    val canUndo get() = File(old, "data.db").exists()

    /** Quay lại dữ liệu trước lần khôi phục gần nhất. */
    fun undo() { cancel(); if (!old.renameTo(new)) throw BackupError("Không quay lại được"); commit() }
    fun forgetOld() { old.deleteRecursively() }

    /**
     * Đổi chỗ bằng các lệnh đổi tên; mỗi bước chạy lại được. Mất điện ở bước nào thì lần mở sau làm tiếp đúng từ đó,
     * nên kết quả luôn là sổ cũ nguyên vẹn hoặc sổ mới đầy đủ. step chỉ dùng để thử ngắt giữa chừng.
     */
    fun swap(step: (Int) -> Unit = {}) {
        if (!File(place.work, READY).exists()) return
        old.mkdirs()
        val nd = File(new, "data.db"); val nf = File(new, "files")
        fun mv(a: File, b: File) { if (!a.renameTo(b)) throw IOException("Không đổi chỗ được ${a.name}") }
        if (nd.exists()) {
            step(0)
            for (x in listOf("-wal", "-shm")) File(place.db.path + x).let { if (it.exists()) mv(it, File(old, "data.db$x")) }
            step(1)
            if (place.db.exists()) mv(place.db, File(old, "data.db"))
            step(2)
            place.db.parentFile!!.mkdirs(); mv(nd, place.db)
        }
        step(3)
        if (nf.exists()) {
            if (place.blobs.exists() && !File(old, "files").exists()) mv(place.blobs, File(old, "files"))
            step(4)
            if (place.blobs.exists()) place.blobs.deleteRecursively()
            mv(nf, place.blobs)
        }
        step(5)
        // Sổ cũ có thể còn -wal chưa gộp: khi quay lại phải mang theo cùng.
        File(place.work, READY).delete()
        new.deleteRecursively()
    }

    private fun mark(n: String) { place.work.mkdirs(); FileOutputStream(File(place.work, n)).use { it.write(1); it.fd.sync() } }

    companion object {
        const val READY = "READY"
        const val ITER = 600_000
        private const val WRONG = "Sai mật khẩu hoặc tệp bị hỏng"
        private val MAGIC = "NNBK1".toByteArray()
        private val SHA = Regex("[0-9a-f]{64}")
        private val COUNTS = listOf(
            "notes" to "SELECT COUNT(*) FROM note WHERE state='saved'", "drafts" to "SELECT COUNT(*) FROM note WHERE state='draft'",
            "images" to "SELECT COUNT(*) FROM attachment WHERE originId IS NULL AND mime LIKE 'image/%'", "pdfs" to "SELECT COUNT(*) FROM attachment WHERE originId IS NULL AND mime='application/pdf'",
            "audios" to "SELECT COUNT(*) FROM attachment WHERE originId IS NULL AND mime LIKE 'audio/%'", "attachments" to "SELECT COUNT(*) FROM attachment WHERE originId IS NULL",
            "tags" to "SELECT COUNT(DISTINCT norm) FROM tag", "collections" to "SELECT COUNT(*) FROM collection", "reminders" to "SELECT COUNT(*) FROM reminder")

        private fun cipher(pw: CharArray, salt: ByteArray, iter: Int): AesGcmHkdfStreaming {
            val s = PBEKeySpec(pw, salt, iter, 256)
            val k = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(s).encoded } finally { s.clearPassword() }
            return AesGcmHkdfStreaming(k, "HmacSha256", 32, 1 shl 20, 0)
        }
        private inline fun pump(i: InputStream, f: (ByteArray, Int) -> Unit) { val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) return; f(b, n) } }
        private fun hex(m: MessageDigest) = m.digest().joinToString("") { "%02x".format(it) }
        private fun sha(f: File) = MessageDigest.getInstance("SHA-256").let { m -> f.inputStream().use { pump(it) { b, n -> m.update(b, 0, n) } }; hex(m) }
        private fun one(d: SQLiteDatabase, q: String): String = d.rawQuery(q, null).use { if (it.moveToFirst()) it.getString(0) ?: "" else "" }

        /** Gọi khi đang giữ quyền ghi của cơ sở dữ liệu: tệp chính cộng -wal là một ảnh chụp nhất quán. */
        private fun copyDb(from: File, to: File) {
            from.copyTo(to, true)
            File(from.path + "-wal").let { if (it.exists()) it.copyTo(File(to.path + "-wal"), true) }
        }
    }
}
