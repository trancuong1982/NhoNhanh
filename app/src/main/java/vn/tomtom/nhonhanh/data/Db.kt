package vn.tomtom.nhonhanh.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import vn.tomtom.nhonhanh.core.Checks
import vn.tomtom.nhonhanh.core.Plan
import vn.tomtom.nhonhanh.core.Repeat

/**
 * state = saved: ghi nhớ thật. state = draft: bản nháp.
 * Sửa ghi nhớ đã lưu là làm trên một nháp riêng có parentId trỏ về bản gốc; bản gốc chỉ đổi khi bấm Lưu,
 * nên Bỏ luôn trả về nguyên trạng cả chữ, ảnh, tag và nhóm.
 */
@Entity(tableName = "note", indices = [Index("state", "deletedAt", "archived", "createdAt"), Index("collectionId"), Index("parentId", unique = true)])
data class Note(
    @PrimaryKey val id: String,
    val title: String = "",
    val body: String = "",
    val url: String? = null,
    val source: String = "",
    val collectionId: String? = null,
    val state: String = "draft",
    val parentId: String? = null,
    val pinned: Boolean = false,
    val favorite: Boolean = false,
    val archived: Boolean = false,
    val isPrivate: Boolean = false,
    val suggestOff: Boolean = false,
    val eventAt: Long? = null,
    val viewedAt: Long? = null,
    val deletedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    /** Mẫu đang dùng (Form.code), null là ghi nhớ thường. */
    val template: String? = null,
    /** Lưu tạm đến khi hoàn thành. false: lưu lâu dài. Chỉ người dùng bấm Hoàn thành mới đưa ghi nhớ tạm vào Thùng rác. */
    @ColumnInfo(defaultValue = "0") val temp: Boolean = false,
)

/**
 * Một ô đã điền của mẫu. Nhãn lưu kèm, nên bỏ mẫu rồi vẫn biết ô này là gì.
 * raw, attachmentId, page, fromFile: nguồn, chỉ có khi ô lấy từ gợi ý của máy. sure: người dùng tự gõ, đã sửa hoặc đã xác nhận.
 */
@Entity(tableName = "field", primaryKeys = ["noteId", "key"],
    foreignKeys = [ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Attachment::class, parentColumns = ["id"], childColumns = ["attachmentId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("attachmentId")])
data class Field(val noteId: String, val key: String, val label: String, val value: String, val position: Int, val raw: String? = null, val attachmentId: String? = null, val page: Int = 0, val fromFile: Boolean = false, val sure: Boolean = true)

/** Hồ sơ: tập hợp ghi nhớ quanh một chủ đề. cover: tệp dùng làm bìa. */
@Entity(tableName = "dossier", foreignKeys = [ForeignKey(entity = Attachment::class, parentColumns = ["id"], childColumns = ["cover"], onDelete = ForeignKey.SET_NULL)], indices = [Index("cover")])
data class Dossier(@PrimaryKey val id: String, val name: String, val about: String = "", val cover: String? = null, val pinned: Boolean = false, val createdAt: Long, val updatedAt: Long)

/** Liên kết ghi nhớ với hồ sơ. Chỉ là liên kết: không chép ghi nhớ, không chép tệp. */
@Entity(tableName = "dossier_note", primaryKeys = ["dossierId", "noteId"], indices = [Index("noteId")],
    foreignKeys = [ForeignKey(entity = Dossier::class, parentColumns = ["id"], childColumns = ["dossierId"], onDelete = ForeignKey.CASCADE), ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)])
data class Link(val dossierId: String, val noteId: String, val addedAt: Long)

/** Hồ sơ kèm số ghi nhớ đang thấy được, lần cập nhật gần nhất và tệp làm bìa (đã chọn, hoặc ảnh đầu tiên). */
data class Folder(@Embedded val d: Dossier, val n: Int, val last: Long, val face: String?)

/** Trạng thái đọc chữ của một tệp. */
object TextState {
    const val NONE = "none"         // không có gì để đọc
    const val PENDING = "pending"
    const val RUNNING = "running"
    const val DONE = "done"
    const val PARTIAL = "partial"   // PDF còn trang scan chờ người dùng yêu cầu đọc
    const val FAILED = "failed"
}

/** originId: chỉ có ở nháp sửa, trỏ về tệp gốc tương ứng. Tệp vật lý đặt tên theo sha256 và có thể dùng chung. */
@Entity(
    tableName = "attachment",
    foreignKeys = [ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("noteId"), Index("sha256"), Index("textState")],
)
data class Attachment(
    @PrimaryKey val id: String,
    val noteId: String,
    val originId: String? = null,
    val position: Int,
    val name: String,
    val mime: String,
    val size: Long,
    val sha256: String,
    val durationMs: Long? = null,
    val pages: Int? = null,
    val textState: String = TextState.NONE,
    val textError: String? = null,
    val attempts: Int = 0,
    val createdAt: Long,
) {
    val isImage get() = mime.startsWith("image/")
    val isAudio get() = mime.startsWith("audio/")
    val isPdf get() = mime == "application/pdf"
    val isScreenshot get() = isImage && name.contains("screenshot", true)
}

/** Trạng thái đọc của từng trang. Một trang lỗi không che được trang khác, và không bao giờ tính là đã đọc. */
object PageState {
    const val WAITING = "waiting"
    const val READING = "reading"
    const val DONE = "done"
    const val EMPTY = "empty"     // đọc được trang, không thấy chữ
    const val FAILED = "failed"
}

/** Một tệp người dùng đã giao cho app. Ghi ngay khi nhận, xóa trong cùng giao dịch với lúc tệp vào ghi nhớ. */
@Entity(tableName = "intake", foreignKeys = [ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)], indices = [Index("noteId")])
data class Intake(@PrimaryKey val id: String, val noteId: String, val uri: String, val name: String?, val position: Int, val state: String = WAITING, val error: String? = null, val createdAt: Long, val size: Long? = null, val again: Boolean = false) {
    companion object { const val WAITING = "waiting"; const val DONE = "done"; const val FAILED = "failed" }
}

/** Phiên ghi âm đã nhập xong. Id phiên không đổi, nên phục hồi bao nhiêu lần cũng chỉ có một bản. */
@Entity(tableName = "rec_session")
data class RecSession(@PrimaryKey val id: String, val sha256: String, val committedAt: Long)

/**
 * Chữ của từng trang (ảnh là trang 0). machineText: máy đọc. userText: người dùng sửa hoặc tự tóm tắt.
 * Hai bản lưu riêng, máy đọc lại không ghi đè bản sửa. source: ocr, pdf, manual (sau này: transcript).
 */
@Entity(
    tableName = "piece", primaryKeys = ["attachmentId", "page"],
    foreignKeys = [ForeignKey(entity = Attachment::class, parentColumns = ["id"], childColumns = ["attachmentId"], onDelete = ForeignKey.CASCADE)],
)
data class Piece(
    val attachmentId: String,
    val page: Int,
    val source: String,
    val machineText: String? = null,
    val userText: String? = null,
    val boxes: String? = null,
    val updatedAt: Long,
    val state: String = PageState.DONE,
    val tries: Int = 0,
) {
    val text get() = userText ?: machineText ?: ""
}

@Entity(tableName = "tag", primaryKeys = ["noteId", "norm"],
    foreignKeys = [ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)])
