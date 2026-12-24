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

data class Filter(val kind: Kind = Kind.ALL, val collection: String? = null, val from: Long? = null, val marked: Boolean = false, val reminded: Boolean = false, val newest: Boolean = false, val to: Long? = null, val tag: String? = null, val source: String? = null) {
    /** Có điều kiện nào ngoài cách sắp xếp không. */
    val narrows get() = copy(newest = false) != Filter()
}

/** fileId và page: chỗ khớp nằm ở tệp nào, trang nào; null nếu khớp ở phần người dùng viết. */
data class Hit(val full: Full, val snippet: String?, val where: String, val fileId: String?, val page: Int)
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
        val p = d.note.parentId?.let { dao.get(it) } ?: return d.note.title.isNotBlank() || d.note.body.isNotBlank() || d.files.isNotEmpty() || d.tags.isNotEmpty() || dao.intakeOf(id).isNotEmpty()
        return d.note.title.trim() != p.note.title || d.note.body.trimEnd() != p.note.body || d.note.collectionId != p.note.collectionId ||
            d.tags.map { it.norm }.toSet() != p.tags.map { it.norm }.toSet() || d.files.map { it.originId } != p.files.map { it.id } || dao.intakeOf(id).any { it.state != Intake.DONE }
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
                if (t.isEmpty() && b.isBlank() && d.files.isEmpty() && dao.intakeOf(id).isEmpty()) return@withTransaction null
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
                dao.moveIntake(id, p.note.id)   // tệp đang chép dở đi theo sang ghi nhớ thật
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

    /** Bước 1: ghi sổ toàn bộ tệp được giao, cùng giao dịch với nháp, trước khi chép byte nào. */
    suspend fun receive(noteId: String, uris: List<Uri>, source: String = "", title: String = "", body: String = "") {
        val rows = record(noteId, uris, source, title, body)
        // Tên và kích thước để người dùng biết đang thiếu tệp nào. Lỗi ở đây không ảnh hưởng sổ.
        withContext(Dispatchers.IO) { rows.forEach { i -> files.info(Uri.parse(i.uri))?.let { dao.nameIntake(i.id, it.first, it.second) } } }
    }

    private suspend fun record(noteId: String, uris: List<Uri>, source: String, title: String, body: String) = db.withTransaction {
        newDraft(source, title, body, noteId)
        val from = dao.intakeOf(noteId).size
        uris.mapIndexed { i, u -> Intake(uid(), noteId, u.toString(), null, from + i, createdAt = now()) }.also { dao.addIntake(it) }
    }

    private val intakeLock = Mutex()

    /**
     * Bước 2: chép từng tệp đang chờ. Cũng được gọi lúc mở app để làm nốt phiên bị ngắt.
     * Tệp vào ghi nhớ và dòng sổ của nó đổi sang done trong MỘT giao dịch, nên chạy lại không sinh bản trùng.
     */
    suspend fun copyWaiting() = intakeLock.withLock {
        withContext(Dispatchers.IO) {
            var any = false
            for (id in dao.waitingIntake()) {
                val from = dao.intake(id)?.uri ?: continue
                val e = runCatching { any = put(id, files.read(Uri.parse(from))) || any }.exceptionOrNull() ?: continue
                if (e is kotlinx.coroutines.CancellationException) throw e
                dao.markIntake(id, Intake.FAILED, (e as? java.io.IOException)?.message?.takeIf { it.any { c -> c.code > 127 } } ?: "Chưa chép được, app gửi không cho đọc nữa")
            }
            if (any) onFiles()
        }
    }

    /** Chọn lại đúng một tệp thiếu. Các dòng khác giữ nguyên. */
    suspend fun refill(intake: String, uri: Uri) { dao.refillIntake(intake, uri.toString(), withContext(Dispatchers.IO) { files.info(uri) }?.first); copyWaiting() }

    /** Chọn lại nhiều tệp: khớp theo tên trước, còn lại theo thứ tự. Chọn thiếu thì phần chưa chọn vẫn nằm trong danh sách thiếu. */
    suspend fun refillMany(noteId: String, uris: List<Uri>) {
        val left = dao.intakeOf(noteId).filter { it.state == Intake.FAILED }.toMutableList()
        val picked = withContext(Dispatchers.IO) { uris.map { it to files.info(it)?.first } }.toMutableList()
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
            dao.insert(f.note.copy(id = c, title = f.name.take(120) + " (bản sao)", parentId = null, pinned = false, favorite = false, archived = false, viewedAt = null, deletedAt = null, createdAt = t, updatedAt = t))
            f.tags.forEach { dao.insert(it.copy(noteId = c)) }
            f.files.forEach { a ->
                val n = uid()
                dao.insert(a.copy(id = n, noteId = c, originId = null, attempts = 0, textState = if (a.textState == TextState.RUNNING) TextState.PENDING else a.textState))
                dao.pagesOf(a.id).forEach { p -> dao.put(p.copy(attachmentId = n, tries = 0, state = if (p.state == PageState.READING) PageState.WAITING else p.state)) }
            }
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
        // Chưa gõ gì nhưng đã chọn bộ lọc: liệt kê mọi ghi nhớ đúng bộ lọc.
        if (terms.isEmpty() && !f.narrows) return@withContext Found(0, emptyList())
        val m = Text.match(q)
        val tagged = f.tag?.let { dao.tagged(it).toHashSet() }
        val all = (if (terms.isEmpty()) dao.metas() else dao.matches(m)).filter { pass(it, f) && (tagged == null || it.id in tagged) }
        val order = if (f.newest || terms.isEmpty()) all.sortedByDescending { it.createdAt } else {
            val t = dao.inTitle(m).toHashSet(); val g = dao.inTags(m).toHashSet(); val b = dao.inBody(m).toHashSet(); val x = dao.inFiles(m).toHashSet()
            fun s(i: String) = (if (i in t) 100 else 0) + (if (i in g) 80 else 0) + (if (i in b) 30 else 0) + (if (i in x) 10 else 0)
            all.map { it to s(it.id) }.sortedWith(compareByDescending<Pair<Meta, Int>> { it.second }.thenByDescending { it.first.createdAt }).map { it.first }
        }
        val ids = order.take(limit).map { it.id }
        val full = ids.chunked(500).flatMap { dao.byIds(it) }.associateBy { it.note.id }
        Found(all.size, ids.mapNotNull { full[it] }.map { if (terms.isEmpty()) Hit(it, null, "", null, 0) else locate(it, terms) })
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
            else -> "Nguồn"
        }
        return Hit(f, body, where, null, 0)
    }

    suspend fun sweep(age: Long = 86_400_000) = blobLock.withLock { withContext(Dispatchers.IO) { files.sweep(dao.allSha().toSet() + frozen, age) } }

    companion object {
        const val ASKED = "Đang đọc các trang scan"
        const val PAGE = 50
        fun pass(m: Meta, f: Filter): Boolean = (f.collection == null || m.collectionId == f.collection) && (f.from == null || m.createdAt >= f.from) && (f.to == null || m.createdAt < f.to) && (f.source == null || m.source == f.source) &&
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
