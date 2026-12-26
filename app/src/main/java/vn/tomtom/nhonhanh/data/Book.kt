package vn.tomtom.nhonhanh.data

import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/** Nơi đặt dữ liệu thật. Tách ra để thử toàn bộ quy trình trên thư mục giả. rec: bản ghi âm thô chưa vào ghi nhớ, luôn đi theo sổ của nó. */
class Place(val db: File, val blobs: File, val work: File, val rec: File = File(blobs.parentFile, "rec"))

/** Một tệp đính kèm không còn trong máy, kèm tên ghi nhớ để người dùng biết mất gì. */
data class Lost(val note: String, val file: String, val sha: String)

class Report(val counts: Map<String, Int>, val lost: List<Lost>, val problems: List<String>, val indexOk: Boolean) {
    val whole get() = lost.isEmpty() && problems.isEmpty()
}

/** Kiểm một quyển sổ: SQLite, khóa ngoại, id, trạng thái, liên kết, tệp thật trên đĩa, chỉ mục. */
object Book {
    val SHA = Regex("[0-9a-f]{64}")
    val COUNTS = listOf(
        "notes" to "SELECT COUNT(*) FROM note WHERE state='saved'", "drafts" to "SELECT COUNT(*) FROM note WHERE state='draft'",
        "images" to "SELECT COUNT(*) FROM attachment WHERE originId IS NULL AND mime LIKE 'image/%'", "pdfs" to "SELECT COUNT(*) FROM attachment WHERE originId IS NULL AND mime='application/pdf'",
        "audios" to "SELECT COUNT(*) FROM attachment WHERE originId IS NULL AND mime LIKE 'audio/%'", "attachments" to "SELECT COUNT(*) FROM attachment WHERE originId IS NULL",
        "tags" to "SELECT COUNT(DISTINCT norm) FROM tag", "collections" to "SELECT COUNT(*) FROM collection", "reminders" to "SELECT COUNT(*) FROM reminder", "facts" to "SELECT COUNT(*) FROM fact",
        "fields" to "SELECT COUNT(*) FROM field", "dossiers" to "SELECT COUNT(*) FROM dossier", /* Không đếm liên kết của nháp sửa: đó chỉ là bản chép của ghi nhớ gốc, và bản trước 0.6.0-rc2 không có. */ "links" to "SELECT COUNT(*) FROM dossier_note l JOIN note n ON n.id=l.noteId WHERE n.parentId IS NULL")
    /** Bảng chỉ có từ 0.5.0. Sổ do bản cũ để lại, chưa nâng cấp, thì mục đó tính là không có gì. */
    private val LATER = mapOf("facts" to "fact", "fields" to "field", "dossiers" to "dossier", "links" to "dossier_note")

