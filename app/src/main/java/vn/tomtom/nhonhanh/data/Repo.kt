package vn.tomtom.nhonhanh.data

import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.core.Checks
import vn.tomtom.nhonhanh.core.Term
import vn.tomtom.nhonhanh.core.Text
import java.util.UUID

enum class Kind(val label: String) { ALL("Tất cả"), IMAGE("Ảnh"), SHOT("Ảnh màn hình"), TEXT("Văn bản"), CHECK("Checklist"), LINK("Link"), DOC("Tài liệu"), AUDIO("Âm thanh") }

data class Hit(val full: Full, val score: Int, val snippet: String?, val where: String, val filePos: Int?)

class Repo(private val db: Db, val files: FileStore) {
    val dao = db.dao()
    private val blobLock = Mutex()

    // Tuần tự hóa gõ nháp và Lưu, để lần ghi nháp đến muộn không làm sống lại nháp đã lưu.
    // Luôn giữ khóa trên luồng IO: màn hình có thể chờ ghi nháp khi app bị ẩn mà không tự khóa chính mình.
    private val editLock = Mutex()
    private suspend fun <T> editing(f: suspend () -> T): T = withContext(Dispatchers.IO) { editLock.withLock { f() } }
    private fun now() = System.currentTimeMillis()

    suspend fun newDraft(source: String = "", title: String = "", body: String = ""): String {
        val id = UUID.randomUUID().toString()
        dao.insert(Note(id = id, source = source, createdAt = now(), updatedAt = now(), draftTitle = title, draftBody = body))
        return id
    }

    suspend fun typing(id: String, title: String, body: String) = editing { dao.typing(id, title, body, now()) }

