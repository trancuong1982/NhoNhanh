package vn.tomtom.nhonhanh.data

import android.content.Context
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

class Manifest(private val j: JSONObject) {
    val schema get() = j.getInt("schema")
    val createdAt get() = j.getLong("createdAt")
    val app: String get() = j.getString("app")
    val dbSha: String get() = j.getString("dbSha")
    val dbSize get() = j.getLong("dbSize")
    fun count(k: String) = j.getJSONObject("counts").optInt(k)
    val files: Map<String, Long> by lazy { j.getJSONArray("files").let { a -> (0 until a.length()).associate { a.getJSONObject(it).let { o -> o.getString("sha") to o.getLong("size") } } } }
    /** Tệp đã mất từ trước khi sao lưu, kèm tên. Bản 0.3.0 chỉ ghi mã tệp. */
    val missing: List<Lost> by lazy { j.optJSONArray("missing")?.let { a -> (0 until a.length()).map { i -> a.optJSONObject(i)?.let { Lost(it.optString("note"), it.optString("file"), it.optString("sha")) } ?: Lost("", "", a.getString(i)) } } ?: emptyList() }
    val counts get() = Book.COUNTS.associate { (k, _) -> k to count(k) } + ("lost" to missing.size)
    val total get() = dbSize + files.values.sum()
    override fun toString() = j.toString()
}

/**
 * Tệp .nnbk: phần đầu ngắn (muối và tham số khóa), rồi một zip gồm manifest, cơ sở dữ liệu và toàn bộ tệp gốc.
 * Mã hóa bằng Tink (AES-256-GCM theo khối, có xác thực từng khối và chống cắt đuôi), khóa sinh từ mật khẩu bằng PBKDF2-HMAC-SHA256.
 * Mật khẩu không được lưu ở đâu cả.
 */
class Backup(private val c: Context, private val place: Place, private val free: () -> Long = { place.work.parentFile!!.usableSpace }) {
    private val new get() = File(place.work, "moi")
    val swap = Swap(place)

    // ---- Sao lưu ----

