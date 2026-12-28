package vn.tomtom.nhonhanh.data

import android.net.Uri
import android.os.CancellationSignal
import androidx.room.withTransaction
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import vn.tomtom.nhonhanh.core.*
import vn.tomtom.nhonhanh.core.Text
import java.io.File
import java.util.UUID

enum class Kind(val label: String) { ALL("Tất cả"), IMAGE("Ảnh"), SHOT("Ảnh màn hình"), TEXT("Văn bản"), CHECK("Checklist"), LINK("Link"), DOC("Tài liệu"), AUDIO("Âm thanh") }

data class Filter(val kind: Kind = Kind.ALL, val collection: String? = null, val from: Long? = null, val marked: Boolean = false, val reminded: Boolean = false, val newest: Boolean = false, val to: Long? = null, val tag: String? = null, val source: String? = null, val dossier: String? = null, val temp: Boolean? = null) {
    /** Có điều kiện nào ngoài cách sắp xếp không. */
    val narrows get() = copy(newest = false) != Filter()
}

/** fileId và page: chỗ khớp nằm ở tệp nào, trang nào; null nếu khớp ở phần người dùng viết. part: số, mã trong từ khóa chỉ trùng một phần với số trong ghi nhớ này. */
data class Hit(val full: Full, val snippet: String?, val where: String, val fileId: String?, val page: Int, val marks: List<Term> = emptyList(), val part: Boolean = false)
/** near: các từ gần giống đã dùng thay từ gõ vào; rỗng nghĩa là khớp đúng. parts: trong total có bao nhiêu kết quả chỉ trùng một phần số, luôn xếp sau. */
data class Found(val total: Int, val hits: List<Hit>, val near: List<String> = emptyList(), val parts: Int = 0)
/** Ghi nhớ liên quan và lý do, để người dùng hiểu vì sao nó hiện ra. */
data class Kin(val full: Full, val why: String)

/** Chữ nguồn hiện có của ghi nhớ: phần người dùng viết trước, rồi từng trang theo thứ tự tệp. */
fun partsOf(full: Full, pieces: List<Piece>): List<Part> = listOf(Part(full.note.title + "\n" + full.note.body)) +
    pieces.filter { it.text.isNotBlank() }.sortedBy { p -> full.files.indexOfFirst { it.id == p.attachmentId } * 100_000L + p.page }.map { Part(it.text.take(20_000), it.attachmentId, it.page) }
fun waitingOf(full: Full) = full.files.filter { it.textState == TextState.PENDING || it.textState == TextState.RUNNING }.map { it.id }.toSet()

/** Một lần hoàn thành ghi nhớ tạm: đủ để hoàn tác đúng lần đó. at: mốc vào Thùng rác, cũng là dấu nhận ra lần này. plan: lịch nhắc vừa bị dừng. */
data class Finished(val id: String, val at: Long, val plan: Plan?)

/** onChange được gọi sau khi một ghi nhớ đổi trạng thái, để cập nhật lịch nhắc. onFiles: có tệp mới cần đọc chữ. */
class Repo(private val db: Db, val files: FileStore, private val onChange: suspend (String) -> Unit = {}, private val onFiles: () -> Unit = {}) {
    val dao = db.dao()

    // Thứ tự khóa luôn là editLock rồi blobLock. Luôn giữ khóa trên luồng IO, vì màn hình có thể chờ ghi nháp khi app bị ẩn.
    private val blobLock = Mutex()
    private val editLock = Mutex()
    private suspend fun <T> editing(f: suspend () -> T): T = withContext(Dispatchers.IO) { editLock.withLock { f() } }
    private fun now() = System.currentTimeMillis()
    private fun uid() = UUID.randomUUID().toString()

    // ---- Nháp ----

    /** id do nơi gọi cấp trước, nên nhận chia sẻ lặp lại hay xoay máy cũng chỉ có một nháp. */
    suspend fun newDraft(source: String = "", title: String = "", body: String = "", id: String = uid()): String {
        dao.insert(Note(id = id, source = source, title = title, body = body, createdAt = now(), updatedAt = now()))
        return id
    }

    /** Mở nháp sửa cho ghi nhớ đã lưu; đang sửa dở thì mở lại đúng nháp cũ. */
    suspend fun startEdit(id: String): String? = editing {
        db.withTransaction {
            dao.copyOf(id)?.let { return@withTransaction it.note.id }
            val f = dao.get(id) ?: return@withTransaction null
            val c = uid()
            dao.insert(f.note.copy(id = c, parentId = id, state = "draft", pinned = false, archived = false, deletedAt = null, updatedAt = now()))
            f.files.forEach { dao.insert(it.copy(id = uid(), noteId = c, originId = it.id, textState = TextState.NONE)) }
            f.tags.forEach { dao.insert(it.copy(noteId = c)) }
            f.fields.forEach { dao.put(it.copy(noteId = c)) }
            // Nháp mang theo hồ sơ của bản gốc: màn Sửa thấy đúng, thêm bớt trên nháp, bản gốc chỉ đổi khi bấm Lưu.
            dao.links(id).forEach { dao.insert(it.copy(noteId = c)) }
            c
        }
    }

    suspend fun typing(id: String, title: String, body: String, tags: String? = null, fields: Map<String, String>? = null, taken: Map<String, Fact> = emptyMap()) = editing {
        db.withTransaction { if (dao.typing(id, title, body, now()) > 0) { if (tags != null) writeTags(id, tags); if (fields != null) writeFields(id, fields, taken) } }
    }

    /**
     * Ô để trống thì không lưu dòng nào. Nhãn lấy theo mẫu đang dùng; ô ngoài mẫu giữ nhãn cũ.
     * taken: ô nào vừa nhận từ gợi ý nào. Nhận nguyên giá trị thì chưa tính là đã xác nhận; người dùng gõ khác đi thì là đã sửa, vẫn nhớ nguồn cũ.
     */
    private suspend fun writeFields(id: String, fields: Map<String, String>, taken: Map<String, Fact> = emptyMap()) {
        val form = Form.of(dao.get(id)?.note?.template); val old = dao.fields(id).associateBy { it.key }
        dao.clearFields(id)
        val order = form?.slots?.map { it.key }.orEmpty()
        fields.filterValues { it.isNotBlank() }.entries.sortedBy { e -> order.indexOf(e.key).let { if (it < 0) 100 + (old[e.key]?.position ?: 0) else it } }
            .forEachIndexed { i, (k, raw) ->
                val v = raw.trim().take(4000); val o = old[k]; val t = taken[k]
                val f = Field(id, k, form?.slot(k)?.label ?: o?.label ?: Form.entries.firstNotNullOfOrNull { it.slot(k) }?.label ?: k, v, i)
                dao.put(when {
                    t != null -> f.copy(raw = t.raw, attachmentId = t.file?.takeIf { dao.file(it) != null }, page = t.page, fromFile = t.file != null, sure = v != t.value || o != null && o.sure && o.value == v && o.raw == t.raw)
                    o != null -> f.copy(raw = o.raw, attachmentId = o.attachmentId, page = o.page, fromFile = o.fromFile, sure = o.sure || v != o.value)
                    else -> f
                })
            }
    }
    /**
     * Người dùng đã kiểm một ô: giá trị này là đúng. fresh: nguồn cũ không còn khớp và người dùng đã kiểm lại, nên thôi gắn với nguồn đó.
     * Đang có bản sửa dở mà ô ấy chưa bị sửa khác đi thì bản sửa cũng nhận theo, để lúc lưu không quay về giá trị cũ.
     */
    suspend fun checkField(noteId: String, key: String, value: String, fresh: Boolean = false) = editing { db.withTransaction {
        val o = dao.fields(noteId).firstOrNull { it.key == key } ?: return@withTransaction
        suspend fun put(f: Field) = dao.put(f.copy(value = value.trim().take(4000), sure = true).let { if (fresh) it.copy(raw = null, attachmentId = null, page = 0, fromFile = false) else it })
        dao.copyOf(noteId)?.fields?.firstOrNull { it.key == key && it.value == o.value }?.let { put(it) }
        put(o); index(noteId)
    } }
    /** Đổi hoặc bỏ mẫu trên nháp. Mọi giá trị đã điền đều được giữ; chỉ ô cùng ý nghĩa mới vào ô của mẫu mới, ô khác giữ nhãn cũ. */
    suspend fun form(id: String, form: Form?) = editing {
        db.withTransaction { dao.get(id)?.takeIf { it.note.state == "draft" }?.let { f -> dao.update(f.note.copy(template = form?.code, updatedAt = now())); writeFields(id, f.fields.associate { it.key to it.value }) }; Unit }
    }

