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
) {
    companion object {
        private const val Copied = "copied "

        /** The [Shared.what] of what a copy of another phone's says: works and imports have other numbers there. */
        fun copied(what: String) = Copied + what.removePrefix(Copied)
    }
}

/** What the reader thinks of a book: their own, or one that waits for it. */
data class OpinionRow(
    val work: Long,
    val title: String,
    val author: String,
    val isbn: String?,
    val language: String?,
    val stars: Int?,
    val notMyTaste: Boolean,
    /** Its stars are those that a history gave it: the reader didn't say so on this phone. */
    val isGiven: Boolean
)

data class NameRow(val id: Long, val same: String)

@Dao
interface SharedRows {
    @Query("SELECT value FROM shared WHERE server = :server AND what = :what")
    suspend fun of(server: String, what: String): String?

    @Upsert
    suspend fun put(shared: Shared)

    @Query(
        "SELECT work, title, author, isbn, language, stars, notMyTaste, " +
            "EXISTS (SELECT 1 FROM past WHERE gaveTo = readings.work AND gaveStars = readings.stars) AS isGiven " +
            "FROM readings JOIN works ON works.id = work WHERE stars IS NOT NULL OR notMyTaste ORDER BY work"
    )
    fun opinions(): Flow<List<OpinionRow>>

    @Query("SELECT id FROM works WHERE id IN (:works)")
    suspend fun existing(works: List<Long>): List<Long>

    /** Those that a history gave stars, also when the reader has cleared them since. */
    @Query("SELECT DISTINCT gaveTo FROM past WHERE gaveTo IS NOT NULL AND gaveStars IS NOT NULL")
    suspend fun given(): List<Long>

    @Query("DELETE FROM shared WHERE server = :server AND what = :what")
    suspend fun forget(server: String, what: String)

    /** The books of these names, as [Work.same] has them. The reader's own first. */
    @Query("SELECT id, same FROM works WHERE same IN (:names) ORDER BY gone, id")
    suspend fun named(names: List<String>): List<NameRow>

    /** Another text when a book has come or gone. */
    @Query("SELECT count(*) || ' ' || coalesce(max(id), 0) FROM works")
    suspend fun works(): String

    /** Another text when a book of any history has changed in what is shared. What our server calls it isn't news. */
    @Query(
        "SELECT count(*) || ' ' || coalesce(sum(counts), 0) || ' ' || coalesce(sum(finished), 0) || ' ' || " +
            "total(stars) || ' ' || total(finishedAt) || ' ' || max(id) FROM past"
    )
    fun histories(): Flow<String?>
}
