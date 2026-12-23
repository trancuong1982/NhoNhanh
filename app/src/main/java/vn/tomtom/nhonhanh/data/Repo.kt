package vn.tomtom.nhonhanh.data

import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.core.*
import vn.tomtom.nhonhanh.core.Text
import java.io.File
import java.util.UUID

enum class Kind(val label: String) { ALL("Tất cả"), IMAGE("Ảnh"), SHOT("Ảnh màn hình"), TEXT("Văn bản"), CHECK("Checklist"), LINK("Link"), DOC("Tài liệu"), AUDIO("Âm thanh") }

data class Filter(val kind: Kind = Kind.ALL, val collection: String? = null, val from: Long? = null, val marked: Boolean = false, val reminded: Boolean = false, val newest: Boolean = false)

/** filePos và page: chỗ khớp nằm ở tệp nào, trang nào; null nếu khớp ở phần người dùng viết. */
data class Hit(val full: Full, val snippet: String?, val where: String, val filePos: Int?, val page: Int)
data class Found(val total: Int, val hits: List<Hit>)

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
            c
        }
    }

    suspend fun typing(id: String, title: String, body: String, tags: String? = null) = editing {
        db.withTransaction { if (dao.typing(id, title, body, now()) > 0 && tags != null) writeTags(id, tags) }
    }

    /** Nháp có khác bản gốc không. Nháp mới thì hỏi: có gì để giữ không. */
    suspend fun changed(id: String): Boolean {
        val d = dao.get(id) ?: return false
        val p = d.note.parentId?.let { dao.get(it) } ?: return d.note.title.isNotBlank() || d.note.body.isNotBlank() || d.files.isNotEmpty() || d.tags.isNotEmpty()
        return d.note.title.trim() != p.note.title || d.note.body.trimEnd() != p.note.body || d.note.collectionId != p.note.collectionId ||
            d.tags.map { it.norm }.toSet() != p.tags.map { it.norm }.toSet() || d.files.map { it.originId } != p.files.map { it.id }
    }

    /**
     * Lưu nháp trong một giao dịch: hoặc đổi hết, hoặc không đổi gì. Trả về id ghi nhớ đã lưu, null nếu chưa có gì để lưu.
     * Bấm nhiều lần vẫn là một bản ghi vì cùng một id.
     */
    suspend fun save(id: String, title: String, body: String, tags: String? = null): String? = editing {
        var dropped = emptyList<String>()
        val out = blobLock.withLock {
            val r = db.withTransaction {
                val d = dao.get(id) ?: return@withTransaction null
                val t = title.trim()
                val b = body.trimEnd()
                if (t.isEmpty() && b.isBlank() && d.files.isEmpty()) return@withTransaction null
                if (tags != null) writeTags(id, tags)
                val url = Text.firstUrl("$b\n$t")
                val p = d.note.parentId?.let { dao.get(it) }
                if (p == null) {
                    dao.update(d.note.copy(title = t, body = b, url = url, state = "saved", parentId = null,
                        createdAt = if (d.note.state == "draft") now() else d.note.createdAt, updatedAt = now()))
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
                dao.delete(id)
                dao.update(p.note.copy(title = t, body = b, url = url, collectionId = d.note.collectionId, updatedAt = now()))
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

    /** Bỏ nháp. Bản gốc (nếu có) chưa hề bị đụng tới nên giữ nguyên trạng. */
    suspend fun discard(id: String) = editing { if (dao.get(id)?.note?.state == "draft") erase(id) }

    // ---- Tệp ----

    /** Chép tệp vào ghi nhớ. Lỗi một tệp không làm hỏng ghi nhớ hay các tệp khác. */
    suspend fun attach(noteId: String, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) { runCatching { put(noteId, files.read(uri)) } }

    /** Nhận bản ghi âm của chính app. */
    suspend fun attachLocal(noteId: String, f: File, name: String, mime: String): Result<Unit> = withContext(Dispatchers.IO) { runCatching { put(noteId, files.readLocal(f, name, mime)) } }

    private suspend fun put(noteId: String, i: Imported) {
        try {
            blobLock.withLock {
                files.commit(i)
                val read = i.mime.startsWith("image/") || i.mime == "application/pdf"
                val ms = if (i.mime.startsWith("audio/")) files.duration(i.sha) else null
                db.withTransaction {
                    dao.insert(Attachment(uid(), noteId, null, dao.nextPos(noteId), i.name, i.mime, i.size, i.sha, ms,
                        textState = if (read) TextState.PENDING else TextState.NONE, createdAt = now()))
                    index(noteId)
                }
            }
        } finally { i.tmp.delete() }
        onFiles()
    }

    /** Chỉ dùng trong nháp. */
    suspend fun detach(a: Attachment) = withContext(Dispatchers.IO) {
        blobLock.withLock {
            check(dao.get(a.noteId)?.note?.state != "saved") { "Chỉ bỏ tệp trong nháp" }
            dao.deleteFile(a.id)
            dropUnused(listOf(a.sha256))
        }
    }

    /** Chỉ xóa tệp vật lý khi không còn ghi nhớ hay nháp nào dùng. Gọi khi đang giữ blobLock. */
    private suspend fun dropUnused(shas: List<String>) = shas.distinct().forEach { if (dao.refs(it) == 0) files.deleteBlob(it) }

    // ---- Chữ máy đọc ----

    /** Lưu kết quả một trang. Bản người dùng sửa được giữ nguyên. Trả về false nếu tệp đã bị bỏ trong lúc đọc. */
    suspend fun machineText(id: String, page: Int, source: String, text: String, boxes: String?): Boolean = db.withTransaction {
        if (dao.file(id) == null) return@withTransaction false
        val old = dao.piece(id, page)
        dao.put(Piece(id, page, source, text, old?.userText, boxes, now()))
        true
    }

    suspend fun textDone(id: String, state: String, error: String? = null, pages: Int? = null) = db.withTransaction {
        dao.file(id)?.let { dao.update(it.copy(textState = state, textError = error, pages = pages ?: it.pages)); index(it.noteId) }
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
        db.withTransaction { dao.file(id)?.let { dao.update(it.copy(textState = TextState.PENDING, textError = mark, attempts = 0)) } }
        onFiles()
    }

    // ---- Ghi nhớ ----

    private suspend fun writeTags(id: String, text: String) {
        dao.clearTags(id)
        text.split(',', '\n', '#').map { it.trim() }.filter { Text.index(it).isNotEmpty() }.forEach { dao.insert(Tag(id, Text.index(it), it.take(40))) }
    }

    /** Cập nhật chỉ mục. Gọi trong giao dịch. */
    private suspend fun index(id: String) {
        dao.clearIndex(id)
        val f = dao.get(id) ?: return
        if (f.note.state != "saved") return
        val text = dao.pieces(id).groupBy { it.attachmentId }
        dao.insert(NoteFts(id, Text.index(f.note.title), Text.index(f.tags.joinToString("\n") { it.name }), Text.index(f.note.body + "\n" + f.note.source),
            f.files.joinToString(" ") { a -> Text.index(a.name + "\n" + text[a.id].orEmpty().joinToString("\n") { it.text }) }))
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
    suspend fun archive(ids: List<String>, on: Boolean) = ids.forEach { i -> edit(i) { it.copy(archived = on) } }
    suspend fun move(ids: List<String>, collection: String?) = db.withTransaction { ids.forEach { i -> dao.get(i)?.let { dao.update(it.note.copy(collectionId = collection)) } } }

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

    suspend fun remind(id: String, p: Plan?) {
        db.withTransaction { if (p == null) dao.clearReminder(id) else if (dao.get(id) != null) dao.put(Reminder.of(id, p)) }
        onChange(id)
    }

    /** Ghi trạng thái đã tới hạn mà không gọi lại onChange (nơi gọi chính là bộ nhắc). */
    suspend fun saveFired(id: String, p: Plan) = dao.put(Reminder.of(id, p))

    suspend fun addCollection(name: String, position: Int) = dao.insert(Collection(uid(), name.trim(), position))

    /** Xóa hoặc gộp nhóm: ghi nhớ được chuyển sang nhóm đích, hoặc về Hộp đến. */
    suspend fun removeCollection(id: String, to: String?) = db.withTransaction { dao.moveCollection(id, to); dao.deleteCollection(id) }

    // ---- Tìm ----

    /** Lọc và xếp hạng trên TOÀN BỘ kết quả rồi mới lấy trang đầu, nên ghi nhớ cũ không bị bỏ sót. */
    suspend fun search(q: String, f: Filter = Filter(), limit: Int = PAGE): Found = withContext(Dispatchers.Default) {
        val terms = Text.terms(q)
        if (terms.isEmpty()) return@withContext Found(0, emptyList())
        val m = Text.match(q)
        val all = dao.matches(m).filter { pass(it, f) }
        val order = if (f.newest) all.sortedByDescending { it.createdAt } else {
            val t = dao.inTitle(m).toHashSet(); val g = dao.inTags(m).toHashSet(); val b = dao.inBody(m).toHashSet(); val x = dao.inFiles(m).toHashSet()
            fun s(i: String) = (if (i in t) 100 else 0) + (if (i in g) 80 else 0) + (if (i in b) 30 else 0) + (if (i in x) 10 else 0)
            all.map { it to s(it.id) }.sortedWith(compareByDescending<Pair<Meta, Int>> { it.second }.thenByDescending { it.first.createdAt }).map { it.first }
        }
        val ids = order.take(limit).map { it.id }
        val full = ids.chunked(500).flatMap { dao.byIds(it) }.associateBy { it.note.id }
        Found(all.size, ids.mapNotNull { full[it] }.map { locate(it, terms) })
    }

    private suspend fun locate(f: Full, terms: List<Term>): Hit {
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
                a.isPdf -> "Trang ${best.second.page + 1} của ${a.name}"
                a.isImage -> if (f.files.size > 1) "Chữ trong ảnh số ${best.first + 1}" else "Chữ trong ảnh"
                else -> "Tóm tắt của ${a.name}"
            }
            return Hit(f, Text.snippet(best.second.text, terms), where, best.first, best.second.page)
        }
        val named = f.files.indexOfFirst { count(it.name) > 0 }
        val where = when {
            inTitle > 0 -> "Tiêu đề"
            f.tags.any { count(it.name) > 0 } -> "Tag"
            body != null -> "Nội dung"
            named >= 0 -> "Tên tệp"
            else -> "Nguồn"
        }
        return Hit(f, body, where, null, 0)
    }

    suspend fun sweep() = blobLock.withLock { withContext(Dispatchers.IO) { files.sweep(dao.allSha().toSet()) } }

    companion object {
        const val PAGE = 50
        fun pass(m: Meta, f: Filter): Boolean = (f.collection == null || m.collectionId == f.collection) && (f.from == null || m.createdAt >= f.from) &&
            (!f.marked || m.pinned || m.favorite) && (!f.reminded || m.reminded) && when (f.kind) {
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