    /** Nháp có khác bản gốc không. Nháp mới thì hỏi: có gì để giữ không. */
    suspend fun changed(id: String): Boolean {
        val d = dao.get(id) ?: return false
        val p = d.note.parentId?.let { dao.get(it) } ?: return d.note.title.isNotBlank() || d.note.body.isNotBlank() || d.files.isNotEmpty() || d.tags.isNotEmpty() || d.rawFields.isNotEmpty() || dao.intakeOf(id).isNotEmpty()
        return d.note.title.trim() != p.note.title || d.note.body.trimEnd() != p.note.body || d.note.collectionId != p.note.collectionId || d.note.template != p.note.template || d.note.temp != p.note.temp || d.fields.map { it.key to it.value } != p.fields.map { it.key to it.value } ||
            d.tags.map { it.norm }.toSet() != p.tags.map { it.norm }.toSet() || d.files.map { it.originId } != p.files.map { it.id } || dao.dossiersOf(id).toSet() != dao.dossiersOf(p.note.id).toSet() || dao.intakeOf(id).any { it.state != Intake.DONE }
    }

    /**
     * Lưu nháp trong một giao dịch: hoặc đổi hết, hoặc không đổi gì. Trả về id ghi nhớ đã lưu, null nếu chưa có gì để lưu.
     * Bấm nhiều lần vẫn là một bản ghi vì cùng một id.
     */
    suspend fun save(id: String, title: String, body: String, tags: String? = null, fields: Map<String, String>? = null, taken: Map<String, Fact> = emptyMap(), plan: Plan? = null, temp: Boolean? = null): String? = editing {
        var dropped = emptyList<String>()
        val out = blobLock.withLock {
            val r = db.withTransaction {
                val d = dao.get(id) ?: return@withTransaction null
                val t = title.trim()
                val b = body.trimEnd()
                if (t.isEmpty() && b.isBlank() && d.files.isEmpty() && (fields?.values?.all { it.isBlank() } ?: d.rawFields.isEmpty()) && dao.intakeOf(id).isEmpty()) return@withTransaction null
                if (tags != null) writeTags(id, tags)
                if (fields != null) writeFields(id, fields, taken)
                val url = Text.firstUrl("$b\n$t")
                val p = d.note.parentId?.let { dao.get(it) }
                if (p == null) {
                    dao.update(d.note.copy(title = t, body = b, url = url, state = "saved", parentId = null, temp = temp ?: d.note.temp,
                        createdAt = if (d.note.state == "draft") now() else d.note.createdAt, updatedAt = now()))
                    // Ghi nhớ và lịch nhắc vào cùng một giao dịch. Mỗi ghi nhớ chỉ có một lịch, nên lưu lại không sinh lịch thứ hai. Báo thức chỉ được hẹn sau khi giao dịch này xong.
                    if (plan != null) dao.put(Reminder.of(id, plan))
                    index(id)
                    return@withTransaction id
                }
                val keep = d.files.mapNotNull { it.originId }.toSet()
                val gone = p.files.filter { it.id !in keep }
                gone.forEach { dao.deleteFile(it.id) }
                d.files.forEachIndexed { i, a ->
                    val o = a.originId?.let { dao.file(it) }
                    if (o != null) dao.update(o.copy(position = i)) else dao.update(a.copy(noteId = p.note.id, originId = null, position = i))
                }
                val names = dao.get(id)!!.tags
                dao.clearTags(p.note.id)
                names.forEach { dao.insert(it.copy(noteId = p.note.id)) }
                dao.clearFields(p.note.id); dao.fields(id).forEach { dao.put(it.copy(noteId = p.note.id)) }
                // Hồ sơ đổi cùng giao dịch với nội dung. Liên kết giữ nguyên thì không đụng tới, nên thứ tự trong hồ sơ không xáo trộn.
                val want = dao.dossiersOf(id).toSet(); val had = dao.dossiersOf(p.note.id).toSet(); val t0 = now()
                (had - want).forEach { dao.unlink(it, p.note.id); dao.touch(it, t0) }
                (want - had).forEach { dao.insert(Link(it, p.note.id, t0)); dao.touch(it, t0) }
                dao.moveIntake(id, p.note.id)   // tệp đang chép dở đi theo sang ghi nhớ thật
                dao.delete(id)
                dao.update(p.note.copy(title = t, body = b, url = url, collectionId = d.note.collectionId, template = d.note.template, temp = d.note.temp, updatedAt = now()))
                index(p.note.id)
                dropped = gone.map { it.sha256 }
                p.note.id
            }
            dropUnused(dropped)
            r
        }
        if (out != null) onChange(out)
        out
    }

    /**
     * Nháp mới chỉ có tệp, không có chữ: đợi tới khi có tệp vào được hoặc mọi tệp đều đã có kết quả. true: không tệp nào chép được.
     * Tiêu đề không tính là nội dung, vì app gửi thường tự đặt.
     */
    suspend fun noFileCame(id: String, body: String, fields: Map<String, String>?): Boolean {
        val d = dao.get(id) ?: return false
        if (d.note.parentId != null || body.isNotBlank() || d.files.isNotEmpty() || (fields?.values?.any { it.isNotBlank() } ?: d.rawFields.isNotEmpty())) return false
        val l = dao.watchIntake(id).first { l -> l.none { it.state == Intake.WAITING } || l.any { it.state == Intake.DONE } }
        return l.any { it.state == Intake.FAILED } && dao.get(id)?.files.isNullOrEmpty()
    }

    /** Bỏ nháp. Bản gốc (nếu có) chưa hề bị đụng tới nên giữ nguyên trạng. */
    suspend fun discard(id: String) = editing { if (dao.get(id)?.note?.state == "draft") erase(id) }

    // ---- Tệp ----

    /** Bước 1: ghi sổ toàn bộ tệp được giao, cùng giao dịch với nháp, trước khi chép byte nào. */
    suspend fun receive(noteId: String, uris: List<Uri>, source: String = "", title: String = "", body: String = "") {
        val rows = record(noteId, uris, source, title, body)
        // Tên và kích thước để người dùng biết đang thiếu tệp nào. Lỗi ở đây không ảnh hưởng sổ.
        // Chạy riêng và chỉ đợi một chút: nơi chứa tệp không trả lời thì vẫn chép tiếp, không đứng ở bước hỏi tên.
        val names = copies.launch { rows.forEach { i -> runCatching { files.info(Uri.parse(i.uri))?.let { dao.nameIntake(i.id, it.first, it.second) } } } }
        withTimeoutOrNull(2000) { names.join() }
    }

    private suspend fun record(noteId: String, uris: List<Uri>, source: String, title: String, body: String) = db.withTransaction {
        newDraft(source, title, body, noteId)
        val from = dao.intakeOf(noteId).size
        uris.mapIndexed { i, u -> Intake(uid(), noteId, u.toString(), null, from + i, createdAt = now()) }.also { dao.addIntake(it) }
    }

    /** Việc chép chạy ở đây, không thuộc về màn hình hay lần gọi nào, nên một tệp kẹt không giữ chân ai. */
    private val copies = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val copying = ConcurrentHashMap<String, Deferred<Boolean>>()
    private val turn = Mutex()
    /** Im lặng quá mức này thì nhường lượt cho tệp sau, vẫn chép tiếp ở phía sau. */
    var quietMs = 5_000L
    /** Im lặng quá mức này thì coi là không chép được, để người dùng chọn lại. */
    var stallMs = 90_000L
    private fun mono() = System.nanoTime() / 1_000_000

