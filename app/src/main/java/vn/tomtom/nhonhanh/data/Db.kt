package vn.tomtom.nhonhanh.data

import android.content.Context
import androidx.room.*
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** state: draft (đang soạn) hoặc saved. draftTitle/draftBody giữ phần đang gõ, chỉ nhập vào bản chính khi bấm Lưu. */
@Entity(tableName = "note", indices = [Index("state", "deletedAt", "archived", "createdAt"), Index("collectionId")])
data class Note(
    @PrimaryKey val id: String,
    val title: String = "",
    val body: String = "",
    val url: String? = null,
    val source: String = "",
    val collectionId: String? = null,
    val state: String = "draft",
    val pinned: Boolean = false,
    val favorite: Boolean = false,
    val archived: Boolean = false,
    val isPrivate: Boolean = false,
    val eventAt: Long? = null,
    val deletedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val draftTitle: String? = null,
    val draftBody: String? = null,
)

/** machineText: chữ máy đọc. userText: bản người dùng sửa. Hai bản lưu riêng, máy đọc lại không ghi đè bản sửa. */
@Entity(
    tableName = "attachment",
    foreignKeys = [ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("noteId"), Index("sha256")],
)
data class Attachment(
    @PrimaryKey val id: String,
    val noteId: String,
    val position: Int,
    val name: String,
    val mime: String,
    val size: Long,
    val sha256: String,
    val machineText: String? = null,
    val userText: String? = null,
    val textState: String = "none",
    val createdAt: Long,
) {
    val isImage get() = mime.startsWith("image/")
    val isAudio get() = mime.startsWith("audio/")
    val isScreenshot get() = isImage && name.contains("screenshot", true)
    val text get() = userText ?: machineText ?: ""
}

@Entity(tableName = "tag", primaryKeys = ["noteId", "norm"],
    foreignKeys = [ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)])
data class Tag(val noteId: String, val norm: String, val name: String)

@Entity(tableName = "collection")
data class Collection(@PrimaryKey val id: String, val name: String, val position: Int, val hidden: Boolean = false)

@Fts4(notIndexed = ["noteId"])
@Entity(tableName = "note_fts")
data class NoteFts(val noteId: String, val title: String, val tags: String, val body: String, val files: String)

data class Full(
    @Embedded val note: Note,
    @Relation(parentColumn = "id", entityColumn = "noteId") val rawFiles: List<Attachment>,
    @Relation(parentColumn = "id", entityColumn = "noteId") val tags: List<Tag>,
) {
    val files get() = rawFiles.sortedBy { it.position }
    val name: String get() = note.title.ifBlank {
        note.body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }?.take(80)
            ?: files.firstOrNull()?.let { if (it.isImage) "Ảnh chưa đặt tên" else it.name }
            ?: note.url ?: "Chưa đặt tên"
    }
}

@Dao
interface NoteDao {
    @Transaction @Query("SELECT * FROM note WHERE state='saved' AND deletedAt IS NULL AND archived=0 ORDER BY createdAt DESC")
    fun active(): Flow<List<Full>>

    @Transaction @Query("SELECT * FROM note WHERE state='saved' AND deletedAt IS NULL AND archived=1 ORDER BY createdAt DESC")
    fun archived(): Flow<List<Full>>

    @Transaction @Query("SELECT * FROM note WHERE state='saved' AND deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun trash(): Flow<List<Full>>

    @Transaction @Query("SELECT * FROM note WHERE state='draft' ORDER BY updatedAt DESC")
    fun drafts(): Flow<List<Full>>

    @Transaction @Query("SELECT * FROM note WHERE id=:id") fun watch(id: String): Flow<Full?>
    @Transaction @Query("SELECT * FROM note WHERE id=:id") suspend fun get(id: String): Full?

    @Query("SELECT note_fts.noteId, note_fts.title, note_fts.tags, note_fts.body, note_fts.files FROM note_fts JOIN note ON note.id = note_fts.noteId WHERE note_fts MATCH :q AND note.state='saved' AND note.deletedAt IS NULL ORDER BY note.createdAt DESC LIMIT :limit")
    suspend fun match(q: String, limit: Int): List<NoteFts>

    @Transaction @Query("SELECT * FROM note WHERE id IN (:ids)") suspend fun byIds(ids: List<String>): List<Full>

    @Insert suspend fun insert(n: Note)
    @Update suspend fun update(n: Note)
    @Query("DELETE FROM note WHERE id=:id") suspend fun delete(id: String)
    @Query("UPDATE note SET draftTitle=:t, draftBody=:b, updatedAt=CASE WHEN state='draft' THEN :now ELSE updatedAt END WHERE id=:id")
    suspend fun typing(id: String, t: String?, b: String?, now: Long)

    @Insert suspend fun insert(a: Attachment)
    @Query("DELETE FROM attachment WHERE id=:id") suspend fun deleteFile(id: String)
    @Query("SELECT COALESCE(MAX(position)+1, 0) FROM attachment WHERE noteId=:id") suspend fun nextPos(id: String): Int
    @Query("SELECT COUNT(*) FROM attachment WHERE sha256=:sha") suspend fun refs(sha: String): Int
    @Query("SELECT DISTINCT sha256 FROM attachment") suspend fun allSha(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(t: Tag)
    @Query("DELETE FROM tag WHERE noteId=:id") suspend fun clearTags(id: String)

    @Query("SELECT * FROM collection ORDER BY position, name") fun collections(): Flow<List<Collection>>
    @Insert suspend fun insert(c: Collection)
    @Update suspend fun update(c: Collection)
    @Query("DELETE FROM collection WHERE id=:id") suspend fun deleteCollection(id: String)
    @Query("UPDATE note SET collectionId=:to WHERE collectionId=:from") suspend fun moveCollection(from: String, to: String?)

    @Insert suspend fun insert(f: NoteFts)
    @Query("DELETE FROM note_fts WHERE noteId=:id") suspend fun clearIndex(id: String)
}

@Database(entities = [Note::class, Attachment::class, Tag::class, Collection::class, NoteFts::class], version = 1, exportSchema = true)
abstract class Db : RoomDatabase() {
    abstract fun dao(): NoteDao

    companion object {
        val defaults = listOf("Công việc", "Cá nhân", "Gia đình", "Mua sắm", "Du lịch", "Ý tưởng", "Tài liệu", "Khác")

        // Cố ý KHÔNG dùng fallbackToDestructiveMigration: lỗi nâng cấp phải báo lỗi, không được xóa dữ liệu.
        fun open(c: Context, name: String? = "nhonhanh.db"): Db {
            val b = if (name == null) Room.inMemoryDatabaseBuilder(c, Db::class.java) else Room.databaseBuilder(c, Db::class.java, name)
            return b.addCallback(object : Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    defaults.forEachIndexed { i, n ->
                        db.execSQL("INSERT INTO collection(id,name,position,hidden) VALUES(?,?,?,0)", arrayOf<Any>("c$i", n, i))
                    }
                }
            }).build()
        }
    }
}
