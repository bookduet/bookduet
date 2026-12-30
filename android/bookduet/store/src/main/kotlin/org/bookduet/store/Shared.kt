package org.bookduet.store

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * What the phone and our own server last agreed on: the reader's histories, taste, stars and Home. What only one of
 * them says otherwise was changed there.
 */
@Entity(tableName = "shared", primaryKeys = ["server", "what"])
data class Shared(
    /** What the server calls this reader: another one there is another beginning. */
    val server: String,
    val what: String,
    val value: String
)

/** What the reader thinks of a book: their own, or one that waits for it. */
data class OpinionRow(
    val work: Long,
    val title: String,
    val author: String,
    val isbn: String?,
    val language: String?,
    val stars: Int?,
    val notMyTaste: Boolean
)

data class NameRow(val id: Long, val same: String)

@Dao
interface SharedRows {
    @Query("SELECT value FROM shared WHERE server = :server AND what = :what")
    suspend fun of(server: String, what: String): String?

    @Upsert
    suspend fun put(shared: Shared)

    @Query(
        "SELECT work, title, author, isbn, language, stars, notMyTaste FROM readings JOIN works ON works.id = work " +
            "WHERE stars IS NOT NULL OR notMyTaste ORDER BY work"
    )
    fun opinions(): Flow<List<OpinionRow>>

    /** The books of these names, as [Work.same] has them. The reader's own first. */
    @Query("SELECT id, same FROM works WHERE same IN (:names) ORDER BY gone, id")
    suspend fun named(names: List<String>): List<NameRow>

    /** Another text when a book has come or gone. */
    @Query("SELECT count(*) || ' ' || coalesce(max(id), 0) FROM works")
    suspend fun works(): String

    /** Another text when a book of any history has changed in what is shared. */
    @Query(
        "SELECT count(*) || ' ' || coalesce(sum(counts), 0) || ' ' || coalesce(sum(finished), 0) || ' ' || " +
            "total(stars) || ' ' || total(finishedAt) || ' ' || count(`key`) || ' ' || max(id) FROM past"
    )
    fun histories(): Flow<String?>
}