    suspend fun export(repo: Repo, out: OutputStream, password: CharArray?, progress: (Float) -> Unit = {}): Manifest {
        val dir = File(place.work, "ra").apply { deleteRecursively(); mkdirs() }
        try {
            val snap = File(dir, "data.db")
            repo.freeze { copyDb(place.db, snap) }
            Book.fold(snap)
            val r = Book.check(snap, place.blobs)
            if (r.problems.isNotEmpty()) throw BackupError("Dữ liệu trong máy có lỗi, chưa sao lưu được: ${r.problems.first()}")
            val shas = Book.open(snap) { d -> d.rawQuery("SELECT DISTINCT sha256 FROM attachment", null).use { q -> buildList { while (q.moveToNext()) add(q.getString(0)) } } }
            val gone = r.lost.map { it.sha }.toSet()
            val have = shas.filter { it !in gone }.map { File(place.blobs, it) }
            val m = Manifest(JSONObject().put("format", 1).put("app", BuildConfig.VERSION_NAME).put("schema", Db.VERSION).put("createdAt", System.currentTimeMillis())
                .put("dbSha", Book.sha(snap)).put("dbSize", snap.length()).put("counts", JSONObject(r.counts))
                .put("files", JSONArray(have.map { JSONObject().put("sha", it.name).put("size", it.length()) }))
                .put("missing", JSONArray(r.lost.map { JSONObject().put("note", it.note).put("file", it.file).put("sha", it.sha) })))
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
            if (m.files.keys.any { !it.matches(Book.SHA) } || m.files.values.any { it < 0 || it > FileStore.MAX } || m.dbSize !in 0..(4L shl 30) || m.files.size > 500_000) throw BackupError("Tệp sao lưu bị hỏng")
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

    /** Tệp thiếu của bản vừa kiểm, để hiện trước khi xác nhận. */
    var warn: List<Lost> = emptyList(); private set
    /** Số liên kết hồ sơ của sổ vừa kiểm, theo cách đếm hiện tại. */
    private var links: Int? = null

    /**
     * Giải nén vào chỗ riêng, kiểm hết, nâng cấp lược đồ nếu cần. Dữ liệu hiện tại chưa bị đụng tới.
     * Chỉ mục tìm kiếm luôn được dựng lại từ nội dung gốc: chỉ mục đủ số dòng vẫn có thể chứa chữ cũ hoặc sai.
     */
    fun prepare(input: InputStream, password: CharArray?, index: (Float) -> Unit = {}, progress: (Float) -> Unit = {}): Manifest {
        cancel(); new.mkdirs()
        try {
            val m = scan(input, password, new, progress)
            val f = File(new, "data.db")
            Book.open(f) { d ->
                if (d.version !in 1..Db.VERSION || Book.one(d, "PRAGMA integrity_check") != "ok") throw BackupError("Cơ sở dữ liệu trong tệp sao lưu bị hỏng")
                if (Book.one(d, "SELECT COUNT(*) FROM sqlite_master WHERE type IN ('trigger','view')") != "0") throw BackupError("Tệp sao lưu có mục lạ, đã dừng để an toàn")
                // Bản sao lưu cũ đếm mọi liên kết hồ sơ, kể cả của nháp sửa. Đối chiếu theo cách đếm đó trước khi nâng cấp; sau đó dùng cách đếm mới.
                if (m.schema < 8 && (if (Book.has(d, "dossier_note")) Book.one(d, "SELECT COUNT(*) FROM dossier_note").toInt() else 0) != m.count("links")) throw BackupError("Số liệu trong tệp sao lưu không khớp")
            }
            // Mở bằng chính app để nâng cấp và đối chiếu lược đồ, rồi gộp lại thành một tệp.
            Db.open(c, f.path).let { db -> try { kotlinx.coroutines.runBlocking { Repo(db, FileStore(c, File(place.work, "tam"))).reindexAll(index) } } finally { db.close() } }
            Book.fold(f)
            val r = Book.check(f, File(new, "files"))
            if (r.problems.isNotEmpty() || !r.indexOk) throw BackupError("Tệp sao lưu không nhất quán: ${r.problems.firstOrNull() ?: "chỉ mục tìm kiếm"}")
            for ((k, n) in r.counts) if (m.count(k) != n && !(k == "links" && m.schema < 8)) throw BackupError("Số liệu trong tệp sao lưu không khớp")
            // Chỉ chấp nhận đúng những tệp mà bản sao lưu đã nói rõ là thiếu, không phải một con số.
            if (r.lost.map { it.sha }.toSet() != m.missing.map { it.sha }.toSet()) throw BackupError("Tệp sao lưu thiếu ${r.lost.size} tệp đính kèm mà không khai báo")
            warn = r.lost; links = r.counts["links"]
            return m
        } catch (e: Throwable) { cancel(); throw if (e is BackupError || e is NeedPassword) e else BackupError("Không khôi phục được tệp này") }
    }

    fun cancel() { if (!swap.pending) new.deleteRecursively(); File(place.work, "tam").deleteRecursively() }

    /** Ghi nhật ký đổi sổ. Gọi khi cơ sở dữ liệu đã đóng; việc đổi diễn ra ở lần mở app kế tiếp. */
    fun commit(m: Manifest) = swap.begin(new, m.counts + listOfNotNull(links?.let { "links" to it }), "restore")

    val canUndo get() = swap.previous != null

    /** Quay lại sổ trước lần đổi gần nhất. Làm lần nữa là đổi ngược lại. */
    fun undo() = readyUndo()()
    /** Kiểm sổ trước ngay lúc app còn chạy bình thường; hàm trả về chỉ còn ghi nhật ký, để lúc van đóng thật ngắn. */
    fun readyUndo(): () -> Unit {
        val d = swap.previous ?: throw BackupError("Không còn dữ liệu trước đó")
        Book.fold(File(d, Swap.DB))
        val r = Book.check(File(d, Swap.DB), File(d, "files"))
        if (r.problems.isNotEmpty()) throw BackupError("Dữ liệu trước đó bị hỏng nên không quay lại được. Dữ liệu hiện tại vẫn nguyên.")
        return { swap.begin(d, r.counts + ("lost" to r.lost.size), "undo") }
    }

    companion object {
        const val ITER = 600_000
        private const val WRONG = "Sai mật khẩu hoặc tệp bị hỏng"
        private val MAGIC = "NNBK1".toByteArray()

        private fun cipher(pw: CharArray, salt: ByteArray, iter: Int): AesGcmHkdfStreaming {
            val s = PBEKeySpec(pw, salt, iter, 256)
            val k = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(s).encoded } finally { s.clearPassword() }
            return AesGcmHkdfStreaming(k, "HmacSha256", 32, 1 shl 20, 0)
        }
        /** Tệp có được mã hóa bằng mật khẩu không, đọc từ chính phần đầu của tệp. */
        fun encrypted(f: File): Boolean = DataInputStream(f.inputStream()).use { d -> d.skipBytes(MAGIC.size); JSONObject(String(ByteArray(d.readInt().coerceIn(2, 4096)).also { d.readFully(it) })).has("kdf") }
        private inline fun pump(i: InputStream, f: (ByteArray, Int) -> Unit) { val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) return; f(b, n) } }
        private fun hex(m: MessageDigest) = m.digest().joinToString("") { "%02x".format(it) }
        /** Gọi khi đang giữ quyền ghi của cơ sở dữ liệu: tệp chính cộng -wal là một ảnh chụp nhất quán. */
        private fun copyDb(from: File, to: File) {
            from.copyTo(to, true)
            File(from.path + "-wal").let { if (it.exists()) it.copyTo(File(to.path + "-wal"), true) }
        }
    }
}