    /** Chép tệp vào ghi nhớ. Lỗi một tệp không làm hỏng ghi nhớ hay các tệp khác. */
    suspend fun attach(noteId: String, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val i = files.read(uri)
            try {
                blobLock.withLock {
                    files.commit(i)
                    db.withTransaction {
                        dao.insert(Attachment(UUID.randomUUID().toString(), noteId, dao.nextPos(noteId), i.name, i.mime, i.size, i.sha, createdAt = now()))
                        reindex(noteId)
                    }
                }
            } finally { i.tmp.delete() }
        }
    }

    suspend fun detach(a: Attachment) = blobLock.withLock {
        db.withTransaction { dao.deleteFile(a.id); reindex(a.noteId) }
        dropUnused(listOf(a.sha256))
    }

    /** Chỉ xóa tệp vật lý khi không còn ghi nhớ nào dùng. */
    private suspend fun dropUnused(shas: List<String>) = withContext(Dispatchers.IO) {
        shas.distinct().forEach { if (dao.refs(it) == 0) files.deleteBlob(it) }
    }

    /** Bấm Lưu nhiều lần vẫn là một bản ghi vì cùng một ID. Trả về false nếu chưa có gì để lưu. */
    suspend fun save(id: String, title: String, body: String): Boolean = editing { db.withTransaction { commit(id, title, body) } }

    private suspend fun commit(id: String, title: String, body: String): Boolean {
        val f = dao.get(id) ?: return false
        val t = title.trim()
        val b = body.trimEnd()
        if (t.isEmpty() && b.isBlank() && f.files.isEmpty()) return false
        val first = f.note.state == "draft"
        dao.update(f.note.copy(
            title = t, body = b, url = Text.firstUrl("$b\n$t"), state = "saved",
            createdAt = if (first) now() else f.note.createdAt, updatedAt = now(), draftTitle = null, draftBody = null))
        reindex(id)
        return true
    }

    /** Bỏ phần đang sửa. Bản nháp mới thì xóa hẳn, ghi nhớ đã lưu thì giữ nguyên bản cũ. */
    suspend fun discard(id: String) {
        val f = dao.get(id) ?: return
        if (f.note.state == "draft") purge(id) else editing { dao.typing(id, null, null, now()) }
    }

    private suspend fun reindex(id: String) {
        dao.clearIndex(id)
        val f = dao.get(id) ?: return
        if (f.note.state != "saved") return
        dao.insert(NoteFts(id, Text.index(f.note.title), Text.index(f.tags.joinToString(" ") { it.name }),
            Text.index(listOf(f.note.body, f.note.source).joinToString("\n")),
            Text.index(f.files.joinToString("\n") { it.name + "\n" + it.text })))
    }

    suspend fun edit(id: String, change: (Note) -> Note) = db.withTransaction {
        dao.get(id)?.let { dao.update(change(it.note).copy(id = id)) }
        Unit
    }

    suspend fun toggleCheck(id: String, line: Int) = db.withTransaction {
        dao.get(id)?.let { dao.update(it.note.copy(body = Checks.toggle(it.note.body, line), updatedAt = now())); reindex(id) }
        Unit
    }

    suspend fun setTags(id: String, text: String) = db.withTransaction {
        dao.clearTags(id)
        text.split(',', '\n', '#').map { it.trim() }.filter { it.isNotEmpty() }.forEach { dao.insert(Tag(id, Text.index(it), it.take(40))) }
        reindex(id)
    }

    suspend fun trash(ids: List<String>) = db.withTransaction { ids.forEach { i -> edit(i) { it.copy(deletedAt = now()) } } }
    suspend fun restore(id: String) = edit(id) { it.copy(deletedAt = null) }
    suspend fun archive(ids: List<String>, on: Boolean) = db.withTransaction { ids.forEach { i -> edit(i) { it.copy(archived = on) } } }
    suspend fun move(ids: List<String>, collection: String?) = db.withTransaction { ids.forEach { i -> edit(i) { it.copy(collectionId = collection) } } }

    /** Xóa vĩnh viễn. */
    suspend fun purge(id: String) = blobLock.withLock {
        val f = dao.get(id) ?: return@withLock
        db.withTransaction { dao.clearIndex(id); dao.delete(id) }
        dropUnused(f.files.map { it.sha256 })
    }

    suspend fun addCollection(name: String, position: Int) = dao.insert(Collection(UUID.randomUUID().toString(), name.trim(), position))

    /** Xóa hoặc gộp nhóm: ghi nhớ được chuyển sang nhóm đích, hoặc về Hộp đến. */
    suspend fun removeCollection(id: String, to: String?) = db.withTransaction { dao.moveCollection(id, to); dao.deleteCollection(id) }

    suspend fun search(q: String, kind: Kind, collection: String?, from: Long?, newest: Boolean): List<Hit> = withContext(Dispatchers.Default) {
        val terms = Text.terms(q)
        if (terms.isEmpty()) return@withContext emptyList()
        val rows = dao.match(Text.match(q), LIMIT).associateBy { it.noteId }
        val notes = rows.keys.chunked(500).flatMap { dao.byIds(it) }
        notes.filter { of(it, kind) && (collection == null || it.note.collectionId == collection) && (from == null || it.note.createdAt >= from) }
            .map { f ->
                val r = rows.getValue(f.note.id)
                val body = Text.snippet(f.note.body, terms)
                val file = f.files.firstOrNull { Text.hits(it.text, terms).isNotEmpty() } ?: f.files.firstOrNull { Text.hits(it.name, terms).isNotEmpty() }
                val inTitle = Text.hits(f.note.title, terms).isNotEmpty()
                val inTag = f.tags.any { Text.hits(it.name, terms).isNotEmpty() }
                val pos = file?.let { f.files.indexOf(it) }
                val where = when {
                    inTitle -> "Tiêu đề"
                    inTag -> "Tag"
                    body != null -> "Nội dung"
                    file != null && file.isImage -> "Ảnh số ${pos!! + 1}"
                    file != null -> "Tệp ${file.name}"
                    else -> "Nguồn"
                }
                Hit(f, Text.score(terms, r.title, r.tags, r.body, r.files), body ?: file?.let { Text.snippet(it.text, terms) }, where,
                    if (!inTitle && !inTag && body == null) pos else null)
            }
            .sortedWith(if (newest) compareByDescending { it.full.note.createdAt } else compareByDescending<Hit> { it.score }.thenByDescending { it.full.note.createdAt })
    }

    suspend fun sweep() = blobLock.withLock { withContext(Dispatchers.IO) { files.sweep(dao.allSha().toSet()) } }

    companion object {
        const val LIMIT = 500
        fun of(f: Full, k: Kind): Boolean = when (k) {
            Kind.ALL -> true
            Kind.IMAGE -> f.files.any { it.isImage }
            Kind.SHOT -> f.files.any { it.isScreenshot }
            Kind.AUDIO -> f.files.any { it.isAudio }
            Kind.DOC -> f.files.any { !it.isImage && !it.isAudio }
            Kind.LINK -> f.note.url != null
            Kind.CHECK -> Checks.has(f.note.body)
            Kind.TEXT -> f.files.isEmpty() && f.note.url == null
        }
    }
}
