package org.bookduet.store

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface Readings {
    @Query("SELECT * FROM readings WHERE work = :work")
    fun of(work: Long): Flow<Reading?>

    @Query("SELECT * FROM readings WHERE finishedAt IS NOT NULL ORDER BY finishedAt DESC")
    fun finished(): Flow<List<Reading>>

    @Upsert
    suspend fun put(reading: Reading)

    @Query("SELECT count(*) FROM readings JOIN works ON works.id = work WHERE notMyTaste = 1 AND gone = 0")
    fun notMyTaste(): Flow<Int>

    @Query("SELECT * FROM readings WHERE work IN (:works)")
    suspend fun ofSome(works: List<Long>): List<Reading>

    /** At once, so that a list of the books changes once. */
    @Upsert
    suspend fun putAll(readings: List<Reading>)

    @Query("DELETE FROM readings WHERE work IN (:works)")
    suspend fun delete(works: List<Long>)
}

@Dao
interface Places {
    @Query("SELECT * FROM places WHERE work = :work ORDER BY device != '${Place.ThisDevice}', seenAt DESC")
    fun of(work: Long): Flow<List<Place>>

    /** Where the reader was last in each of [works] on this phone, on the page or with a voice. */
    @Query(
        "SELECT * FROM places AS here WHERE device = '${Place.ThisDevice}' AND work IN (:works) AND seenAt = " +
            "(SELECT max(seenAt) FROM places WHERE work = here.work AND device = '${Place.ThisDevice}')"
    )
    suspend fun lastHere(works: List<Long>): List<Place>

    @Upsert
    suspend fun put(place: Place)

    /** The reader needn't be asked again about where the other devices are now. */
    @Query("UPDATE places SET answered = 1 WHERE work = :work AND device != '${Place.ThisDevice}' AND answered = 0")
    suspend fun answered(work: Long)
}

@Dao
interface Marks {
    @Query("SELECT * FROM marks WHERE work = :work AND deleted = 0 ORDER BY inAudio, fraction")
    fun of(work: Long): Flow<List<Mark>>

    @Query("SELECT * FROM marks WHERE deleted = 0 ORDER BY madeAt DESC")
    fun all(): Flow<List<Mark>>

    @Upsert
    suspend fun put(mark: Mark)
}

@Dao
interface Sittings {
    @Query("SELECT * FROM sittings WHERE startedAt >= :from AND startedAt < :to ORDER BY startedAt")
    fun between(from: Long, to: Long): Flow<List<Sitting>>

    @Query("SELECT * FROM sittings WHERE work = :work ORDER BY startedAt")
    fun of(work: Long): Flow<List<Sitting>>

    @Upsert
    suspend fun put(sitting: Sitting)

    @Query("DELETE FROM sittings")
    suspend fun clearHere()

    @Query("DELETE FROM past_sittings")
    suspend fun clearHistories()

    /** All of it, also what the histories would give again. */
    @Transaction
    suspend fun clear() {
        clearHere()
        clearHistories()
    }
}
