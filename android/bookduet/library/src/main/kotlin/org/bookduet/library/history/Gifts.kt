package org.bookduet.library.history

import java.time.Clock
import kotlin.math.roundToInt
import org.bookduet.library.offsetAt
import org.bookduet.store.Match
import org.bookduet.store.Past
import org.bookduet.store.PastBooks
import org.bookduet.store.PastGift
import org.bookduet.store.Reading

/**
 * What a history tells the reader's own books: when they were finished, and how many stars they got. Only where
 * nothing is there yet, and each row remembers what it gave, so that it can be taken back.
 *
 * What was given once isn't given again: when it is no longer there, the reader cleared it.
 */
internal class Gifts(private val books: PastBooks, private val clock: Clock) {

    /** The works where a gift was taken back, so that another history may give the same. */
    class Free(val finish: Set<Long>, val stars: Set<Long>)

    /** A reading, and what a [Past] of its book has given to it. */
    private class Gift(val reading: Reading, val past: Past) {
        fun kept() = past.run { PastGift(id, gaveStart, gaveFinish, gaveStars) }
    }

    /** Takes back what no longer counts, and gives what does, as [import] has it now. */
    suspend fun renew(import: Long) {
        val _ = takeBack(books.gave(import).filterNot { it.counts && it.match == Match.Found })
        give(import)
    }

    /** With [free], only where something was taken back just now. */
    suspend fun give(import: Long, free: Free? = null) {
        val giving = books.giving(import).filter { free == null || it.work in free.finish || it.work in free.stars }
        giving.distinctBy { it.work }.chunked(AtOnce).forEach { some ->
            val works = some.mapNotNull { it.work }
            val readings = readingsOf(works)
            val givers = books.givers(works).groupBy { it.work }
            val given = some.mapNotNull { past ->
                val work = checkNotNull(past.work)
                val others = givers[work].orEmpty().filter { it.id != past.id }
                val before = Gift(readings[work] ?: Reading(work), past)
                val dated = if (free == null || work in free.finish) before.dated(others) else before
                val after = if (free == null || work in free.stars) dated.rated(others) else dated
                after.takeIf { it !== before }
            }
            books.give(given.map { it.reading }, given.map { it.kept() })
        }
    }

    private fun Gift.dated(others: List<Past>): Gift {
        val day = past.finishedAt ?: return this
        val new = when (val gave = past.gaveFinish) {
            // A book that is being read here isn't finished because it was read once before.
            null -> reading.finishedAt == null && reading.fraction == 0.0 && others.all { it.gaveFinish == null }
            else -> gave != day && reading.finishedAt == gave
        }
        if (!new) return this
        val start = if (reading.startedAt == past.gaveStart) past.startedAt else null
        return Gift(
            reading.copy(
                finishedAt = day,
                finishedOffset = clock.offsetAt(day),
                startedAt = start ?: reading.startedAt,
                fraction = 1.0
            ),
            past.copy(gaveFinish = day, gaveStart = start ?: past.gaveStart)
        )
    }

    private fun Gift.rated(others: List<Past>): Gift {
        val stars = past.stars?.roundToInt()?.coerceIn(1, Best) ?: return this
        val new = when (val gave = past.gaveStars) {
            null -> reading.stars == null && others.all { it.gaveStars == null }
            else -> gave != stars && reading.stars == gave
        }
        return if (new) Gift(reading.copy(stars = stars), past.copy(gaveStars = stars)) else this
    }

    suspend fun takeBack(import: Long): Free = takeBack(books.gave(import))

    private suspend fun takeBack(gave: List<Past>): Free {
        val finish = mutableSetOf<Long>()
        val stars = mutableSetOf<Long>()
        gave.chunked(AtOnce).forEach { some ->
            val readings = readingsOf(some.mapNotNull { it.work })
            val left = some.mapNotNull { past ->
                readings[past.work]?.let { before ->
                    before.without(past).also {
                        if (it.finishedAt != before.finishedAt) finish += it.work
                        if (it.stars != before.stars) stars += it.work
                    }
                }
            }
            books.give(left, some.map { PastGift(it.id, null, null, null) })
        }
        return Free(finish, stars)
    }

    /** What the reader changed since is theirs, and stays. */
    private fun Reading.without(past: Past): Reading {
        val finished = past.gaveFinish != null && finishedAt == past.gaveFinish
        return copy(
            finishedAt = finishedAt.takeIf { !finished },
            finishedOffset = if (finished) 0 else finishedOffset,
            startedAt = startedAt.takeIf { it != past.gaveStart },
            fraction = if (finished && openedAt == null) 0.0 else fraction,
            stars = stars.takeIf { it != past.gaveStars }
        )
    }

    private suspend fun readingsOf(works: List<Long>) = books.readings(works).associateBy { it.work }

    private companion object {
        const val AtOnce = 10_000
        const val Best = 5
    }
}