    /**
     * Bước 2: chép từng tệp đang chờ. Cũng được gọi lúc mở app để làm nốt phiên bị ngắt.
     * Tệp vào ghi nhớ và dòng sổ của nó đổi sang done trong MỘT giao dịch, nên chạy lại không sinh bản trùng.
     * Bình thường chép lần lượt để giữ đúng thứ tự đã chọn; chỉ khi một nguồn không phản hồi thì tệp sau mới đi trước.
     */
    suspend fun copyWaiting() {
        val mine = turn.withLock {
            dao.waitingIntake().map { id ->
                copying[id] ?: run {
                    val beat = AtomicLong(mono())
                    val j = copies.async(start = CoroutineStart.LAZY) { copyOne(id, beat) }
                    copying[id] = j; j.invokeOnCompletion { copying.remove(id, j) }; j.start()
                    while (withTimeoutOrNull(250) { j.join(); true } == null) if (mono() - beat.get() > quietMs) break
                    j
                }
            }
        }
        // Tệp đã vào thì đọc chữ ngay, không đợi tệp còn kẹt.
        val (done, late) = mine.partition { it.isCompleted }
        if (done.count { it.await() } > 0) onFiles()
        if (late.count { it.await() } > 0) onFiles()
    }

    private suspend fun copyOne(id: String, beat: AtomicLong): Boolean {
        val from = dao.intake(id)?.takeIf { it.state == Intake.WAITING }?.uri ?: return false
        return try { put(id, fetch(Uri.parse(from), beat)) } catch (e: Exception) {
            if (e is CancellationException) throw e
            dao.markIntake(id, Intake.FAILED, (e as? java.io.IOException)?.message?.takeIf { it.any { c -> c.code > 127 } } ?: "Chưa chép được, app gửi không cho đọc nữa")
            false
        }
    }

    /** Đọc tệp từ nơi khác nhưng không chờ vô hạn. Nguồn có thể kẹt trong lời gọi hệ thống không ngắt được, nên bỏ lại luồng đó và đi tiếp. */
    private suspend fun fetch(uri: Uri, beat: AtomicLong): Imported {
        val end = AtomicInteger(); val stop = CancellationSignal()
        val r = copies.async {
            val i = files.read(uri, stop) { beat.set(mono()) }
            if (!end.compareAndSet(0, 1)) { i.tmp.delete(); throw java.io.IOException(DEAD) }
            i
        }
        while (true) {
            if (withTimeoutOrNull(500) { r.join(); true } != null) return r.await()
            if (mono() - beat.get() > stallMs && end.compareAndSet(0, 2)) { runCatching { stop.cancel() }; throw java.io.IOException(DEAD) }
        }
    }

    /** Hỏi tên tệp, không đợi quá hai giây. */
    private suspend fun nameOf(uri: Uri): String? { val j = copies.async { files.info(uri)?.first }; return withTimeoutOrNull(2000) { j.await() } }

    /** Chọn lại đúng một tệp thiếu. Các dòng khác giữ nguyên. */
    suspend fun refill(intake: String, uri: Uri) { dao.refillIntake(intake, uri.toString(), nameOf(uri)); copyWaiting() }

    /** Chọn lại nhiều tệp: khớp theo tên trước, còn lại theo thứ tự. Chọn thiếu thì phần chưa chọn vẫn nằm trong danh sách thiếu. */
    suspend fun refillMany(noteId: String, uris: List<Uri>) {
        val left = dao.intakeOf(noteId).filter { it.state == Intake.FAILED }.toMutableList()
        val picked = uris.map { it to nameOf(it) }.toMutableList()
        fun put(i: Intake, u: Uri) = i.id to u
        val plan = ArrayList<Pair<String, Uri>>()
        picked.toList().forEach { p -> left.firstOrNull { it.name != null && it.name == p.second }?.let { plan += put(it, p.first); left -= it; picked -= p } }
        while (left.isNotEmpty() && picked.isNotEmpty()) plan += put(left.removeAt(0), picked.removeAt(0).first)
        db.withTransaction { plan.forEach { (i, u) -> dao.refillIntake(i, u.toString(), null) } }
        if (picked.isNotEmpty()) receive(noteId, picked.map { it.first })
        copyWaiting()
    }

    /** Người dùng xác nhận bỏ các tệp thiếu. */
    suspend fun giveUp(noteId: String) = db.withTransaction { dao.dropFailed(noteId); dao.tidyIntake(noteId) }

    suspend fun retryIntake(noteId: String) { dao.intakeOf(noteId).filter { it.state == Intake.FAILED }.forEach { dao.markIntake(it.id, Intake.WAITING, null) }; copyWaiting() }

    private suspend fun put(intake: String, i: Imported): Boolean {
        try {
            return blobLock.withLock {
                val was = files.file(i.sha).exists()
                files.commit(i)
                val ok = db.withTransaction {
                    // Người dùng đã bấm Bỏ trong lúc chép: sổ không còn dòng này thì không gắn vào đâu cả.
                    val row = dao.intake(intake)?.takeIf { it.state == Intake.WAITING } ?: return@withTransaction false
                    if (row.again && dao.hasSha(row.noteId, i.sha) > 0) {
                        dao.markIntake(intake, Intake.FAILED, "Tệp vừa chọn đã có trong ghi nhớ này. Hãy chọn đúng tệp còn thiếu.")
                        return@withTransaction false
                    }
                    add(row.noteId, uid(), i)
                    dao.markIntake(intake, Intake.DONE, null)
                    dao.tidyIntake(row.noteId)
                    true
                }
                if (!ok && !was) dropUnused(listOf(i.sha))
                ok
            }
        } finally { i.tmp.delete() }
    }

    private suspend fun add(noteId: String, id: String, i: Imported) {
        val read = i.mime.startsWith("image/") || i.mime == "application/pdf"
        val ms = if (i.mime.startsWith("audio/")) files.duration(i.sha) else null
        dao.insert(Attachment(id, noteId, null, dao.nextPos(noteId), i.name, i.mime, i.size, i.sha, ms, textState = if (read) TextState.PENDING else TextState.NONE, createdAt = now()))
        index(noteId)
    }

    /** Chép ngay một tệp và trả lỗi nếu có. */
    suspend fun attach(noteId: String, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) { runCatching {
        val i = files.read(uri)
        try { blobLock.withLock { files.commit(i); db.withTransaction { add(noteId, uid(), i) } } } finally { i.tmp.delete() }
        onFiles()
    } }

    /** Nhận bản ghi âm của phiên session. Gọi lại với cùng phiên thì không thêm gì nữa. */
    suspend fun attachRecording(session: String, noteId: String, f: File, name: String, mime: String): Result<Unit> = withContext(Dispatchers.IO) { runCatching {
        if (dao.session(session) != null) return@runCatching
        val i = files.readLocal(f, name, mime)
        try {
            blobLock.withLock {
                files.commit(i)
                db.withTransaction { if (dao.insert(RecSession(session, i.sha, now())) >= 0) { newDraft(id = noteId); add(noteId, "rec-$session", i) } }
            }
        } finally { i.tmp.delete() }
    } }

    /** Chỉ dùng trong nháp. Ghi nhớ vừa được lưu xong thì không bỏ nữa, trả về false. */
    suspend fun detach(a: Attachment): Boolean = withContext(Dispatchers.IO) {
        blobLock.withLock {
            if (dao.get(a.noteId)?.note?.state != "draft") return@withLock false
            dao.deleteFile(a.id)
            dropUnused(listOf(a.sha256))
            true
        }
    }

    /** Chỉ xóa tệp vật lý khi không còn ghi nhớ hay nháp nào dùng. Gọi khi đang giữ blobLock. */
    private suspend fun dropUnused(shas: List<String>) = shas.distinct().forEach { if (it !in frozen && dao.refs(it) == 0) files.deleteBlob(it) }

    /** Bỏ hết chỉ mục cũ rồi dựng lại từ tiêu đề, nội dung, tag, tên tệp, chữ đã đọc và tóm tắt gốc. */
    suspend fun reindexAll(progress: (Float) -> Unit = {}) {
        val ids = dao.savedIds(); var n = 0
        dao.clearIndexes()
        ids.chunked(200).forEach { l -> db.withTransaction { l.forEach { index(it, true) } }; n += l.size; progress(n.toFloat() / ids.size) }
        stamp()
    }