    fun <T> open(f: File, use: (SQLiteDatabase) -> T): T = SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READWRITE).use(use)
    fun has(d: SQLiteDatabase, table: String) = one(d, "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='$table'") != "0"
    fun one(d: SQLiteDatabase, q: String): String = d.rawQuery(q, null).use { if (it.moveToFirst()) it.getString(0) ?: "" else "" }

    /** Gộp mọi giao dịch còn trong -wal vào tệp chính. Sau bước này data.db đứng một mình vẫn đủ. */
    fun fold(f: File) {
        open(f) { d ->
            d.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { if (it.moveToFirst() && it.getInt(0) != 0) throw IOException("Cơ sở dữ liệu đang bận") }
            if (one(d, "PRAGMA journal_mode=DELETE") != "delete") throw IOException("Không gộp được cơ sở dữ liệu")
        }
        if (File(f.path + "-wal").length() > 0) throw IOException("Không gộp được cơ sở dữ liệu")
        File(f.path + "-wal").delete(); File(f.path + "-shm").delete()
    }

    /** blobs: thư mục tệp đính kèm. hash = true: đọc và băm lại từng tệp. */
    fun check(f: File, blobs: File, hash: Boolean = false): Report = open(f) { d ->
        val bad = ArrayList<String>()
        fun none(q: String, m: String) { val n = one(d, "SELECT COUNT(*) FROM ($q)").toLong(); if (n > 0) bad += "$m ($n)" }
        if (one(d, "PRAGMA integrity_check") != "ok") return@open Report(emptyMap(), emptyList(), listOf("Cơ sở dữ liệu bị hỏng"), false)
        if (d.rawQuery("PRAGMA foreign_key_check", null).use { it.count } > 0) bad += "Có liên kết trỏ tới mục không tồn tại"
        none("SELECT 1 FROM sqlite_master WHERE type IN ('trigger','view')", "Có mục lạ")
        none("SELECT 1 FROM note WHERE id='' OR state NOT IN ('saved','draft') OR createdAt<0", "Ghi nhớ có trạng thái sai")
        none("SELECT 1 FROM note n WHERE parentId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM note p WHERE p.id=n.parentId)", "Nháp sửa mất bản gốc")
        none("SELECT 1 FROM note n WHERE collectionId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM collection c WHERE c.id=n.collectionId)", "Ghi nhớ trỏ tới nhóm không tồn tại")
        none("SELECT 1 FROM attachment WHERE size<0 OR position<0 OR textState NOT IN ('none','pending','running','done','partial','failed')", "Tệp đính kèm có trạng thái sai")
        none("SELECT 1 FROM piece WHERE page<0 OR state NOT IN ('waiting','reading','done','empty','failed')", "Trang có trạng thái sai")
        if (has(d, "fact")) none("SELECT 1 FROM fact WHERE page<0 OR value='' OR state NOT IN ('ok','hidden')", "Thông tin đã xác nhận có trạng thái sai")
        val lost = ArrayList<Lost>()
        val seen = HashMap<String, Boolean>()
        d.rawQuery("SELECT a.sha256, a.size, a.name, CASE WHEN n.title<>'' THEN n.title ELSE substr(n.body,1,60) END FROM attachment a JOIN note n ON n.id=a.noteId WHERE a.originId IS NULL OR n.parentId IS NOT NULL", null).use { q ->
            while (q.moveToNext()) {
                val s = q.getString(0)
                if (!s.matches(SHA)) { if ("Mã tệp không hợp lệ" !in bad) bad += "Mã tệp không hợp lệ"; continue }
                val ok = seen.getOrPut(s) { File(blobs, s).let { it.isFile && it.length() == q.getLong(1) && (!hash || sha(it) == s) } }
                if (!ok) lost += Lost(q.getString(3).ifBlank { "Chưa đặt tên" }, q.getString(2), s)
            }
        }
        val idx = one(d, "SELECT COUNT(*) FROM note WHERE state='saved' AND id NOT IN (SELECT noteId FROM note_fts)") == "0" && one(d, "SELECT COUNT(*) FROM note_fts") == one(d, COUNTS[0].second)
        Report(COUNTS.associate { (k, q) -> k to if (LATER[k]?.let { !has(d, it) } == true) 0 else one(d, q).toInt() }, lost.distinctBy { it.sha + it.note }, bad, idx)
    }

    fun sha(f: File): String { val m = MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; m.update(b, 0, n) } }; return m.digest().joinToString("") { "%02x".format(it) } }
}

/**
 * Đổi sổ có nhật ký. Chạy lúc mở app, trước khi ai mở cơ sở dữ liệu.
 *   ready  : sổ mới (src) đã kiểm; sổ đang dùng chưa bị đụng
 *   leaving: đang chuyển sổ đang dùng ra chỗ giữ (out)
 *   entering: đang đưa sổ mới vào
 *   checking: sổ mới đã vào chỗ, đang kiểm lại
 *   back   : có trục trặc, đang trả sổ cũ về chỗ
 * Bước nào cũng chạy lại được. Sổ cũ chỉ bị bỏ khi người dùng xóa hoặc khi có lần đổi sổ mới hơn đã thành công.
 */
class Swap(private val p: Place) {
    private val log = File(p.work, "nhat-ky.json")
    private val prev = File(p.work, "so-truoc.json")
    private val said = File(p.work, "ket-qua.json")
    private val now = File(p.work, "so-dang-dung.json")

