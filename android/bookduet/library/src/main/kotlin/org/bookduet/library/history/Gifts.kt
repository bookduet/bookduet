package org.bookduet.library.history

import kotlin.math.roundToInt
import org.bookduet.store.Past
import org.bookduet.store.PastBooks
import org.bookduet.store.Reading

/**
 * What a history tells the reader's own books: when they were finished, and how many stars they got. Only where
 * nothing is there yet, and each row remembers what it gave, so that it can be taken back.
 */
internal class Gifts(private val books: PastBooks) {

    suspend fun give(import: Long) = books.giving(import).distinctBy { it.work }.chunked(AtOnce).forEach { some ->
        val readings = readingsOf(some)
        val given = some.mapNotNull { past -> past.givenTo(readings[past.work] ?: Reading(checkNotNull(past.work))) }
        books.give(given.map { it.first }, given.map { it.second })
    }

    private fun Past.givenTo(reading: Reading): Pair<Reading, Past>? {
        // A book that is being read here isn't finished because it was read once before.
        val finish = finishedAt != null && reading.finishedAt == null && reading.fraction == 0.0
        val rate = stars != null && reading.stars == null
        if (!finish && !rate) return null
        val finished = if (!finish) {
            reading
        } else {
            reading.copy(finishedAt = finishedAt, startedAt = reading.startedAt ?: startedAt, fraction = 1.0)
        }
        return finished.copy(stars = if (rate) wholeStars() else reading.stars) to
            copy(gaveFinish = finish, gaveStars = rate)
    }

    suspend fun takeBack(import: Long) = books.gave(import).chunked(AtOnce).forEach { some ->
        val readings = readingsOf(some)
        val left = some.mapNotNull { past -> readings[past.work]?.without(past) }
        val (empty, kept) = left.partition { it == Reading(it.work) }
        books.give(kept, some.map { it.copy(gaveFinish = false, gaveStars = false) })
        books.deleteReadings(empty.map { it.work })
    }

    /** What the reader changed since is theirs, and stays. */
    private fun Reading.without(past: Past): Reading {
        val unfinished = if (past.gaveFinish && finishedAt == past.finishedAt) {
            copy(
                finishedAt = null,
                startedAt = startedAt.takeIf { it != past.startedAt },
                fraction = if (openedAt == null) 0.0 else fraction
            )
        } else {
            this
        }
        return if (past.gaveStars && stars == past.wholeStars()) unfinished.copy(stars = null) else unfinished
    }

    private suspend fun readingsOf(some: List<Past>) =
        books.readings(some.mapNotNull { it.work }).associateBy { it.work }

    private fun Past.wholeStars() = stars?.roundToInt()?.coerceIn(1, Best)

    private companion object {
        const val AtOnce = 10_000
        const val Best = 5
    }
}