    private suspend fun stamp() = withContext(Dispatchers.IO) { db.openHelper.writableDatabase.execSQL("PRAGMA application_id=${Db.INDEX}") }
    /** Sổ dùng cách dựng chỉ mục cũ thì dựng lại từng phần. Không xóa trước, nên trong lúc đó vẫn tìm được như cũ. Bị tắt giữa chừng thì lần mở sau làm lại. */
    suspend fun freshenIndex(): Boolean {
        val now = withContext(Dispatchers.IO) { db.openHelper.writableDatabase.query("PRAGMA application_id").use { it.moveToFirst(); it.getInt(0) } }
        if (now == Db.INDEX) return false
        dao.savedIds().chunked(50).forEach { l -> db.withTransaction { l.forEach { index(it) } } }
        stamp(); return true
    }

    /** Dừng mọi đọc ghi cơ sở dữ liệu, từ màn hình, widget, nhắc việc, đọc chữ hay nhận tệp. Việc đang dở được làm cho xong trước. */
    fun seal(ms: Long) = db.valve!!.close(ms)
    /** Mở lại sau khi không đổi sổ được: mọi việc đang xếp hàng chạy tiếp, không mất gì. */
    fun unseal() = db.valve!!.open()
    /** Hỏi thẳng, không qua van, để dùng được lúc van đang đóng. Không gọi trên luồng chính. */
    fun waitingNow(): Int = db.query("SELECT COUNT(*) FROM intake WHERE state='waiting'", null).use { it.moveToFirst(); it.getInt(0) }

    @Volatile private var frozen = emptySet<String>()

    /** Chụp ảnh nhất quán để sao lưu. Trong lúc đóng gói vẫn dùng app được; tệp vừa bị xóa chỉ được dọn sau khi gói xong. */
    suspend fun freeze(copy: () -> Unit): Set<String> = blobLock.withLock { db.withTransaction { copy(); dao.allSha().toSet() }.also { frozen = it } }
    suspend fun thaw() { frozen = emptySet(); sweep(0) }

    // ---- Chữ máy đọc ----

    /** Lưu kết quả một trang và cập nhật chỉ mục ngay, để tìm được phần đã đọc. Trả về false nếu tệp đã bị bỏ trong lúc đọc. */
    suspend fun machineText(id: String, page: Int, source: String, text: String, boxes: String?): Boolean = db.withTransaction {
        val a = dao.file(id) ?: return@withTransaction false
        val old = dao.piece(id, page)
        dao.put(Piece(id, page, source, text, old?.userText, boxes, now(), if (text.isBlank()) PageState.EMPTY else PageState.DONE))
        dao.progressed(id)
        index(a.noteId)
        true
    }

    suspend fun page(id: String, page: Int, state: String) = db.withTransaction {
        if (dao.file(id) == null) return@withTransaction false
        val p = dao.piece(id, page) ?: Piece(id, page, "ocr", updatedAt = now())
        dao.put(p.copy(state = state, tries = if (state == PageState.READING) p.tries + 1 else p.tries))
        true
    }

    /** Đọc lại riêng một trang. */
    suspend fun readPage(id: String, page: Int) {
        db.withTransaction { dao.piece(id, page)?.let { dao.put(it.copy(state = PageState.WAITING, tries = 0)) } }
        readAgain(id, ASKED)
    }

    suspend fun textDone(id: String, state: String, error: String? = null, pages: Int? = null) = db.withTransaction {
        dao.file(id)?.let { dao.update(it.copy(textState = state, textError = error, pages = pages ?: it.pages)) }
        Unit
    }

    /** text = null: quay về bản máy đọc. */
    suspend fun userText(id: String, page: Int, text: String?) = db.withTransaction {
        dao.file(id)?.let { a ->
            val old = dao.piece(id, page) ?: Piece(id, page, "manual", updatedAt = now())
            dao.put(old.copy(userText = text, updatedAt = now()))
            index(a.noteId)
        }
        Unit
    }

    /** mark: ghi chú cho bộ đọc, ví dụ người dùng đã đồng ý đọc các trang scan. */
    suspend fun readAgain(id: String, mark: String? = null) {
        dao.retryFailed(id)
        db.withTransaction { dao.file(id)?.let { dao.update(it.copy(textState = TextState.PENDING, textError = mark, attempts = 0)) } }
        onFiles()
    }

    // ---- Ghi nhớ ----

    private suspend fun writeTags(id: String, text: String) {
        dao.clearTags(id)
        text.split(',', '\n', '#').map { it.trim() }.filter { Text.index(it).isNotEmpty() }.forEach { dao.insert(Tag(id, Text.index(it), it.take(40))) }
    }

    /** Cập nhật chỉ mục. Gọi trong giao dịch. */
    private suspend fun index(id: String, fresh: Boolean = false) {
        if (!fresh) dao.clearIndex(id)
        val f = dao.get(id) ?: return
        if (f.note.state != "saved") return
        val text = dao.pieces(id).groupBy { it.attachmentId }
        val facts = dao.facts(id).filter { it.state == Known.OK }.joinToString("\n") { it.value }
        dao.insert(NoteFts(id, Text.book(f.note.title), Text.index(f.tags.joinToString("\n") { it.name }), Text.book(f.note.body + "\n" + f.note.source + "\n" + facts + "\n" + f.fields.joinToString("\n") { it.value }),
            f.files.joinToString(" ") { a -> Text.book(a.name + "\n" + text[a.id].orEmpty().joinToString("\n") { it.text }) }))
    }

    suspend fun edit(id: String, change: (Note) -> Note) {
        db.withTransaction { dao.get(id)?.let { dao.update(change(it.note).copy(id = id)) } }
        onChange(id)
    }

    suspend fun toggleCheck(id: String, line: Int) = db.withTransaction {
        dao.get(id)?.let { dao.update(it.note.copy(body = Checks.toggle(it.note.body, line), updatedAt = now())); index(id) }
        Unit
    }

    /** Nhận một gợi ý. Chỉ điền chỗ còn trống, không đè nội dung người dùng đã đặt. */
    suspend fun accept(id: String, title: String? = null, collection: String? = null, tag: String? = null) = db.withTransaction {
        dao.get(id)?.let { f ->
            dao.update(f.note.copy(title = if (title != null && f.note.title.isBlank()) title else f.note.title, collectionId = f.note.collectionId ?: collection, updatedAt = now()))
            if (tag != null) dao.insert(Tag(id, Text.index(tag), tag))
            index(id)
        }
        Unit
    }

    suspend fun trash(ids: List<String>) = ids.forEach { i -> edit(i) { it.copy(deletedAt = now()) } }
    suspend fun restore(id: String) = edit(id) { it.copy(deletedAt = null) }
    /** Khôi phục từ màn Thùng rác. Ghi nhớ tạm trở lại mà không tự chạy lịch nhắc cũ; người dùng đặt nhắc lại nếu cần. */
    suspend fun recover(id: String) { db.withTransaction { if (dao.get(id)?.note?.temp == true) dao.clearReminder(id) }; restore(id) }
    suspend fun archive(ids: List<String>, on: Boolean) = ids.forEach { i -> edit(i) { it.copy(archived = on) } }
    suspend fun move(ids: List<String>, collection: String?) = db.withTransaction { ids.forEach { i -> dao.get(i)?.let { dao.update(it.note.copy(collectionId = collection)) } } }

    suspend fun pin(ids: List<String>, on: Boolean) = ids.forEach { i -> edit(i) { it.copy(pinned = on) } }

    /** Thêm tag cho nhiều ghi nhớ. Trả về đúng những cặp vừa thêm, để Hoàn tác không đụng tới tag đã có từ trước. */
    suspend fun addTags(ids: List<String>, text: String): List<Tag> = db.withTransaction {
        val names = text.split(',', '\n', '#').map { it.trim() }.filter { Text.index(it).isNotEmpty() }
        val added = ids.flatMap { i -> names.map { Tag(i, Text.index(it), it.take(40)) }.distinctBy { it.norm } }.filter { dao.hasTag(it.noteId, it.norm) == 0 }
        added.forEach { dao.insert(it) }
        added.map { it.noteId }.distinct().forEach { index(it) }
        added
    }
    suspend fun removeTags(l: List<Tag>) = db.withTransaction { l.forEach { dao.untag(it.noteId, it.norm) }; l.map { it.noteId }.distinct().forEach { index(it) } }