    /** Chỉ dùng để thử: được gọi trước từng thao tác với tên của nó. */
    var hook: (String) -> Unit = {}

    private fun read(f: File) = runCatching { JSONObject(f.readText()) }.getOrNull()
    private fun write(f: File, j: JSONObject) {
        p.work.mkdirs()
        val t = File(f.path + ".tam")
        FileOutputStream(t).use { it.write(j.toString().toByteArray()); it.fd.sync() }
        if (!t.renameTo(f)) throw IOException("Không ghi được nhật ký")
    }

    val pending get() = log.exists()
    /** Sổ trước lần đổi gần nhất, dùng cho Quay lại. */
    val previous: File? get() = read(prev)?.optString("dir")?.let { File(p.work, it) }?.takeIf { File(it, DB).isFile }
    val previousNotes get() = read(prev)?.optInt("notes") ?: 0
    /** Kết quả một lần đổi. bad null: chưa băm lại từng tệp. Còn giữ cho tới khi người dùng bấm Đóng. */
    class News(val id: String, val ok: Boolean, val text: String, val bad: Int?)
    fun news(): News? = read(said)?.let { News(it.optString("id"), it.optBoolean("ok"), it.optString("text"), if (it.has("bad")) it.getInt("bad") else null) }
    fun result(): Pair<Boolean, String>? = news()?.let { it.ok to it.text }
    fun verified(bad: Int) { read(said)?.let { write(said, it.put("bad", bad)) } }
    /** Mã sổ đang dùng, đổi sau mỗi lần đổi sổ thành công. */
    val current: String get() = read(now)?.optString("id") ?: "goc"
    fun clearResult() { said.delete() }

    /** Ghi nhật ký cho một lần đổi. src phải là sổ đã kiểm, nằm trong work. */
    fun begin(src: File, counts: Map<String, Int>, kind: String) {
        val id = java.lang.Long.toString(System.currentTimeMillis(), 36)
        write(log, JSONObject().put("id", id).put("kind", kind).put("step", "ready").put("src", src.name).put("out", "$id-cu").put("expect", JSONObject(counts)))
    }

    private class Item(val live: File, val name: String)
    private val items get() = listOf(Item(File(p.db.path + "-wal"), "$DB-wal"), Item(File(p.db.path + "-shm"), "$DB-shm"), Item(p.db, DB), Item(p.blobs, "files"), Item(p.rec, "rec"))
    private fun mv(a: File, b: File, what: String) { hook(what); b.parentFile!!.mkdirs(); if (!a.renameTo(b)) throw IOException("Không chuyển được $what") }

