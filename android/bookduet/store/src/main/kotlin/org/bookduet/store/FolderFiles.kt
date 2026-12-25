package org.bookduet.store

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

/** A file in one of the reader's folders and what was read in it, so that it is read again only when it changes. */
@Entity(
    tableName = "folder_files",
    primaryKeys = ["source", "key"],
    foreignKeys = [ForeignKey(Connected::class, ["id"], ["source"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("source", "book", "part")]
)
data class FolderFile(
    val source: String,
    /** The same whichever folder it was found through. */
    val key: String,
    val address: String,
    val name: String,
    val bytes: Long,
    val changedAt: Long,
    /** What it says of itself, as the source wrote it. */
    val info: String,
    /** Its picture, taken out of it. */
    val cover: String? = null,
    val refused: Refused.Why? = null,
    /** The key of the audiobook it is a part of. */
    val book: String? = null,
    val part: Int = 0
)

@Dao
abstract class FolderFiles {
    /** Keeps nothing for a source that was removed meanwhile. */
    @Transaction
    open suspend fun put(files: List<FolderFile>) =
        files.groupBy { it.source }.forEach { (source, all) -> if (isThere(source)) upsert(all) }


    @Query("SELECT * FROM folder_files WHERE source = :source AND `key` IN (:keys)")
    abstract suspend fun of(source: String, keys: List<String>): List<FolderFile>

    @Query("SELECT * FROM folder_files WHERE source = :source AND book = :book ORDER BY part")
    abstract suspend fun partsOf(source: String, book: String): List<FolderFile>

    @Query("SELECT * FROM folder_files WHERE source = :source AND refused IS NOT NULL")
    abstract suspend fun refused(source: String): List<FolderFile>

    @Query("SELECT `key` FROM folder_files WHERE source = :source")
    abstract suspend fun keys(source: String): List<String>

    /** Which of these pictures were taken out of a file that is still there. */
    @Query("SELECT cover FROM folder_files WHERE cover IN (:covers)")
    abstract suspend fun coversOf(covers: List<String>): List<String>

    @Upsert
    protected abstract suspend fun upsert(files: List<FolderFile>)

    @Query("DELETE FROM folder_files WHERE source = :source AND `key` IN (:keys)")
    abstract suspend fun forget(source: String, keys: List<String>)

    @Query("SELECT EXISTS (SELECT 1 FROM connected WHERE id = :source)")
    protected abstract suspend fun isThere(source: String): Boolean
}