    /** Trả từng ghi nhớ về nhóm cũ của nó. */
    suspend fun moveBack(old: Map<String, String?>) = db.withTransaction { old.forEach { (i, c) -> dao.get(i)?.let { dao.update(it.note.copy(collectionId = c)) } } }

    /**
     * Tạo bản sao độc lập: chữ, tag, nhóm và chữ đã đọc được chép riêng; tệp vật lý dùng chung theo mã băm.
     * Giữ blobLock để không ai dọn mất tệp giữa chừng. Lời nhắc, ghim, yêu thích không chép theo.
     * Gốc còn thiếu tệp thì danh sách tệp thiếu cũng được chép, nên bản sao vẫn báo thiếu và chọn lại được riêng. Đang chép dở thì chưa sao, trả về null.
     */
    suspend fun duplicate(id: String): String? {
        val out = editing { blobLock.withLock { db.withTransaction {
            val f = dao.get(id)?.takeIf { it.note.state == "saved" } ?: return@withTransaction null
            val intake = dao.intakeOf(id)
            if (intake.any { it.state == Intake.WAITING }) return@withTransaction null
            val c = uid(); val t = now()
            dao.insert(f.note.copy(id = c, title = f.name.take(120) + " (bản sao)", parentId = null, pinned = false, favorite = false, archived = false, viewedAt = null, deletedAt = null, temp = false, createdAt = t, updatedAt = t))
            f.tags.forEach { dao.insert(it.copy(noteId = c)) }
            dao.dossiersOf(id).forEach { dao.insert(Link(it, c, t)) }
            val twin = HashMap<String, String>()
            f.files.forEach { a ->
                val n = uid(); twin[a.id] = n
                dao.insert(a.copy(id = n, noteId = c, originId = null, attempts = 0, textState = if (a.textState == TextState.RUNNING) TextState.PENDING else a.textState))
                dao.pagesOf(a.id).forEach { p -> dao.put(p.copy(attachmentId = n, tries = 0, state = if (p.state == PageState.READING) PageState.WAITING else p.state)) }
            }
            f.fields.forEach { dao.put(it.copy(noteId = c, attachmentId = it.attachmentId?.let { a -> twin[a] })) }
            dao.facts(id).forEach { k -> dao.put(k.copy(id = uid(), noteId = c, attachmentId = k.attachmentId?.let { twin[it] })) }
            dao.addIntake(intake.map { it.copy(id = uid(), noteId = c) })
            index(c)
            c
        } } }
        if (out != null) { onChange(out); onFiles() }
        return out
    }

    /** Xóa vĩnh viễn, kể cả nháp sửa của ghi nhớ đó. */
    suspend fun purge(id: String) {
        editing { dao.copyOf(id)?.let { erase(it.note.id) }; erase(id) }
        onChange(id)
    }

    private suspend fun erase(id: String) = blobLock.withLock {
        val f = dao.get(id) ?: return@withLock
        db.withTransaction { dao.clearIndex(id); dao.delete(id) }
        dropUnused(f.files.map { it.sha256 })
    }

    // ---- Lưu lâu dài và lưu tạm ----

    /** Gọi trong giao dịch. Đổi cả ở nháp đang sửa dở, để lúc lưu nháp không đảo ngược lựa chọn vừa rồi. */
    private suspend fun keepAs(id: String, temp: Boolean) = listOfNotNull(id, dao.copyId(id)).forEach { i -> dao.get(i)?.let { if (it.note.temp != temp) dao.update(it.note.copy(temp = temp)) } }
    suspend fun mode(id: String, temp: Boolean) { db.withTransaction { keepAs(id, temp) }; onChange(id) }

    /**
     * Người dùng xác nhận đã xong một ghi nhớ tạm: dừng mọi lịch nhắc và chuyển vào Thùng rác, trong một giao dịch. Không xóa tệp nào.
     * turn: lần nhắc mà nút trên thông báo thuộc về; thông báo cũ thì không làm gì. Bấm lần thứ hai, hay ghi nhớ không còn là tạm, cũng trả về null.
     */
    suspend fun finish(id: String, turn: Long? = null): Finished? {
        val out = db.withTransaction {
            val f = dao.get(id)?.takeIf { it.note.state == "saved" && it.note.temp && it.note.deletedAt == null } ?: return@withTransaction null
            val p = f.reminder?.plan
            if (turn != null && (p == null || !p.due || p.dueAt != turn)) return@withTransaction null
            val t = now(); dao.clearReminder(id); dao.update(f.note.copy(deletedAt = t)); Finished(id, t, p)
        }
        if (out != null) onChange(id)
        return out
    }

    /**
     * Hoàn tác đúng lần hoàn thành x. null: ghi nhớ đã được khôi phục, xóa hẳn hoặc hoàn thành lần khác, nên không làm gì.
     * true: đã khôi phục nhưng giờ nhắc cũ đã qua, cần hỏi người dùng chọn lại.
     */
    suspend fun unfinish(x: Finished): Boolean? {
        val ask = db.withTransaction {
            val f = dao.get(x.id)?.takeIf { it.note.deletedAt == x.at } ?: return@withTransaction null
            dao.update(f.note.copy(deletedAt = null)); revive(x.id, x.plan)
        }
        if (ask != null) onChange(x.id)
        return ask
    }

    /** Trả lại lịch cũ nếu còn hợp lệ. Lịch lặp thì đi tiếp từ kỳ kế. Giờ một lần đã qua thì bỏ và trả về true. Gọi trong giao dịch. */
    private suspend fun revive(id: String, p: Plan?): Boolean {
        if (p == null || dao.get(id)?.reminder != null) return false
        val t = now(); val n = p.next
        if (n == null || n > t) { dao.put(Reminder.of(id, p)); return false }
        val q = p.fire(t, java.time.ZoneId.systemDefault())!!.copy(due = p.due, dueAt = p.dueAt)
        if (q.next != null || q.due) dao.put(Reminder.of(id, q))
        return q.next == null
    }

    /** Giữ ghi nhớ & tắt nhắc: thành lưu lâu dài, không đụng tới nội dung và tệp. Trả về hàm hoàn tác (kết quả như unfinish), null nếu không còn là ghi nhớ tạm. */
    suspend fun keep(id: String): (suspend () -> Boolean)? {
        val old = db.withTransaction {
            val f = dao.get(id)?.takeIf { it.note.temp && it.note.deletedAt == null } ?: return@withTransaction null
            keepAs(id, false); dao.clearReminder(id); listOf(f.reminder?.plan)
        } ?: return null
        onChange(id)
        return {
            val ask = db.withTransaction { if (dao.get(id)?.note?.let { it.temp || it.deletedAt != null } != false) false else { keepAs(id, true); revive(id, old[0]) } }
            onChange(id); ask
        }
    }

    /** temp khác null: đổi luôn chế độ lưu, cùng giao dịch với lịch nhắc. */
    suspend fun remind(id: String, p: Plan?, temp: Boolean? = null) {
        db.withTransaction { if (temp != null) keepAs(id, temp); if (p == null) dao.clearReminder(id) else if (dao.get(id) != null) dao.put(Reminder.of(id, p)) }
        onChange(id)
    }

    /** Ghi trạng thái đã tới hạn mà không gọi lại onChange (nơi gọi chính là bộ nhắc). */
    suspend fun saveFired(id: String, p: Plan) = dao.put(Reminder.of(id, p))
    /** Như trên, nhưng chỉ ghi khi lịch vẫn là was. Người dùng vừa hoàn thành hay đổi lịch xen vào giữa thì trả về false, không dựng lại lịch cũ. */
    suspend fun saveFired(id: String, p: Plan, was: Reminder): Boolean = db.withTransaction { (dao.get(id)?.reminder == was).also { if (it) dao.put(Reminder.of(id, p)) } }