    /** Trả về null nếu app mở được bình thường; nếu không thì trả lý do, và app không được đụng vào dữ liệu. */
    fun resume(): String? {
        val j = read(log)
        if (j == null) { return if (log.exists()) "Không đọc được nhật ký đổi dữ liệu. Dữ liệu vẫn còn trong máy." else null }
        val src = File(p.work, j.getString("src")); val out = File(p.work, j.getString("out"))
        fun step(s: String) { hook("ghi-$s"); write(log, j.put("step", s)) }
        return try {
            try {
                if (j.getString("step") == "ready") {
                    Book.fold(File(src, DB))
                    // Sổ đang dùng có thể bị tắt ngang nên còn giao dịch trong -wal: gộp trước khi chuyển.
                    // Nếu sổ này hỏng không gộp được thì vẫn chuyển nguyên cả bộ tệp, không bỏ tệp nào.
                    if (p.db.exists()) { hook("gop"); j.put("notes", runCatching { Book.fold(p.db); Book.open(p.db) { Book.one(it, Book.COUNTS[0].second).toInt() } }.getOrDefault(-1)) }
                    step("leaving")
                }
                if (j.getString("step") == "leaving") {
                    for (i in items) { val to = File(out, i.name); if (i.live.exists() && !to.exists()) mv(i.live, to, "ra-${i.name}") }
                    j.put("had", org.json.JSONArray(items.map { it.name }.filter { File(src, it).exists() }))
                    step("entering")
                }
                if (j.getString("step") == "entering") {
                    for (i in items) { val from = File(src, i.name); if (from.exists()) mv(from, i.live, "vao-${i.name}") }
                    step("checking")
                }
                if (j.getString("step") == "checking") {
                    hook("kiem")
                    val r = Book.check(p.db, p.blobs)
                    val want = j.getJSONObject("expect")
                    for ((k, n) in r.counts) if (want.optInt(k, n) != n) throw IOException("Số liệu sau khi đổi không khớp")
                    if (r.problems.isNotEmpty() || r.counts.isEmpty()) throw IOException("Sổ vừa đổi không đạt kiểm tra")
                    if (r.lost.size > want.optInt("lost")) throw IOException("Sổ vừa đổi thiếu tệp")
                    done(j, out, r)
                }
                if (j.getString("step") != "back") return null
            } catch (e: Exception) {
                if (e is Halt) throw e
                j.put("why", e.message ?: ""); step("back")
            }
            val had = j.optJSONArray("had")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            back(src, out, had)
            hook("ghi-ket-qua")
            write(said, JSONObject().put("id", j.optString("id")).put("ok", false).put("text", "Chưa đổi được dữ liệu" + j.optString("why").let { if (it.isEmpty()) "." else ": $it." } + " App đã trả lại đúng dữ liệu đang dùng trước đó."))
            log.delete(); null
        } catch (e: Exception) { if (e is Halt) throw e; "Chưa sắp xếp xong dữ liệu (${e.message}). Dữ liệu vẫn còn trong máy, chưa mục nào bị xóa." }
    }

    private fun done(j: JSONObject, out: File, r: Report) {
        val old = read(prev)?.optString("dir")
        hook("ghi-so-truoc")
        if (File(out, DB).exists()) write(prev, JSONObject().put("dir", out.name).put("notes", j.optInt("notes"))) else prev.delete()
        hook("ghi-ket-qua")
        write(now, JSONObject().put("id", j.getString("id")))
        write(said, JSONObject().put("id", j.getString("id")).put("ok", true).put("text", (if (j.getString("kind") == "undo") "Đã quay lại sổ trước" else "Đã khôi phục") + ": ${r.counts["notes"]} ghi nhớ, ${r.counts["attachments"]} tệp đính kèm." + j.optInt("notes", -1).let { if (it >= 0) " Sổ trước đó có $it ghi nhớ, vẫn giữ để quay lại." else "" }))
        j.put("step", "done"); hook("ghi-done"); log.delete()
        if (old != null && old != out.name) File(p.work, old).deleteRecursively()
        File(p.work, j.getString("src")).deleteRecursively()
    }

    /**
     * Trả sổ cũ về chỗ. had: các mục sổ mới có lúc bắt đầu vào chỗ. Mục nào trong đó đã rời src thì thứ đang ở chỗ dùng là của sổ mới.
     * Chết giữa chừng rồi chạy lại vẫn đúng, vì mỗi mục tự cho biết nó đang ở đâu.
     */
    private fun back(src: File, out: File, had: List<String>) {
        for (i in items) if (i.name in had && !File(src, i.name).exists() && i.live.exists()) mv(i.live, File(src, i.name), "tra-${i.name}")
        for (i in items) File(out, i.name).let { if (it.exists() && !i.live.exists()) mv(it, i.live, "ve-${i.name}") }
    }

    /** Dọn thư mục không còn ai nhắc tới. Chỉ gọi khi không có lần đổi nào dang dở. */
    fun tidy() { if (pending) return; val keep = read(prev)?.optString("dir"); p.work.listFiles()?.forEach { if (it.isDirectory && it.name != keep && it.name != "moi" && it.name != "ra") it.deleteRecursively() } }
    fun forget() { if (!pending) { previous?.deleteRecursively(); prev.delete() } }

    /** Ngoại lệ chỉ dùng trong bài thử để giả lập chết tiến trình: không được xử lý như lỗi thường. */
    class Halt : RuntimeException()
    companion object { const val DB = "data.db" }
}