data class Tag(val noteId: String, val norm: String, val name: String)

@Entity(tableName = "collection")
data class Collection(@PrimaryKey val id: String, val name: String, val position: Int, val hidden: Boolean = false)

/** Khóa chính là noteId nên mỗi ghi nhớ có tối đa một lịch nhắc. */
@Entity(tableName = "reminder",
    foreignKeys = [ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)])
data class Reminder(
    @PrimaryKey val noteId: String,
    val base: Long,
    val repeat: String,
    val at: Long?,
    val snooze: Long?,
    val due: Boolean,
    val dueAt: Long?,
    val zone: String,
) {
    val plan get() = Plan(base, Repeat.entries.firstOrNull { it.name == repeat } ?: Repeat.NONE, at, snooze, due, dueAt, zone)
    companion object { fun of(id: String, p: Plan) = Reminder(id, p.base, p.repeat.name, p.at, p.snooze, p.due, p.dueAt, p.zone) }
}

/**
 * Thông tin người dùng đã xác nhận, đã sửa hoặc đã ẩn. Thông tin máy tự nhận ra mà chưa ai bấm thì KHÔNG lưu, chỉ hiện là gợi ý.
 * raw: đúng chữ trong nguồn lúc nhận ra, để biết gợi ý nào đã được xử lý. attachmentId và page: nguồn; tệp nguồn bị bỏ thì còn giá trị, mất chỗ xem lại.
 */