    suspend fun addCollection(name: String, position: Int) = dao.insert(Collection(uid(), name.trim(), position))

    /** Thêm nhóm và trả về id. Tên đã có (dù khác dấu, khác hoa thường) thì dùng lại nhóm đó. */
    suspend fun addGroup(name: String): String = db.withTransaction {
        val l = dao.groups()
        l.firstOrNull { Text.index(it.name) == Text.index(name) }?.let { if (it.hidden) dao.update(it.copy(hidden = false)); it.id } ?: uid().also { dao.insert(Collection(it, name.trim(), l.size)) }
    }

    /** Xóa hoặc gộp nhóm: ghi nhớ được chuyển sang nhóm đích, hoặc về Hộp đến. */
    suspend fun removeCollection(id: String, to: String?) = db.withTransaction { dao.moveCollection(id, to); dao.deleteCollection(id) }

    // ---- Thông tin nhận ra ----

    /** Người dùng xác nhận (có thể đã sửa) một gợi ý. Gọi lại với cùng nguồn thì cập nhật, không sinh thêm dòng. */
    suspend fun confirm(noteId: String, f: Fact, value: String = f.value, state: String = Known.OK) = db.withTransaction {
        if (dao.get(noteId) == null) return@withTransaction
        val old = dao.facts(noteId).firstOrNull { it.key == f.key }
        val file = f.file?.takeIf { dao.file(it) != null }
        val moved = old != null && old.attachmentId == null && file != null
        dao.put(old?.copy(value = value, state = state, attachmentId = old.attachmentId ?: file, page = if (moved) f.page else old.page, fromFile = old.fromFile || f.file != null) ?: Known(uid(), noteId, f.kind.code, f.label, value, f.raw, file, f.page, state, now(), f.file != null))
        index(noteId)
    }
    /** Nguồn cũ không còn khớp, người dùng đã kiểm lại: giữ giá trị này và thôi gắn với nguồn đó. */
    suspend fun recheck(k: Known, value: String) = db.withTransaction { if (dao.fact(k.id) != null) { dao.put(k.copy(value = value, raw = "", attachmentId = null, page = 0, fromFile = false)); index(k.noteId) } }
    suspend fun unconfirm(k: Known) = db.withTransaction { dao.dropFact(k.id); index(k.noteId) }

    // ---- Hồ sơ ----

    suspend fun addDossier(name: String, about: String = ""): String { val t = now(); return uid().also { dao.put(Dossier(it, name.trim().take(120), about.trim(), createdAt = t, updatedAt = t)) } }
    suspend fun editDossier(id: String, change: (Dossier) -> Dossier) = db.withTransaction { dao.dossier(id)?.let { dao.put(change(it).copy(id = id, updatedAt = now())) }; Unit }
    /** Ghim không tính là cập nhật nội dung. */
    suspend fun pinDossier(id: String, on: Boolean) = db.withTransaction { dao.dossier(id)?.let { dao.put(it.copy(pinned = on)) }; Unit }
    /** Đưa vào hồ sơ. Trả về đúng những ghi nhớ vừa thêm, để Hoàn tác không gỡ nhầm cái đã có từ trước. */
    suspend fun link(id: String, notes: List<String>): List<String> = db.withTransaction {
        if (dao.dossier(id) == null) return@withTransaction emptyList()
        val t = now(); notes.filter { dao.get(it) != null && dao.insert(Link(id, it, t)) >= 0 }.also { l -> l.forEach { n -> dao.copyId(n)?.let { dao.insert(Link(id, it, t)) } }; if (l.any { dao.isSaved(it) }) dao.touch(id, t) }
    }
    /** Đổi hồ sơ từ ngoài màn Sửa thì nháp đang sửa dở của ghi nhớ đó cũng theo, để lúc lưu nháp không đảo ngược thay đổi vừa rồi. */
    suspend fun unlink(id: String, notes: List<String>) = db.withTransaction { notes.forEach { n -> dao.unlink(id, n); dao.copyId(n)?.let { dao.unlink(id, it) } }; if (notes.any { dao.isSaved(it) }) dao.touch(id, now()) }
    /** Chỉ bỏ hồ sơ và liên kết. Ghi nhớ và tệp giữ nguyên. Trả về hàm dựng lại đúng như cũ. */
    suspend fun removeDossier(id: String): suspend () -> Unit {
        val d = dao.dossier(id) ?: return {}; val l = dao.inDossier(id)
        dao.deleteDossier(id)
        return { db.withTransaction { dao.put(d.copy(cover = d.cover?.takeIf { dao.file(it) != null })); l.forEach { if (dao.get(it) != null) dao.insert(Link(id, it, now())) } } }
    }

    // ---- Gợi ý nhắc ----

    /**
     * Ghi nhớ có ngày hết hạn sắp tới mà chưa có lời nhắc. sure: ngày người dùng đã điền hoặc xác nhận; ngược lại là máy đọc được.
     * spot: nguồn hiện ra sao. field, row: ngày nằm ở ô của mẫu hay ở thông tin đã xác nhận nào. stale: nguồn cũ của ô ấy không còn khớp.
     */
    data class Expiring(val full: Full, val day: java.time.LocalDate?, val fact: Fact, val sure: Boolean, val spot: Spot, val field: Boolean = false, val row: Known? = null, val stale: Boolean = false) {
        val key get() = full.note.id + ":" + fact.value
        /** Đặt nhắc thẳng được, không phải kiểm lại. */
        val fit get() = sure && !spot.lost
    }
    /** Người dùng đã kiểm ngày này: ghi vào đúng chỗ nó đang nằm. Nguồn cũ không còn khớp thì thôi gắn với nguồn đó. */
    suspend fun checked(x: Expiring, value: String) { if (x.field) checkField(x.full.note.id, "expires", value, x.stale) else if (x.row != null && x.spot.lost) recheck(x.row, value) else confirm(x.full.note.id, x.fact, value) }

    /** Chỉ xem ghi nhớ có từ về hạn dùng, không quét cả sổ. Đã có lời nhắc (kể cả đã xong) thì không gợi ý nữa. */
    suspend fun expiring(today: java.time.LocalDate = java.time.LocalDate.now(), max: Int = 5): List<Expiring> = withContext(Dispatchers.Default) {
        val byWord = listOf("bao hanh", "het han", "han dung", "han su dung", "hsd").flatMap { dao.ids("\"$it\"") }
        val ids = (dao.withDates() + byWord).distinct(); val out = ArrayList<Expiring>()
        for (c in ids.chunked(200)) for (f in dao.byIds(c)) {
            if (f.note.state != "saved" || f.note.deletedAt != null || f.note.archived || f.reminder != null) continue
            val end = FactKind.DATE; val known = dao.facts(f.note.id)
            val parts = partsOf(f, dao.pieces(f.note.id)); val waiting = waitingOf(f)
            /** Ngày máy đọc được từ nguồn hiện tại, chưa ai xác nhận. */
            fun read(): Pair<Fact, java.time.LocalDate?>? = Facts.of(parts).firstOrNull { g -> g.kind == end && g.label == "Ngày hết hạn" && known.none { it.key == g.key } }?.let { it to if (it.doubt == null) Facts.day(it.value) else null }
            fun at(g: Fact) = Spot(if (g.file == null) Trace.TEXT else Trace.FILE, g.file, g.page)
            fun past(d: java.time.LocalDate?) = d != null && !d.isAfter(today)
            val field = f.fields.firstOrNull { it.key == "expires" }
            val x = if (field != null) Facts.day(field.value)?.let { d ->
                val spot = Facts.trace(field.raw, field.fromFile, field.attachmentId, field.page, parts, waiting)
                // Hạn cũ đã qua mà nguồn ghi hạn mới thì mời kiểm hạn mới, không im lặng.
                val g = if (spot.lost && past(d)) read() else null
                if (g != null) Expiring(f, g.second, g.first, false, at(g.first), true, stale = true) else Expiring(f, d, Fact(end, field.value, field.raw ?: field.value, field.label, null, field.attachmentId, field.page), field.sure, spot, true, stale = spot.lost)
            } else {
                val l = known.filter { it.state == Known.OK && it.kind == end.code && it.label == "Ngày hết hạn" }.map { it to Facts.trace(it.raw, it.fromFile, it.attachmentId, it.page, parts, waiting) }.sortedBy { it.second.lost }
                val ok = l.firstOrNull(); val g = if (ok == null || ok.second.lost && past(Facts.day(ok.first.value))) read() else null
                if (g != null) Expiring(f, g.second, g.first, false, at(g.first)) else ok?.let { (k, s) -> Expiring(f, Facts.day(k.value), Fact(end, k.value, k.raw, k.label, null, k.attachmentId, k.page), true, s, row = k) }
            }
            if (x != null && (x.day == null || x.day.isAfter(today))) out += x
        }
        out.sortedWith(compareBy(nullsLast()) { it.day }).take(max)
    }

