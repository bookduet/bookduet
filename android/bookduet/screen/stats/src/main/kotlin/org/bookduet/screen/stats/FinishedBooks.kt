package org.bookduet.screen.stats

import dev.zacsweers.metro.Inject
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.bookduet.library.Undo
import org.bookduet.library.offsetAt
import org.bookduet.library.openedAgain
import org.bookduet.library.saidSince
import org.bookduet.store.FinishedBook
import org.bookduet.store.Places
import org.bookduet.store.Reading
import org.bookduet.store.Readings
import org.bookduet.store.Stats

/** A finished book with the reader's day it was finished on. */
data class FinishedOn(val book: FinishedBook, val on: LocalDate)

/** The books the reader has finished, and what they change about when that was. */
@Inject
class FinishedBooks(
    stats: Stats,
    private val readings: Readings,
    private val places: Places,
    private val clock: Clock
) {
    val all: Flow<List<FinishedOn>> = stats.finished().map { books -> books.map { FinishedOn(it, it.finishedOn) } }

    suspend fun move(work: Long, to: LocalDate): Undo = change(work) { before ->
        val time = Instant.ofEpochMilli(before.finishedAt ?: clock.millis()).atZone(clock.zone).toLocalTime()
        val at = to.atTime(time).atZone(clock.zone).toInstant().toEpochMilli()
        before.copy(finishedAt = at, finishedOffset = clock.offsetAt(at))
    }

    /** The book is where the reader left it, not read to its end. */
    suspend fun forget(work: Long): Undo = change(work) { before ->
        val place = places.of(work).first().maxByOrNull { it.seenAt }
        before.openedAgain(place?.fraction)
    }

    private suspend fun change(work: Long, how: suspend (Reading) -> Reading): Undo {
        val before = readings.of(work).first() ?: return Undo {}
        val after = how(before).saidSince(before, clock.millis())
        readings.put(after)
        return Undo { readings.put(before.saidSince(after, clock.millis())) }
    }
}
