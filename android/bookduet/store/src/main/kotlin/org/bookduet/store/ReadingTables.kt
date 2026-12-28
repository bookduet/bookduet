package org.bookduet.store

import androidx.room.DatabaseView
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.util.TimeZone

/** How far the reader is with a work, and what they think of it. A work without a row was never opened. */
@Entity(
    tableName = "readings",
    foreignKeys = [ForeignKey(Work::class, ["id"], ["work"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("openedAt"), Index("finishedAt")]
)
data class Reading(
    @PrimaryKey val work: Long,
    /** From 0 to 1, over text and audio alike. */
    val fraction: Double = 0.0,
    val startedAt: Long? = null,
    val openedAt: Long? = null,
    val finishedAt: Long? = null,
    /** From 1 to 5. */
    val stars: Int? = null,
    val narratorStars: Int? = null,
    val notMyTaste: Boolean = false,
    /** This book's own choice of two pages when unfolded. Null follows the general one. */
    val twoPages: Boolean? = null,
    /** As in [Sitting.utcOffset], for [finishedAt]. */
    val finishedOffset: Int = finishedAt?.let(TimeZone.getDefault()::getOffset) ?: 0,
    /**
     * When the reader said that the book is finished, or isn't any more, until the servers know it. Null too for what
     * a history told: that is no news for them.
     */
    val finishSaidAt: Long? = null
) {
    /** The reader's day it was finished on, wherever they are now. */
    val finishedOn: LocalDate? get() = finishedAt?.let { dayOf(it, finishedOffset) }
}

/** The day it was at [millis] on a clock that was [utcOffset] ahead. */
fun dayOf(millis: Long, utcOffset: Int): LocalDate = LocalDate.ofEpochDay(Math.floorDiv(millis + utcOffset, DayMillis))

private const val DayMillis = 86_400_000L

/**
 * The works the reader has finished, each once, and when: on this phone, or in a history they brought, whose apps often
 * don't say on which day.
 */
@DatabaseView(viewName = "finished", value = FinishedSql)
data class Finished(val work: Long, val at: Long)

internal const val FinishedSql = "SELECT work, max(at) AS at FROM (" +
    "SELECT work, finishedAt AS at FROM readings WHERE finishedAt IS NOT NULL UNION ALL " +
    "SELECT coalesce(past.gaveTo, past.work), coalesce(past.finishedAt, past.startedAt, 0) FROM past JOIN imports " +
    "ON imports.id = past.import WHERE imports.done AND past.finished " +
    "AND (past.gaveTo IS NOT NULL OR past.work IS NOT NULL AND past.`match` != 'Unsure')) GROUP BY work"

/** Text and audio have places of their own: a voice and an eye move at different steps. */
enum class PlaceKind { Text, Audio }

/** Where one device is in a work. */
@Entity(
    tableName = "places",
    primaryKeys = ["work", "device", "kind"],
    foreignKeys = [ForeignKey(Work::class, ["id"], ["work"], onDelete = ForeignKey.CASCADE)]
)
data class Place(
    val work: Long,
    /** [ThisDevice], or what the server calls the other one. */
    val device: String,
    val kind: PlaceKind,
    val fraction: Double,
    /**
     * Where exactly: a CFI in a text, milliseconds from the start in an audiobook. Empty when only [fraction] is known,
     * as where a narrator has left the text.
     */
    val at: String,
    val page: Int? = null,
    val chapter: String? = null,
    val deviceName: String? = null,
    val seenAt: Long,
    /** Whether the servers know it. */
    val sent: Boolean = false,
    /** The copy whose text [at] is a place in, as far as the phone knows. In another copy only [fraction] holds. */
    val copy: Long? = null,
    /** Of another device: whether the reader has said if they want to go on there, or has been further here. */
    val answered: Boolean = false
) {
    companion object {
        const val ThisDevice = "this"
    }
}

enum class MarkKind { Highlight, Bookmark }

/** A highlight, with or without a note, or a bookmark. */
@Entity(
    tableName = "marks",
    foreignKeys = [ForeignKey(Work::class, ["id"], ["work"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("work", "fraction"), Index("madeAt")]
)
data class Mark(
    /** Made here, the same on every device. */
    @PrimaryKey val id: String,
    val work: Long,
    val kind: MarkKind,
    val inAudio: Boolean = false,
    /** As in [Place.at]. */
    val at: String,
    val fraction: Double,
    val text: String? = null,
    val note: String? = null,
    /** Which of the four colours, from 0. */
    val colour: Int = 0,
    val chapter: String? = null,
    val page: Int? = null,
    val madeAt: Long,
    val changedAt: Long = madeAt,
    /** Kept until the servers know it is gone. */
    val deleted: Boolean = false,
    val sent: Boolean = false,
    /** As in [Place.copy]. */
    val copy: Long? = null
)

/** A stretch of reading or listening without a longer pause. */
@Entity(
    tableName = "sittings",
    foreignKeys = [ForeignKey(Work::class, ["id"], ["work"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("startedAt"), Index("work", "startedAt")]
)
data class Sitting(
    @PrimaryKey val id: String,
    val work: Long,
    val kind: PlaceKind,
    val startedAt: Long,
    val endedAt: Long,
    /** Time read or heard, without the pauses. */
    val millis: Long,
    val pages: Int = 0,
    val sent: Boolean = false,
    /**
     * How far the phone's clock was ahead of UTC then, in milliseconds. It says which day it was for the reader, also
     * after they have travelled on.
     */
    val utcOffset: Int = TimeZone.getDefault().getOffset(startedAt)
)