    /** Tối đa bốn ghi nhớ thật sự liên quan: cùng hồ sơ, cùng mã hoặc số, cùng tag, hoặc trùng tên riêng, mã máy kèm từ khác trong tiêu đề. Chỉ cùng nhóm, hay chỉ cùng một từ ghép thường gặp như "khách sạn", thì không đủ. */
    suspend fun related(id: String, max: Int = 4): List<Kin> = withContext(Dispatchers.Default) {
        val f = dao.get(id) ?: return@withContext emptyList()
        val score = HashMap<String, Int>(); val why = HashMap<String, String>()
        fun give(ids: Iterable<String>, n: Int, t: String) = ids.toHashSet().forEach { if (it != id) { score[it] = (score[it] ?: 0) + n; why.putIfAbsent(it, t) } }
        val same = setOf(FactKind.SERIAL, FactKind.ORDER, FactKind.DOC, FactKind.PHONE, FactKind.ACCOUNT)
        val parts = listOf(Part(f.note.title + "\n" + f.note.body)) + dao.pieces(id).map { Part(it.text.take(20_000), it.attachmentId, it.page) }
        val known = dao.facts(id); val dead = known.filter { it.state == Known.HIDDEN }.map { it.key }.toSet()
        val codes = known.filter { it.state == Known.OK }.mapNotNull { k -> FactKind.of(k.kind)?.let { it to k.value } } + Facts.of(parts).filter { it.key !in dead }.map { it.kind to it.value }
        codes.filter { it.first in same }.distinct().take(6).forEach { (k, v) -> val n = Text.index(v); if (n.length >= 6) give(dao.ids("\"$n\"").takeIf { it.size <= 20 }.orEmpty(), 5, "Cùng ${k.label.replaceFirstChar { it.lowercase() }}") }
        dao.dossiersOf(id).forEach { d -> give(dao.inDossier(d).takeIf { it.size <= 60 }.orEmpty(), 4, "Cùng hồ sơ ${dao.dossier(d)?.name}") }
        f.tags.forEach { t -> give(dao.tagged(t.norm).takeIf { it.size <= 40 }.orEmpty(), 3, "Cùng tag #${t.name}") }
        val words = Text.index(f.note.title).split(' ').filter { (it.length >= 3 && it.any { c -> c.isLetter() } || it.length >= 4) && it !in COMMON }.distinct().take(8)
        // Tiếng Việt viết rời từng tiếng, nên một tiếng trùng nhau rất ít ý nghĩa. Tên hãng, tên máy, mã thì đáng kể.
        words.forEach { w -> val own = w.length >= 6 || w.any { it.isDigit() || it in "fjwz" }; give(dao.inTitle("\"$w\"").takeIf { it.size <= 30 }.orEmpty(), if (own) 3 else 1, "Tiêu đề gần giống") }
        val top = score.filterValues { it >= 3 }.keys.toList().chunked(500).flatMap { dao.byIds(it) }.filter { it.note.state == "saved" && it.note.deletedAt == null && !it.note.archived }
            .map { it to (score[it.note.id]!! + if (f.note.collectionId != null && it.note.collectionId == f.note.collectionId) 1 else 0) }.filter { it.second >= 4 }
        top.sortedWith(compareByDescending<Pair<Full, Int>> { it.second }.thenByDescending { it.first.note.createdAt }).take(max).map { Kin(it.first, why[it.first.note.id]!!) }
    }

    // ---- Tìm ----

    /** Ghi nhớ khớp đủ mọi từ khóa. Từ nằm trong tên nhóm hay tên hồ sơ cũng tính, ví dụ "pajero mua sam". */
    private suspend fun full(l: List<Term>, groups: List<Collection>, dossiers: List<Dossier>): List<Meta> {
        fun named(t: Term) = groups.filter { Text.hits(it.name, listOf(t)).isNotEmpty() }
        fun held(t: Term) = dossiers.filter { Text.hits(it.name, listOf(t)).isNotEmpty() }
        if (l.none { named(it).isNotEmpty() || held(it).isNotEmpty() }) return dao.matches(Text.match(l))
        val ids = l.map { t -> dao.ids(Text.match(listOf(t))).toHashSet().apply { named(t).forEach { addAll(dao.inGroup(it.id)) }; held(t).forEach { addAll(dao.inDossier(it.id)) } } }.reduce { a, b -> a.apply { retainAll(b) } }
        return if (ids.isEmpty()) emptyList() else dao.metas().filter { it.id in ids }
    }

    /** Từ thật có trong sổ, chỉ khác vài lỗi gõ. Từ giống nhất đứng trước. Nơi gọi chọn lấy những từ có trong phạm vi đang tìm. */
    private suspend fun alike(t: Term): List<String> {
        val k = Text.slack(t); if (k == 0) return emptyList()
        val q = androidx.sqlite.db.SimpleSQLiteQuery("SELECT DISTINCT term FROM note_words WHERE col='*' AND length(term) BETWEEN ? AND ?", arrayOf<Any>(t.text.length - k, t.text.length + k))
        return dao.words(q).filter { w -> w != t.text && w.all { it in 'a'..'z' } }.map { it to Text.typos(t.text, it, k) }.filter { it.second <= k }.sortedBy { it.second }.map { it.first }
    }