@Entity(tableName = "fact",
    foreignKeys = [ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Attachment::class, parentColumns = ["id"], childColumns = ["attachmentId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("noteId"), Index("attachmentId")])
data class Known(
    @PrimaryKey val id: String,
    val noteId: String,
    val kind: String,
    val label: String,
    val value: String,
    val raw: String,
    val attachmentId: String?,
    val page: Int,
    val state: String = OK,
    val createdAt: Long,
    /** Lúc nhận ra thì nguồn là một tệp. attachmentId trống mà cờ này bật nghĩa là tệp đã bị bỏ. */
    val fromFile: Boolean = attachmentId != null,
) {
    val key get() = vn.tomtom.nhonhanh.core.Facts.key(kind, raw)
    companion object { const val OK = "ok"; const val HIDDEN = "hidden" }
}

@Fts4(notIndexed = ["noteId"])
@Entity(tableName = "note_fts")
data class NoteFts(val noteId: String, val title: String, val tags: String, val body: String, val files: String)

const val UNNAMED = "Ảnh chưa đặt tên"

data class Full(
    @Embedded val note: Note,
    @Relation(parentColumn = "id", entityColumn = "noteId") val rawFiles: List<Attachment>,
    @Relation(parentColumn = "id", entityColumn = "noteId") val tags: List<Tag>,
    @Relation(parentColumn = "id", entityColumn = "noteId") val reminder: Reminder?,
    @Relation(parentColumn = "id", entityColumn = "noteId") val rawFields: List<Field> = emptyList(),
) {
    val fields get() = rawFields.sortedBy { it.position }
    val files get() = rawFiles.sortedBy { it.position }
    /** Không có chữ nào của người dùng để làm tên. Màn hình thay bằng nhãn gợi ý từ chữ trong ảnh; dữ liệu và tiêu đề không đổi. */
    val unnamed get() = name == UNNAMED && note.title.isBlank()
    val name: String get() = note.title.ifBlank {
        fields.firstOrNull { it.key in vn.tomtom.nhonhanh.core.Form.NAMES }?.value?.take(80) ?: note.body.lineSequence().map { it.removePrefix(Checks.OFF).removePrefix(Checks.ON).trim() }.firstOrNull { it.isNotEmpty() }?.take(80)
            ?: files.firstOrNull()?.let { if (it.isImage) UNNAMED else it.name }
            ?: note.url ?: "Chưa đặt tên"
    }
}

/** Dòng nhóm và số ghi nhớ; id null là Hộp đến. */
data class Count(val id: String?, val n: Int)

const val META = """SELECT n.id, n.createdAt, n.collectionId, n.pinned, n.favorite, n.url IS NOT NULL AS hasUrl,
        (n.body LIKE '%☐ %' OR n.body LIKE '%☑ %') AS hasCheck,
        (SELECT COUNT(*) FROM attachment a WHERE a.noteId=n.id AND a.mime LIKE 'image/%') AS images,
        (SELECT COUNT(*) FROM attachment a WHERE a.noteId=n.id AND a.mime LIKE 'image/%' AND a.name LIKE '%screenshot%') AS shots,
        (SELECT COUNT(*) FROM attachment a WHERE a.noteId=n.id AND a.mime LIKE 'audio/%') AS audios,
        (SELECT COUNT(*) FROM attachment a WHERE a.noteId=n.id) AS files,
        EXISTS(SELECT 1 FROM reminder r WHERE r.noteId=n.id AND (r.at IS NOT NULL OR r.snooze IS NOT NULL OR r.due)) AS reminded, n.source, n.temp
        FROM note n WHERE n.state='saved' AND n.deletedAt IS NULL"""

/** face: bìa đã chọn, chỉ khi ghi nhớ chứa nó còn trong hồ sơ và không nằm trong thùng rác; không thì ảnh đầu tiên. Lựa chọn vẫn được nhớ, nên hoàn tác thì bìa trở lại. */
const val FOLDER = """SELECT d.*, (SELECT COUNT(*) FROM dossier_note l JOIN note n ON n.id=l.noteId WHERE l.dossierId=d.id AND n.state='saved' AND n.deletedAt IS NULL) AS n,
        MAX(d.updatedAt, COALESCE((SELECT MAX(n.updatedAt) FROM dossier_note l JOIN note n ON n.id=l.noteId WHERE l.dossierId=d.id AND n.state='saved' AND n.deletedAt IS NULL), 0)) AS last,
        COALESCE((SELECT a.id FROM attachment a JOIN note n ON n.id=a.noteId JOIN dossier_note l ON l.noteId=n.id AND l.dossierId=d.id WHERE a.id=d.cover AND n.state='saved' AND n.deletedAt IS NULL), (SELECT a.id FROM dossier_note l JOIN note n ON n.id=l.noteId JOIN attachment a ON a.noteId=n.id WHERE l.dossierId=d.id AND n.state='saved' AND n.deletedAt IS NULL AND a.mime LIKE 'image/%' ORDER BY l.addedAt, a.position LIMIT 1)) AS face
        FROM dossier d"""

/** Thông tin vừa đủ để lọc và xếp hạng, không kéo nội dung dài vào bộ nhớ. */
data class Meta(val id: String, val createdAt: Long, val collectionId: String?, val pinned: Boolean, val favorite: Boolean, val hasUrl: Boolean, val hasCheck: Boolean,
    val images: Int, val shots: Int, val audios: Int, val files: Int, val reminded: Boolean, val source: String = "", val temp: Boolean = false)

data class Unfinished(val id: String, val noteId: String, val name: String, val mime: String, val textState: String, val textError: String?, val pages: Int?, val waiting: Int, val failed: Int)

@Dao
interface NoteDao {
    @Transaction @Query("SELECT * FROM note WHERE state='saved' AND deletedAt IS NULL AND archived=0 ORDER BY createdAt DESC")
    fun active(): Flow<List<Full>>
    @Transaction @Query("SELECT * FROM note WHERE state='saved' AND deletedAt IS NULL AND archived=0 ORDER BY createdAt DESC LIMIT :n") suspend fun widgetRecent(n: Int): List<Full>
    @Transaction @Query("SELECT * FROM note WHERE state='saved' AND deletedAt IS NULL AND archived=0 AND pinned=1 AND (:group IS NULL OR collectionId=:group) ORDER BY createdAt DESC LIMIT :n") suspend fun widgetPinned(group: String?, n: Int): List<Full>
    @Transaction @Query("SELECT note.* FROM note JOIN reminder r ON r.noteId=note.id WHERE state='saved' AND deletedAt IS NULL AND archived=0 AND (r.due OR r.at<=:until OR r.snooze<=:until) ORDER BY r.due DESC, MIN(COALESCE(r.snooze,r.at),COALESCE(r.at,r.snooze)) LIMIT :n") suspend fun widgetDue(until: Long, n: Int): List<Full>
    @Transaction @Query("SELECT * FROM note WHERE state='saved' AND deletedAt IS NULL AND archived=1 ORDER BY createdAt DESC")
    fun archived(): Flow<List<Full>>
    @Transaction @Query("SELECT * FROM note WHERE state='saved' AND deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun trash(): Flow<List<Full>>
    /** Nháp mới tinh chưa có gì bên trong (mở ra rồi thoát hẳn app) thì không báo, để không nhắc người dùng về một nháp trống. Nháp chỉ có tệp chưa chép được hoặc chỉ điền ô của mẫu thì vẫn phải thấy. */
    @Transaction @Query("""SELECT * FROM note WHERE state='draft' AND (parentId IS NOT NULL OR trim(title)!='' OR trim(body)!='' OR url IS NOT NULL
        OR EXISTS(SELECT 1 FROM attachment a WHERE a.noteId=note.id) OR EXISTS(SELECT 1 FROM tag t WHERE t.noteId=note.id)
        OR EXISTS(SELECT 1 FROM intake i WHERE i.noteId=note.id AND i.state<>'done') OR EXISTS(SELECT 1 FROM field f WHERE f.noteId=note.id)) ORDER BY updatedAt DESC""")
    fun drafts(): Flow<List<Full>>
    @Transaction @Query("SELECT * FROM note WHERE id=:id") fun watch(id: String): Flow<Full?>
    @Transaction @Query("SELECT * FROM note WHERE id=:id") suspend fun get(id: String): Full?
    @Transaction @Query("SELECT * FROM note WHERE parentId=:id") suspend fun copyOf(id: String): Full?
    @Transaction @Query("SELECT * FROM note WHERE parentId=:id") fun watchCopy(id: String): Flow<Full?>
    @Transaction @Query("SELECT * FROM note WHERE id IN (:ids)") suspend fun byIds(ids: List<String>): List<Full>

    @Query(META + " AND n.id IN (SELECT noteId FROM note_fts WHERE note_fts MATCH :q)") suspend fun matches(q: String): List<Meta>
    @Query(META) suspend fun metas(): List<Meta>
    /** Phát lại mỗi khi có ghi nhớ hay lịch nhắc thay đổi, từ bất cứ đâu, kể cả nút trên thông báo. Con số không mang ý nghĩa; chỉ dùng để biết lúc cần tìm lại. */
    @Query("SELECT (SELECT COUNT(*) FROM note) + (SELECT COUNT(*) FROM reminder)") fun changes(): Flow<Int>
    @Query("SELECT noteId FROM note_fts WHERE note_fts MATCH :q") suspend fun ids(q: String): List<String>
    @Query("SELECT id FROM note WHERE collectionId=:id") suspend fun inGroup(id: String): List<String>
    @Query("SELECT * FROM collection ORDER BY position, name") suspend fun groups(): List<Collection>
    /** Kho từ của chỉ mục, để tìm gần đúng. */
    @RawQuery suspend fun words(q: androidx.sqlite.db.SupportSQLiteQuery): List<String>

    @Query("SELECT noteId FROM field WHERE `key`='expires' UNION SELECT noteId FROM fact WHERE kind='date' AND state='ok' AND label='Ngày hết hạn'") suspend fun withDates(): List<String>
    @Query("SELECT * FROM field WHERE noteId=:id ORDER BY position") suspend fun fields(id: String): List<Field>
    @Upsert suspend fun put(f: Field)
    @Query("DELETE FROM field WHERE noteId=:id") suspend fun clearFields(id: String)

    @Query(FOLDER + " ORDER BY d.pinned DESC, last DESC") fun folders(): Flow<List<Folder>>
    @Query(FOLDER + " WHERE d.id=:id") fun watchFolder(id: String): Flow<Folder?>
    @Query("SELECT * FROM dossier WHERE id=:id") suspend fun dossier(id: String): Dossier?
    @Query("SELECT * FROM dossier") suspend fun dossiers(): List<Dossier>
    @Query("SELECT dossierId FROM dossier_note WHERE noteId=:id") fun watchDossiersOf(id: String): Flow<List<String>>
    @Query("SELECT dossierId FROM dossier_note WHERE noteId=:id") suspend fun dossiersOf(id: String): List<String>
    @Query("SELECT * FROM dossier_note WHERE noteId=:id") suspend fun links(id: String): List<Link>
    @Query("SELECT id FROM note WHERE parentId=:id") suspend fun copyId(id: String): String?
    @Query("SELECT COUNT(*) FROM note WHERE id=:id AND state='saved'") suspend fun isSaved(id: String): Boolean
    /** Chữ đọc được trong ảnh đầu tiên có chữ, để làm nhãn gợi ý cho ảnh chưa đặt tên. */
    @Query("SELECT substr(COALESCE(p.userText, p.machineText), 1, 2000) FROM piece p JOIN attachment a ON a.id=p.attachmentId WHERE a.noteId=:id AND a.mime LIKE 'image/%' AND trim(COALESCE(p.userText, p.machineText, ''))<>'' ORDER BY a.position LIMIT 1") fun watchSeen(id: String): Flow<String?>
    @Query("SELECT noteId FROM dossier_note WHERE dossierId=:id") suspend fun inDossier(id: String): List<String>
    @Transaction @Query("SELECT note.* FROM note JOIN dossier_note l ON l.noteId=note.id WHERE l.dossierId=:id AND state='saved' AND deletedAt IS NULL ORDER BY l.addedAt DESC, note.createdAt DESC") fun watchInDossier(id: String): Flow<List<Full>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(l: Link): Long
    @Query("DELETE FROM dossier_note WHERE dossierId=:d AND noteId=:n") suspend fun unlink(d: String, n: String)
    @Upsert suspend fun put(d: Dossier)
    @Query("UPDATE dossier SET updatedAt=:now WHERE id=:id") suspend fun touch(id: String, now: Long)
    @Query("DELETE FROM dossier WHERE id=:id") suspend fun deleteDossier(id: String)

    @Query("SELECT * FROM fact WHERE noteId=:id ORDER BY createdAt") fun watchFacts(id: String): Flow<List<Known>>
    @Query("SELECT * FROM fact WHERE noteId=:id ORDER BY createdAt") suspend fun facts(id: String): List<Known>
    @Query("SELECT * FROM fact WHERE id=:id") suspend fun fact(id: String): Known?
    @Upsert suspend fun put(f: Known)
    @Query("DELETE FROM fact WHERE id=:id") suspend fun dropFact(id: String)

    @Query("SELECT noteId FROM tag WHERE norm=:norm") suspend fun tagged(norm: String): List<String>
    @Query("SELECT source FROM note WHERE state='saved' AND deletedAt IS NULL AND source<>'' GROUP BY source ORDER BY COUNT(*) DESC, source") fun sources(): Flow<List<String>>

    // Tổng quan chỉ lấy đúng số dòng cần hiện, nên vẫn nhanh khi có hàng nghìn ghi nhớ.
    @Transaction @Query("SELECT * FROM note WHERE state='saved' AND deletedAt IS NULL AND archived=0 ORDER BY createdAt DESC LIMIT :n") fun newest(n: Int): Flow<List<Full>>
    @Transaction @Query("SELECT * FROM note WHERE state='saved' AND deletedAt IS NULL AND archived=0 AND pinned=1 ORDER BY createdAt DESC LIMIT :n") fun pinned(n: Int): Flow<List<Full>>
    @Transaction @Query("SELECT * FROM note WHERE state='saved' AND deletedAt IS NULL AND viewedAt IS NOT NULL ORDER BY viewedAt DESC LIMIT :n") fun seen(n: Int): Flow<List<Full>>
    @Query("SELECT COUNT(*) FROM reminder r JOIN note n ON n.id=r.noteId WHERE r.due AND n.state='saved' AND n.deletedAt IS NULL AND n.archived=0") fun dueCount(): Flow<Int>
    /** Ghi nhớ tạm chưa xong mà không còn lần nhắc nào phía trước. Vẫn phải thấy, vì app không tự bỏ. */
    @Query("SELECT COUNT(*) FROM note n LEFT JOIN reminder r ON r.noteId=n.id WHERE n.temp AND n.state='saved' AND n.deletedAt IS NULL AND n.archived=0 AND (r.noteId IS NULL OR (r.at IS NULL AND r.snooze IS NULL AND NOT r.due))") fun openTemps(): Flow<Int>
    @Query("SELECT collectionId AS id, COUNT(*) AS n FROM note WHERE state='saved' AND deletedAt IS NULL AND archived=0 GROUP BY collectionId ORDER BY n DESC") fun groupCounts(): Flow<List<Count>>
    @Query("SELECT noteId FROM note_fts WHERE title MATCH :q") suspend fun inTitle(q: String): List<String>
    @Query("SELECT noteId FROM note_fts WHERE tags MATCH :q") suspend fun inTags(q: String): List<String>
    @Query("SELECT noteId FROM note_fts WHERE body MATCH :q") suspend fun inBody(q: String): List<String>
    @Query("SELECT noteId FROM note_fts WHERE files MATCH :q") suspend fun inFiles(q: String): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(n: Note): Long
    @Update suspend fun update(n: Note)
    @Query("DELETE FROM note WHERE id=:id") suspend fun delete(id: String)
    /** Chỉ ghi được vào nháp: gõ đến muộn không thể làm đổi bản đã lưu. */
    @Query("UPDATE note SET title=:t, body=:b, updatedAt=:now WHERE id=:id AND state='draft'")
    suspend fun typing(id: String, t: String, b: String, now: Long): Int
    @Query("UPDATE note SET viewedAt=:now WHERE id=:id AND state='saved'") suspend fun viewed(id: String, now: Long)

    @Insert suspend fun insert(a: Attachment)
    @Update suspend fun update(a: Attachment)
    @Query("SELECT * FROM attachment WHERE id=:id") suspend fun file(id: String): Attachment?
    @Query("DELETE FROM attachment WHERE id=:id") suspend fun deleteFile(id: String)
    @Query("SELECT COALESCE(MAX(position)+1, 0) FROM attachment WHERE noteId=:id") suspend fun nextPos(id: String): Int
    @Query("SELECT COUNT(*) FROM attachment WHERE sha256=:sha") suspend fun refs(sha: String): Int
    @Query("SELECT DISTINCT sha256 FROM attachment") suspend fun allSha(): List<String>
    @Transaction @Query("""SELECT * FROM note WHERE state='saved' AND deletedAt IS NULL AND id<>:id AND id<>COALESCE((SELECT parentId FROM note WHERE id=:id),'')
        AND id IN (SELECT noteId FROM attachment WHERE sha256 IN (SELECT sha256 FROM attachment WHERE noteId=:id AND originId IS NULL)) LIMIT 3""")
    fun sameFiles(id: String): Flow<List<Full>>

    // Bản sao trong nháp sửa (originId khác null) không cần đọc chữ lại.
    @Query("SELECT * FROM attachment WHERE textState='pending' AND originId IS NULL ORDER BY createdAt DESC LIMIT 1") suspend fun nextPending(): Attachment?
    /** Gồm cả tệp đang đọc dở lúc app bị tắt: hàng 'running' chỉ được gỡ ra khi có người gọi bộ đọc. */
    @Query("SELECT EXISTS(SELECT 1 FROM attachment WHERE textState IN ('pending','running') AND originId IS NULL)") suspend fun hasUnread(): Boolean
    @Query("UPDATE attachment SET textState='running', attempts=attempts+1 WHERE id=:id") suspend fun running(id: String)
    @Query("SELECT COUNT(*) FROM attachment a JOIN note n ON n.id=a.noteId WHERE a.textState IN ('pending','running') AND a.originId IS NULL AND n.state='saved' AND n.deletedAt IS NULL")
    fun unread(): Flow<Int>
    @Query("""SELECT a.id, a.noteId, a.name, a.mime, a.textState, a.textError, a.pages,
        (SELECT COUNT(*) FROM piece p WHERE p.attachmentId=a.id AND p.state IN ('waiting','reading')) AS waiting,
        (SELECT COUNT(*) FROM piece p WHERE p.attachmentId=a.id AND p.state='failed') AS failed
        FROM attachment a JOIN note n ON n.id=a.noteId WHERE a.textState IN ('pending','running','partial','failed') AND a.originId IS NULL AND n.state='saved' AND n.deletedAt IS NULL ORDER BY a.createdAt DESC""")
    fun unfinished(): Flow<List<Unfinished>>
    @Query("UPDATE attachment SET textState=CASE WHEN attempts>=3 THEN 'failed' ELSE 'pending' END, textError=CASE WHEN attempts>=3 THEN 'Đọc chữ bị dừng nhiều lần' ELSE textError END WHERE textState='running'")
    suspend fun recoverRunning()
    // Trang làm app chết hai lần thì đánh dấu lỗi riêng trang đó, các trang khác vẫn đọc tiếp.
    @Query("UPDATE piece SET state=CASE WHEN tries>=2 THEN 'failed' ELSE 'waiting' END WHERE state='reading'") suspend fun recoverPages()
    @Query("UPDATE attachment SET attempts=0 WHERE id=:id") suspend fun progressed(id: String)
    @Query("SELECT * FROM piece WHERE attachmentId=:id ORDER BY page") suspend fun pagesOf(id: String): List<Piece>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addPages(p: List<Piece>)
    @Query("UPDATE piece SET state='waiting', tries=0 WHERE attachmentId=:id AND state='failed'") suspend fun retryFailed(id: String)

    @Insert suspend fun addIntake(i: List<Intake>)
    @Query("SELECT * FROM intake WHERE id=:id") suspend fun intake(id: String): Intake?
    @Query("SELECT * FROM intake WHERE noteId=:id ORDER BY position") fun watchIntake(id: String): Flow<List<Intake>>
    @Query("SELECT * FROM intake WHERE noteId=:id ORDER BY position") suspend fun intakeOf(id: String): List<Intake>
    @Query("SELECT id FROM intake WHERE state='waiting' ORDER BY createdAt, position") suspend fun waitingIntake(): List<String>
    @Query("UPDATE intake SET state=:state, error=:error WHERE id=:id") suspend fun markIntake(id: String, state: String, error: String?)
    @Query("UPDATE intake SET noteId=:to WHERE noteId=:from") suspend fun moveIntake(from: String, to: String)
    @Query("DELETE FROM intake WHERE noteId=:id AND state='failed'") suspend fun dropFailed(id: String)
    @Query("UPDATE intake SET name=:name, size=:size WHERE id=:id") suspend fun nameIntake(id: String, name: String?, size: Long?)
    @Query("UPDATE intake SET uri=:uri, name=COALESCE(name, :name), state='waiting', error=NULL, again=1 WHERE id=:id AND state='failed'") suspend fun refillIntake(id: String, uri: String, name: String?): Int
    @Query("SELECT COUNT(*) FROM attachment WHERE noteId=:noteId AND sha256=:sha") suspend fun hasSha(noteId: String, sha: String): Int
    @Query("SELECT id FROM note WHERE state='saved'") suspend fun savedIds(): List<String>
    @Query("SELECT COUNT(*) FROM intake WHERE state='waiting'") suspend fun waitingCount(): Int
    @Query("SELECT r.at FROM reminder r JOIN note n ON n.id=r.noteId WHERE r.at IS NOT NULL AND n.state='saved' AND n.deletedAt IS NULL AND n.archived=0 UNION ALL SELECT r.snooze FROM reminder r JOIN note n ON n.id=r.noteId WHERE r.snooze IS NOT NULL AND n.state='saved' AND n.deletedAt IS NULL AND n.archived=0") suspend fun remindTimes(): List<Long>
    @Query("DELETE FROM intake WHERE noteId=:id AND NOT EXISTS (SELECT 1 FROM intake WHERE noteId=:id AND state<>'done')") suspend fun tidyIntake(id: String)

    @Query("SELECT * FROM rec_session WHERE id=:id") suspend fun session(id: String): RecSession?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(s: RecSession): Long
    @Query("SELECT * FROM piece WHERE attachmentId IN (SELECT id FROM attachment WHERE noteId=:noteId) ORDER BY page") suspend fun pieces(noteId: String): List<Piece>
    @Query("SELECT * FROM piece WHERE attachmentId IN (SELECT id FROM attachment WHERE noteId=:noteId) ORDER BY page") fun watchPieces(noteId: String): Flow<List<Piece>>
    @Query("SELECT * FROM piece WHERE attachmentId=:id AND page=:page") suspend fun piece(id: String, page: Int): Piece?
    @Upsert suspend fun put(p: Piece)

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(t: Tag)
    @Query("DELETE FROM tag WHERE noteId=:id AND norm=:norm") suspend fun untag(id: String, norm: String)
    @Query("SELECT COUNT(*) FROM tag WHERE noteId=:id AND norm=:norm") suspend fun hasTag(id: String, norm: String): Int
    @Query("DELETE FROM tag WHERE noteId=:id") suspend fun clearTags(id: String)
    @Query("SELECT name FROM tag JOIN note ON note.id=tag.noteId WHERE note.state='saved' GROUP BY norm ORDER BY COUNT(*) DESC LIMIT 200") fun knownTags(): Flow<List<String>>
    /** Mọi tag, hay dùng trước. Chỗ chọn tag dùng hàm này để không mục nào bị khuất. */
    @Query("SELECT name FROM tag JOIN note ON note.id=tag.noteId WHERE note.state='saved' GROUP BY norm ORDER BY COUNT(*) DESC, norm") fun allTags(): Flow<List<String>>

    @Query("SELECT * FROM collection ORDER BY position, name") fun collections(): Flow<List<Collection>>
    @Insert suspend fun insert(c: Collection)
    @Update suspend fun update(c: Collection)
    @Query("DELETE FROM collection WHERE id=:id") suspend fun deleteCollection(id: String)
    @Query("UPDATE note SET collectionId=:to WHERE collectionId=:from") suspend fun moveCollection(from: String, to: String?)

    @Upsert suspend fun put(r: Reminder)
    @Query("DELETE FROM reminder WHERE noteId=:id") suspend fun clearReminder(id: String)
    @Query("SELECT noteId FROM reminder") suspend fun reminded(): List<String>

    @Insert suspend fun insert(f: NoteFts)
    @Query("DELETE FROM note_fts WHERE noteId=:id") suspend fun clearIndex(id: String)
    @Query("DELETE FROM note_fts") suspend fun clearIndexes()
}

@Database(entities = [Note::class, Attachment::class, Piece::class, Tag::class, Collection::class, Reminder::class, Intake::class, RecSession::class, Known::class, Field::class, Dossier::class, Link::class, NoteFts::class], version = Db.VERSION, exportSchema = true)
abstract class Db : RoomDatabase() {
    abstract fun dao(): NoteDao
    var valve: Valve? = null; private set

    companion object {
        const val VERSION = 9
        /** Cách dựng chỉ mục tìm. Đổi cách dựng thì tăng số này, app tự dựng lại lúc mở. Ghi trong chính tệp sổ, nên sổ khôi phục hay quay lại cũng tự biết. */
        const val INDEX = 2
        val defaults = listOf("Công việc", "Cá nhân", "Gia đình", "Mua sắm", "Du lịch", "Ý tưởng", "Tài liệu", "Khác")

        /** 0.1.0 sang 0.2.0. Phần đang sửa dở của ghi nhớ đã lưu được chuyển thành nháp sửa riêng, không mất chữ nào. */
        val M1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE note_new (id TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, url TEXT, source TEXT NOT NULL, collectionId TEXT, state TEXT NOT NULL, parentId TEXT,
                    pinned INTEGER NOT NULL, favorite INTEGER NOT NULL, archived INTEGER NOT NULL, isPrivate INTEGER NOT NULL, suggestOff INTEGER NOT NULL, eventAt INTEGER, viewedAt INTEGER, deletedAt INTEGER,
                    createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id))""")
                db.execSQL("""INSERT INTO note_new SELECT id, CASE WHEN state='draft' THEN COALESCE(draftTitle,title) ELSE title END, CASE WHEN state='draft' THEN COALESCE(draftBody,body) ELSE body END,
                    url, source, collectionId, state, NULL, pinned, favorite, archived, isPrivate, 0, eventAt, NULL, deletedAt, createdAt, updatedAt FROM note""")
                db.execSQL("""INSERT INTO note_new SELECT id||'-sua', COALESCE(draftTitle,title), COALESCE(draftBody,body), url, source, collectionId, 'draft', id, 0, 0, 0, isPrivate, 0, eventAt, NULL, NULL, createdAt, updatedAt
                    FROM note WHERE state='saved' AND (draftTitle IS NOT NULL OR draftBody IS NOT NULL)""")
                db.execSQL("""CREATE TABLE attachment_new (id TEXT NOT NULL, noteId TEXT NOT NULL, originId TEXT, position INTEGER NOT NULL, name TEXT NOT NULL, mime TEXT NOT NULL, size INTEGER NOT NULL, sha256 TEXT NOT NULL,
                    durationMs INTEGER, pages INTEGER, textState TEXT NOT NULL, textError TEXT, attempts INTEGER NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(id),
                    FOREIGN KEY(noteId) REFERENCES note(id) ON UPDATE NO ACTION ON DELETE CASCADE )""")
                val st = "CASE WHEN mime LIKE 'image/%' OR mime='application/pdf' THEN 'pending' ELSE 'none' END"
                db.execSQL("INSERT INTO attachment_new SELECT id, noteId, NULL, position, name, mime, size, sha256, NULL, NULL, $st, NULL, 0, createdAt FROM attachment")
                db.execSQL("""INSERT INTO attachment_new SELECT a.id||'-sua', a.noteId||'-sua', a.id, a.position, a.name, a.mime, a.size, a.sha256, NULL, NULL, 'none', NULL, 0, a.createdAt
                    FROM attachment a JOIN note_new n ON n.id = a.noteId||'-sua'""")
                db.execSQL("""CREATE TABLE tag_new (noteId TEXT NOT NULL, norm TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY(noteId, norm),
                    FOREIGN KEY(noteId) REFERENCES note(id) ON UPDATE NO ACTION ON DELETE CASCADE )""")
                db.execSQL("INSERT INTO tag_new SELECT noteId, norm, name FROM tag")
                db.execSQL("INSERT INTO tag_new SELECT t.noteId||'-sua', t.norm, t.name FROM tag t JOIN note_new n ON n.id = t.noteId||'-sua'")
                // Bỏ bảng con trước bảng cha để không kích hoạt xóa dây chuyền.
                db.execSQL("DROP TABLE tag"); db.execSQL("DROP TABLE attachment"); db.execSQL("DROP TABLE note")
                db.execSQL("ALTER TABLE note_new RENAME TO note"); db.execSQL("ALTER TABLE attachment_new RENAME TO attachment"); db.execSQL("ALTER TABLE tag_new RENAME TO tag")
                db.execSQL("CREATE INDEX index_note_state_deletedAt_archived_createdAt ON note (state, deletedAt, archived, createdAt)")
                db.execSQL("CREATE INDEX index_note_collectionId ON note (collectionId)")
                db.execSQL("CREATE UNIQUE INDEX index_note_parentId ON note (parentId)")
                db.execSQL("CREATE INDEX index_attachment_noteId ON attachment (noteId)")
                db.execSQL("CREATE INDEX index_attachment_sha256 ON attachment (sha256)")
                db.execSQL("CREATE INDEX index_attachment_textState ON attachment (textState)")
                db.execSQL("""CREATE TABLE piece (attachmentId TEXT NOT NULL, page INTEGER NOT NULL, source TEXT NOT NULL, machineText TEXT, userText TEXT, boxes TEXT, updatedAt INTEGER NOT NULL, PRIMARY KEY(attachmentId, page),
                    FOREIGN KEY(attachmentId) REFERENCES attachment(id) ON UPDATE NO ACTION ON DELETE CASCADE )""")
                db.execSQL("""CREATE TABLE reminder (noteId TEXT NOT NULL, base INTEGER NOT NULL, repeat TEXT NOT NULL, at INTEGER, snooze INTEGER, due INTEGER NOT NULL, dueAt INTEGER, PRIMARY KEY(noteId),
                    FOREIGN KEY(noteId) REFERENCES note(id) ON UPDATE NO ACTION ON DELETE CASCADE )""")
            }
        }

        val M2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE piece ADD COLUMN state TEXT NOT NULL DEFAULT 'done'")
                db.execSQL("ALTER TABLE piece ADD COLUMN tries INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE piece SET state='empty' WHERE COALESCE(machineText,'')='' AND userText IS NULL")
                // 0.2.0 có thể đã báo xong khi còn trang chưa đọc: rà lại toàn bộ PDF, trang đã có chữ không phải đọc lại.
                db.execSQL("UPDATE attachment SET textState='pending', textError=NULL, attempts=0 WHERE mime='application/pdf' AND originId IS NULL")
                db.execSQL("ALTER TABLE reminder ADD COLUMN zone TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE reminder SET zone=?", arrayOf<Any>(java.time.ZoneId.systemDefault().id))
                db.execSQL("""CREATE TABLE intake (id TEXT NOT NULL, noteId TEXT NOT NULL, uri TEXT NOT NULL, name TEXT, position INTEGER NOT NULL, state TEXT NOT NULL, error TEXT, createdAt INTEGER NOT NULL, PRIMARY KEY(id),
                    FOREIGN KEY(noteId) REFERENCES note(id) ON UPDATE NO ACTION ON DELETE CASCADE )""")
                db.execSQL("CREATE INDEX index_intake_noteId ON intake (noteId)")
                db.execSQL("CREATE TABLE rec_session (id TEXT NOT NULL, sha256 TEXT NOT NULL, committedAt INTEGER NOT NULL, PRIMARY KEY(id))")
            }
        }

        val M3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE intake ADD COLUMN size INTEGER")
                db.execSQL("ALTER TABLE intake ADD COLUMN again INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** 0.4.x sang 0.5.0: chỉ thêm bảng, không đụng dữ liệu cũ. */
        val M4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE fact (id TEXT NOT NULL, noteId TEXT NOT NULL, kind TEXT NOT NULL, label TEXT NOT NULL, value TEXT NOT NULL, raw TEXT NOT NULL, attachmentId TEXT, page INTEGER NOT NULL, state TEXT NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(id),
                    FOREIGN KEY(noteId) REFERENCES note(id) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(attachmentId) REFERENCES attachment(id) ON UPDATE NO ACTION ON DELETE SET NULL )""")
                db.execSQL("CREATE INDEX index_fact_noteId ON fact (noteId)")
                db.execSQL("CREATE INDEX index_fact_attachmentId ON fact (attachmentId)")
            }
        }

        /** Hồ sơ và mẫu. Cũng chỉ thêm. */
        val M5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE note ADD COLUMN template TEXT")
                db.execSQL("""CREATE TABLE field (noteId TEXT NOT NULL, `key` TEXT NOT NULL, label TEXT NOT NULL, value TEXT NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(noteId, `key`),
                    FOREIGN KEY(noteId) REFERENCES note(id) ON UPDATE NO ACTION ON DELETE CASCADE )""")
                db.execSQL("""CREATE TABLE dossier (id TEXT NOT NULL, name TEXT NOT NULL, about TEXT NOT NULL, cover TEXT, pinned INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id),
                    FOREIGN KEY(cover) REFERENCES attachment(id) ON UPDATE NO ACTION ON DELETE SET NULL )""")
                db.execSQL("CREATE INDEX index_dossier_cover ON dossier (cover)")
                db.execSQL("""CREATE TABLE dossier_note (dossierId TEXT NOT NULL, noteId TEXT NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(dossierId, noteId),
                    FOREIGN KEY(dossierId) REFERENCES dossier(id) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(noteId) REFERENCES note(id) ON UPDATE NO ACTION ON DELETE CASCADE )""")
                db.execSQL("CREATE INDEX index_dossier_note_noteId ON dossier_note (noteId)")
            }
        }

        /**
         * Ô của mẫu mang key theo ý nghĩa và nhớ được nguồn. Nhãn đang lưu quyết định key mới, nên nhãn và giá trị người dùng đang thấy giữ nguyên.
         * Ô điền ở bản trước không có dấu nguồn, coi là người dùng tự điền.
         */
        val M6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE fact ADD COLUMN fromFile INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE fact SET fromFile=1 WHERE attachmentId IS NOT NULL")
                db.execSQL("""CREATE TABLE field_new (noteId TEXT NOT NULL, `key` TEXT NOT NULL, label TEXT NOT NULL, value TEXT NOT NULL, position INTEGER NOT NULL, raw TEXT, attachmentId TEXT, page INTEGER NOT NULL, fromFile INTEGER NOT NULL, sure INTEGER NOT NULL, PRIMARY KEY(noteId, `key`),
                    FOREIGN KEY(noteId) REFERENCES note(id) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(attachmentId) REFERENCES attachment(id) ON UPDATE NO ACTION ON DELETE SET NULL )""")
                db.execSQL("""INSERT INTO field_new SELECT noteId, CASE `key`
                    WHEN 'name' THEN CASE label WHEN 'Tên' THEN 'person' WHEN 'Chủ đề' THEN 'topic' WHEN 'Tên tài liệu' THEN 'paper' WHEN 'Chuyến đi' THEN 'trip' ELSE 'item' END
                    WHEN 'code' THEN CASE label WHEN 'Mã đơn, số hóa đơn' THEN 'order' WHEN 'Số, mã' THEN 'docno' WHEN 'Mã đặt chỗ' THEN 'booking' ELSE 'serial' END
                    WHEN 'date' THEN CASE label WHEN 'Ngày họp' THEN 'met' WHEN 'Ngày cấp' THEN 'issued' WHEN 'Ngày đi' THEN 'depart' ELSE 'bought' END
                    WHEN 'place' THEN CASE label WHEN 'Nơi mua' THEN 'shop' WHEN 'Địa điểm' THEN 'spot' ELSE 'address' END
                    WHEN 'phone' THEN CASE label WHEN 'Số bảo hành' THEN 'support' ELSE 'phone' END
                    ELSE `key` END, label, value, position, NULL, NULL, 0, 0, 1 FROM field""")
                db.execSQL("DROP TABLE field"); db.execSQL("ALTER TABLE field_new RENAME TO field")
                db.execSQL("CREATE INDEX index_field_attachmentId ON field (attachmentId)")
            }
        }

        /**
         * Bảng không đổi. Nháp sửa dở của bản trước chưa mang hồ sơ của bản gốc; chép sang để lúc lưu không làm ghi nhớ rời hồ sơ.
         * Hồ sơ đã chọn thêm trên nháp vẫn giữ. Bản sao lưu cũ khi khôi phục cũng đi qua bước này.
         */
        val M7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("INSERT OR IGNORE INTO dossier_note(dossierId, noteId, addedAt) SELECT l.dossierId, d.id, l.addedAt FROM dossier_note l JOIN note d ON d.parentId=l.noteId WHERE d.state='draft'")
        }

        /** Thêm chế độ lưu. Mọi ghi nhớ và nháp đang có đều là lưu lâu dài. */
        val M8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE note ADD COLUMN temp INTEGER NOT NULL DEFAULT 0")
        }

        // Cố ý KHÔNG dùng fallbackToDestructiveMigration: lỗi nâng cấp phải báo lỗi, không được xóa dữ liệu.
        fun open(c: Context, name: String? = "nhonhanh.db", valve: Valve? = null): Db {
            val b = if (name == null) Room.inMemoryDatabaseBuilder(c, Db::class.java) else Room.databaseBuilder(c, Db::class.java, name)
            return b.addMigrations(M1_2, M2_3, M3_4, M4_5, M5_6, M6_7, M7_8, M8_9).addCallback(object : Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    defaults.forEachIndexed { i, n -> db.execSQL("INSERT INTO collection(id,name,position,hidden) VALUES(?,?,?,0)", arrayOf<Any>("c$i", n, i)) }
                }
                /** Bảng nhìn vào kho từ của chỉ mục. Không chứa dữ liệu riêng, dựng lại lúc nào cũng được. */
                override fun onOpen(db: SupportSQLiteDatabase) { db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS note_words USING fts4aux(note_fts)") }
            }).apply { if (valve != null) { setQueryExecutor(valve); setTransactionExecutor(valve) } }.build().also { it.valve = valve }
        }
    }
}
