package org.bookduet.store

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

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
)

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
