package org.bookduet.store

import androidx.room.Dao
import androidx.room.Query

data class SeriesOf(val series: String, val author: String)

/** What to look for news about. Each question has a [limit][series], so that a night's asking stays small. */
@Dao
abstract class NewsRows {

    /** The series the reader is in or has read from, the latest first. */
    @Query(
        "SELECT series, works.author FROM works JOIN readings ON readings.work = works.id " +
            "WHERE series IS NOT NULL AND fraction > 0 AND notMyTaste = 0 " +
            "GROUP BY series, works.author ORDER BY max(readings.openedAt) DESC LIMIT :limit"
    )
    abstract suspend fun series(limit: Int): List<SeriesOf>

    /** Books the reader is reading or wants to read and can't listen to, the latest first. */
    @Query(
        "SELECT works.* FROM works LEFT JOIN readings ON readings.work = works.id WHERE gone = 0 " +
            "AND finishedAt IS NULL AND coalesce(notMyTaste, 0) = 0 " +
            "AND (fraction > 0 OR works.id IN (SELECT work FROM listed)) " +
            "AND works.id NOT IN (SELECT work FROM copies WHERE format IN (:audio)) " +
            "ORDER BY works.openedAt DESC LIMIT :limit"
    )
    abstract suspend fun withoutAudio(limit: Int, audio: Set<String> = AudioFormats): List<Work>

    /** Those of [works] that can be listened to now. */
    @Query(
        "SELECT * FROM works WHERE id IN (:works) " +
            "AND id IN (SELECT work FROM copies WHERE format IN (:audio))"
    )
    abstract suspend fun withAudio(works: List<Long>, audio: Set<String> = AudioFormats): List<Work>

    suspend fun has(title: String, author: String): Boolean =
        samenessOf(title, author)?.let { countOf(it) > 0 } ?: false

    @Query("SELECT count(*) FROM works WHERE same = :same AND gone = 0")
    protected abstract suspend fun countOf(same: String): Int

    @Query(
        "SELECT works.* FROM works JOIN copies ON copies.work = works.id WHERE copies.id = :copy AND saved IS NOT NULL"
    )
    abstract suspend fun savedAs(copy: Long): Work?
}
