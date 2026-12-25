package org.bookduet.screen.stats

import dev.zacsweers.metro.Inject
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.bookduet.library.Undo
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
    val all: Flow<List<FinishedOn>> = stats.finished().map { books -> books.map { FinishedOn(it, on(it.finishedAt)) } }

    suspend fun move(work: Long, to: LocalDate): Undo = change(work) { before ->
        val time = Instant.ofEpochMilli(before.finishedAt ?: clock.millis()).atZone(clock.zone).toLocalTime()
        before.copy(finishedAt = to.atTime(time).atZone(clock.zone).toInstant().toEpochMilli())
    }

    /** The book is where the reader left it, not read to its end. */
    suspend fun forget(work: Long): Undo = change(work) { before ->
        val place = places.of(work).first().maxByOrNull { it.seenAt }
        before.copy(finishedAt = null, fraction = place?.fraction?.takeIf { it < 1 } ?: 0.0)
    }

    private suspend fun change(work: Long, how: suspend (Reading) -> Reading): Undo {
        val before = readings.of(work).first() ?: return Undo {}
        readings.put(how(before))
        return Undo { readings.put(before) }
    }

    private fun on(millis: Long) = Instant.ofEpochMilli(millis).atZone(clock.zone).toLocalDate()
}
