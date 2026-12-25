package org.bookduet.store

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * What the phone and one server last agreed on, for one place, mark or sitting. It says what is still to be sent to
 * that server, and what there is only the phone's own word come back.
 */
@Entity(
    tableName = "exchanged",
    primaryKeys = ["server", "what"],
    foreignKeys = [ForeignKey(Work::class, ["id"], ["work"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("work")]
)
data class Exchanged(
    /** The source, whose account it shows, and its name for the book: another account or name is another book there. */
    val server: String,
    /** The id of a [Mark] or a [Sitting], or for a [Place] its work and kind. */
    val what: String,
    val work: Long,
    /** What it was here, in short. */
    val here: String,
    /** What it was there. Null as long as the server hasn't shown it. */
    val there: String? = null,
    /** What the server calls it. */
    val id: String? = null
) {
    companion object {
        /** What follows the source in [server] when our own server is meant, which is reached through it. */
        const val Ours = "/ours"
    }
}

/** What the exchange with the servers asks of the places, marks and sittings. */
@Dao
@Suppress("TooManyFunctions") // A few for each of the three.
abstract class Exchanges {
    /** The works with something no server may know of yet, the last one opened first. */
    @Query(
        "SELECT id FROM works WHERE id IN (SELECT work FROM places WHERE sent = 0) " +
            "OR id IN (SELECT work FROM marks WHERE sent = 0) OR id IN (SELECT work FROM sittings WHERE sent = 0) " +
            "ORDER BY openedAt DESC"
    )
    abstract suspend fun waiting(): List<Long>

    @Query("SELECT * FROM exchanged WHERE server = :server AND work = :work")
    abstract suspend fun with(server: String, work: Long): List<Exchanged>

    @Upsert
    abstract suspend fun put(exchanged: Exchanged)

    @Query("DELETE FROM exchanged WHERE what = :what")
    abstract suspend fun forget(what: String)

    // ---- Whether it is finished

    @Query("SELECT * FROM readings WHERE work = :work")
    abstract suspend fun reading(work: Long): Reading?

    @Upsert
    protected abstract suspend fun put(reading: Reading)

    /** As the others: what the reader has said meanwhile stays. */
    @Transaction
    open suspend fun replace(old: Reading?, new: Reading): Boolean {
        val same = reading(new.work) == old
        if (same) put(new)
        return same
    }

    /** How many books the reader has finished or opened again without a server's knowing. */
    @Query("SELECT count(*) FROM readings WHERE finishSaidAt IS NOT NULL")
    abstract fun finishesSaid(): Flow<Int>

    /** Which books these are. */
    @Query("SELECT work FROM readings WHERE finishSaidAt IS NOT NULL")
    abstract suspend fun allFinishesSaid(): List<Long>

    /** The same, but only books of [sources]: a whole library can be ticked at once, and no server knows a folder. */
    @Query(
        "SELECT work FROM readings WHERE finishSaidAt IS NOT NULL " +
            "AND work IN (SELECT work FROM copies WHERE source IN (:sources))"
    )
    abstract suspend fun finishesSaid(sources: List<String>): List<Long>

    /** The servers know what the reader said about [work] at [said]. */
    @Query("UPDATE readings SET finishSaidAt = NULL WHERE work = :work AND finishSaidAt = :said")
    abstract suspend fun finishTold(work: Long, said: Long)

    // ---- Places

    @Query("SELECT * FROM places WHERE work = :work")
    abstract suspend fun places(work: Long): List<Place>

    @Query("DELETE FROM places WHERE work = :work AND device = :device AND kind = :kind")
    abstract suspend fun forget(work: Long, device: String, kind: PlaceKind)

    @Upsert
    protected abstract suspend fun put(place: Place)

    /** Puts [new] in the place of [old], unless the reader has moved on since [old] was read. */
    @Transaction
    open suspend fun replace(old: Place?, new: Place): Boolean {
        val same = places(new.work).find { it.device == new.device && it.kind == new.kind } == old
        if (same) put(new)
        return same
    }

    // ---- Marks

    /** With the deleted ones. */
    @Query("SELECT * FROM marks WHERE work = :work")
    abstract suspend fun marks(work: Long): List<Mark>

    @Query("SELECT * FROM marks WHERE id = :id")
    protected abstract suspend fun mark(id: String): Mark?

    @Upsert
    protected abstract suspend fun put(mark: Mark)

    /** As the other: what the reader has written meanwhile stays. */
    @Transaction
    open suspend fun replace(old: Mark?, new: Mark): Boolean {
        val same = mark(new.id) == old
        if (same) put(new)
        return same
    }

    // ---- Sittings

    @Query("SELECT * FROM sittings WHERE work = :work AND sent = 0")
    abstract suspend fun sittings(work: Long): List<Sitting>

    @Query("UPDATE sittings SET sent = 1 WHERE id = :id AND endedAt = :endedAt")
    abstract suspend fun sent(id: String, endedAt: Long)
}