    /**
     * Lọc và xếp hạng trên TOÀN BỘ kết quả rồi mới lấy trang đầu, nên ghi nhớ cũ không bị bỏ sót.
     * Thứ tự: đúng nguyên từ và liền cụm, đúng nguyên từ, rồi khớp phần đầu từ; cùng mức thì tiêu đề, tag, nội dung, tệp.
     * Lọc phạm vi trước (hồ sơ, nhóm, loại, tag, ngày...). Trong phạm vi đó không có gì khớp đúng thì mới tìm gần đúng, cũng chỉ trong phạm vi đó, và nói rõ đã thay bằng từ nào.
     * Serial, số điện thoại chỉ trùng một phần được đánh dấu riêng và luôn xếp sau kết quả khớp đủ.
     */
    suspend fun search(q: String, f: Filter = Filter(), limit: Int = PAGE): Found = withContext(Dispatchers.Default) {
        val terms = Text.terms(q)
        // Chưa gõ gì nhưng đã chọn bộ lọc: liệt kê mọi ghi nhớ đúng bộ lọc.
        if (terms.isEmpty() && !f.narrows) return@withContext Found(0, emptyList())
        val tagged = f.tag?.let { dao.tagged(it).toHashSet() }; val held = f.dossier?.let { dao.inDossier(it).toHashSet() }
        fun ok(m: Meta) = pass(m, f) && (tagged == null || m.id in tagged) && (held == null || m.id in held)
        suspend fun load(l: List<Meta>) = l.take(limit).map { it.id }.let { ids -> val m = ids.chunked(500).flatMap { dao.byIds(it) }.associateBy { it.note.id }; ids.mapNotNull { m[it] } }
        if (terms.isEmpty()) {
            val all = dao.metas().filter(::ok).sortedByDescending { it.createdAt }
            return@withContext Found(all.size, load(all).map { Hit(it, null, "", null, 0) })
        }
        val groups = dao.groups(); val dossiers = dao.dossiers()
        val ways = listOf(terms) + Text.spellings(q)
        val found = LinkedHashMap<String, Meta>(); ways.forEach { w -> full(w, groups, dossiers).filter(::ok).forEach { found.putIfAbsent(it.id, it) } }
        val near = LinkedHashSet<String>(); val marks = ArrayList(ways.flatten().distinct())
        // Xếp hạng theo cách viết đã khớp; gần đúng thì theo từ thật giống nhất, cùng một thang điểm.
        var ranked = ways
        if (found.isEmpty()) {
            val scope = dao.metas().filter(::ok).associateBy { it.id }
            var left: Set<String>? = null; val best = ArrayList<Term>()
            for (t in terms) {
                val ids = dao.ids(Text.match(listOf(t))).filterTo(HashSet()) { it in scope }; var n = 0
                if (scope.isNotEmpty()) for (w in alike(t)) { val x = dao.ids("\"$w\"").filter { it in scope }; if (x.isNotEmpty()) { if (best.size == terms.indexOf(t)) best += Term(w, false); ids += x; near += w; marks += Term(w, true); if (++n == 12) break } }
                if (best.size == terms.indexOf(t)) best += t
                left = left?.intersect(ids) ?: ids
                if (left.isEmpty()) break
            }
            ranked = listOf(best)
            if (near.isNotEmpty() && !left.isNullOrEmpty()) left.forEach { found[it] = scope.getValue(it) }
        }
        val all = found.values.toList()
        val codes = if (near.isEmpty()) Text.codes(q) else emptyList(); val parts = if (codes.isEmpty()) emptySet() else partial(all.map { it.id }, codes)
        val ranking = if (f.newest) all.sortedByDescending { it.createdAt } else {
            val s = HashMap<String, Int>()
            suspend fun give(n: Int, ids: suspend () -> List<String>) = ids().toHashSet().forEach { s[it] = (s[it] ?: 0) + n }
            ranked.forEachIndexed { i, w ->
                val m = Text.match(w); val whole = w.joinToString(" ") { "\"${it.text}\"" }
                give(100) { dao.inTitle(m) }; give(80) { dao.inTags(m) }; give(30) { dao.inBody(m) }; give(10) { dao.inFiles(m) }
                give(400) { dao.ids(whole) }
                if (i == 0 && w.size > 1) give(200) { dao.ids("\"${w.joinToString(" ") { it.text }}\"") }
            }
            all.sortedWith(compareByDescending<Meta> { s[it.id] ?: 0 }.thenByDescending { it.createdAt })
        }
        val order = ranking.sortedBy { it.id in parts }
        val used = if (found.isEmpty()) emptyList() else near.toList()
        Found(all.size, load(order).map { n -> locate(n, if (near.isNotEmpty()) marks else ways.singleOrNull() ?: ways.firstOrNull { covers(n, it) } ?: marks, groups, dossiers).copy(marks = marks, part = n.note.id in parts) }, used, parts.size)
    }

    /** Ghi nhớ mà số, mã cần tìm chỉ là một phần của số dài hơn. Quá nhiều kết quả thì dựa vào chỉ mục, không đọc lại từng ghi nhớ. */
    private suspend fun partial(ids: List<String>, codes: List<List<String>>): Set<String> {
        val whole = if (ids.size > 300) codes.flatMap { w -> w.map { dao.ids("\"$it\"").toHashSet() }.reduce { a, b -> a.apply { retainAll(b) } } }.toHashSet()
            else dao.byIds(ids).filter { f -> val have = words(f).flatMapTo(HashSet()) { Text.wholes(it) }; codes.any { have.containsAll(it) } }.map { it.note.id }.toHashSet()
        return ids.filterTo(HashSet()) { it !in whole }
    }

    /** Mọi phần chữ của ghi nhớ mà tìm kiếm nhìn vào. */
    private suspend fun words(f: Full) = listOf(f.note.title, f.note.body, f.note.source) + f.tags.map { it.name } + f.files.map { it.name } + dao.pieces(f.note.id).map { it.text } + dao.facts(f.note.id).filter { it.state == Known.OK }.map { it.value } + f.fields.map { it.value }

    /** Cách viết này có mặt trong phần chữ của ghi nhớ không; dùng để tô và chỉ đúng chỗ khớp. */
    private suspend fun covers(f: Full, l: List<Term>): Boolean {
        val all = words(f)
        return l.any { t -> all.any { Text.hits(it, listOf(t)).isNotEmpty() } }
    }

    private suspend fun locate(f: Full, terms: List<Term>, groups: List<Collection> = emptyList(), dossiers: List<Dossier> = emptyList()): Hit {
        fun count(s: String) = terms.count { Text.hits(s, listOf(it)).isNotEmpty() }
        val body = Text.snippet(f.note.body, terms)
        val inTitle = count(f.note.title)
        // Trang chứa nhiều từ khóa nhất; bằng nhau thì lấy trang đứng trước.
        val pieces = if (f.files.isEmpty()) emptyList() else dao.pieces(f.note.id)
        val best = f.files.flatMapIndexed { i, a -> pieces.filter { it.attachmentId == a.id }.map { Triple(i, it, count(it.text)) } }.filter { it.third > 0 }.maxByOrNull { it.third }
        val inPiece = best?.third ?: 0
        val own = maxOf(inTitle, count(f.note.body))
        if (best != null && (inPiece > own || own < terms.size)) {
            val a = f.files[best.first]
            val where = when {
                a.isPdf -> "PDF trang ${best.second.page + 1}, ${a.name}"
                a.isImage -> if (f.files.size > 1) "Chữ trong ảnh số ${best.first + 1}" else "Chữ trong ảnh"
                else -> "Tóm tắt âm thanh, ${a.name}"
            }
            return Hit(f, Text.snippet(best.second.text, terms), where, a.id, best.second.page)
        }
        val named = f.files.indexOfFirst { count(it.name) > 0 }
        val where = when {
            inTitle > 0 -> "Tiêu đề"
            f.tags.any { count(it.name) > 0 } -> "Tag"
            body != null -> "Nội dung"
            named >= 0 -> "Tên tệp"
            groups.any { it.id == f.note.collectionId && count(it.name) > 0 } -> "Nhóm"
            f.fields.any { count(it.value) > 0 } -> f.fields.first { count(it.value) > 0 }.label
            dossiers.any { d -> count(d.name) > 0 && f.note.id in dao.inDossier(d.id) } -> "Hồ sơ"
            dao.facts(f.note.id).any { it.state == Known.OK && count(it.value) > 0 } -> "Thông tin đã xác nhận"
            else -> "Nguồn"
        }
        return Hit(f, body, where, null, 0)
    }

    suspend fun sweep(age: Long = 86_400_000) = blobLock.withLock { withContext(Dispatchers.IO) { files.sweep(dao.allSha().toSet() + frozen, age) } }

    companion object {
        const val ASKED = "Đang đọc các trang scan"
        const val PAGE = 50
        /** Từ quá chung trong tiêu đề, trùng nhau không nói lên điều gì. */
        private val COMMON = setOf("cua", "cho", "cac", "nhung", "mot", "ban", "sao", "ghi", "nho", "chu", "moi", "voi", "trong", "ngoai", "ngay", "thang", "nam", "bang", "hoa", "don", "gia", "bao", "phieu", "anh", "hinh", "file", "tep", "the", "and", "screenshot")
        fun pass(m: Meta, f: Filter): Boolean = (f.collection == null || m.collectionId == f.collection) && (f.from == null || m.createdAt >= f.from) && (f.to == null || m.createdAt < f.to) && (f.source == null || m.source == f.source) &&
            (!f.marked || m.pinned || m.favorite) && (!f.reminded || m.reminded) && (f.temp == null || m.temp == f.temp) && when (f.kind) {
                Kind.ALL -> true
                Kind.IMAGE -> m.images > 0
                Kind.SHOT -> m.shots > 0
                Kind.AUDIO -> m.audios > 0
                Kind.DOC -> m.files > m.images + m.audios
                Kind.LINK -> m.hasUrl
                Kind.CHECK -> m.hasCheck
                Kind.TEXT -> m.files == 0 && !m.hasUrl
            }
    }
}

private const val DEAD = "Nơi chứa tệp không phản hồi. Kiểm tra mạng nếu tệp nằm trên mây, hoặc tải tệp về máy rồi chọn lại."
