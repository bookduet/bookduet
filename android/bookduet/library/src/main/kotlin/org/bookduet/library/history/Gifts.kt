package org.bookduet.library.history

import java.time.Clock
import kotlin.math.roundToInt
import org.bookduet.library.offsetAt
import org.bookduet.store.Copying
import org.bookduet.store.Past
import org.bookduet.store.PastBooks
import org.bookduet.store.PastGift
import org.bookduet.store.Reading

/**
 * What a history tells: when books were read and finished, and how many stars they got. A book the reader doesn't have
 * gets a work that waits, as in [Copying.worksOf], so that it is in the statistics like any other. Only where nothing
 * is there yet, and each row remembers what it gave, so that it can be taken back.
 *
 * What was given once isn't given again: when it is no longer there, the reader cleared it.
 */
internal class Gifts(private val books: PastBooks, works: Copying, private val clock: Clock) {
    private val works = WorksOfPast(books, works)

    /** The works where a gift was taken back, so that another history may give the same. */
    class Free(val finish: Set<Long>, val stars: Set<Long>)

    /** A reading, and what a [Past] of its book has given to it. */
    private class Gift(val reading: Reading, val past: Past) {
        fun kept() = past.run { PastGift(id, gaveTo, gaveStart, gaveFinish, gaveStars, tookFinish) }
    }

    /**
     * Takes back what no longer counts, and gives what does, as [import] has it now. With [free], only where something
     * was taken back just now.
     */
    suspend fun renew(import: Long, free: Free? = null) {
        val giving = books.giving(import)
        val to = giving.zip(works.of(giving, clock.millis())) { past, work -> past.id to work }.toMap()
        val before = books.gave(import)
        val old = before.filter { it.gaveTo != to[it.id] || it.hasLost() }
        val cleared = clearedOf(old)
        val _ = takeBack(old)
        books.moveReadings(old.mapNotNull { past -> to[past.id]?.let { checkNotNull(past.gaveTo) to it } }.distinct())
        val kept = (before - old.toSet()).map { it.id }.toSet()
        books.give(
            emptyList(),
            giving.filter { it.id !in kept }.map { (cleared[it.id] ?: PastGift(it.id, null)).copy(gaveTo = to[it.id]) }
        )
        books.describeWaiting(import)
        give(import, free)
        books.giveSittings(import)
        tidy(before)
    }

    /** What [old] gave and the reader cleared or changed since. It stays noted as given, so it isn't given again. */
    private suspend fun clearedOf(old: List<Past>): Map<Long, PastGift> = old.chunked(AtOnce).flatMap { some ->
        val readings = readingsOf(some.mapNotNull { it.gaveTo })
        some.map { past ->
            val there = readings[past.gaveTo]
            PastGift(
                past.id,
                gaveTo = null,
                gaveFinish = past.gaveFinish?.takeIf { past.finishedAt != null && it != there?.finishedAt },
                gaveStars = past.gaveStars?.takeIf { past.stars != null && it != there?.stars }
            )
        }
    }.associateBy { it.id }

    /** Deletes the works nobody needs once [gave] no longer give to them. */
    suspend fun tidy(gave: List<Past>) =
        gave.mapNotNull { it.gaveTo }.chunked(AtOnce).forEach { books.deleteUnused(it) }

    private suspend fun give(import: Long, free: Free?) {
        val giving = books.giving(import)
            .filter { it.gaveTo != null && (free == null || it.gaveTo in free.finish || it.gaveTo in free.stars) }
        giving.distinctBy { it.gaveTo }.chunked(AtOnce).forEach { some ->
            val works = some.mapNotNull { it.gaveTo }
            val readings = readingsOf(works)
            val givers = books.givers(works).groupBy { it.gaveTo }
            val ticked = books.onlyTicked(works).toSet()
            val given = some.mapNotNull { past ->
                val work = checkNotNull(past.gaveTo)
                val others = givers[work].orEmpty().filter { it.id != past.id }
                val before = Gift(readings[work] ?: Reading(work), past)
                val dated = if (free == null || work in free.finish) before.dated(others, work in ticked) else before
                val after = if (free == null || work in free.stars) dated.rated(others) else dated
                after.takeIf { it !== before }
            }
            books.give(given.map { it.reading }, given.map { it.kept() })
        }
    }

    private fun Gift.dated(others: List<Past>, onlyTicked: Boolean): Gift {
        val day = past.finishedAt ?: return this
        val said = reading.finishedAt
        val took = past.gaveFinish == null && onlyTicked && said != null && said > day
        // A book that is being read here isn't finished because it was read once before.
        val isOpen = took || said == null && reading.fraction == 0.0
        if (!isNew(day, past.gaveFinish, said, isOpen && others.all { it.gaveFinish == null })) return this
        val start = if (reading.startedAt == past.gaveStart) past.startedAt else null
        return Gift(
            reading.copy(
                finishedAt = day,
                finishedOffset = clock.offsetAt(day),
                startedAt = start ?: reading.startedAt,
                fraction = 1.0
            ),
            past.copy(
                gaveFinish = day,
                gaveStart = start ?: past.gaveStart,
                tookFinish = if (took) said else past.tookFinish
            )
        )
    }

    private fun Gift.rated(others: List<Past>): Gift {
        val stars = past.stars?.roundToInt()?.coerceIn(1, Best) ?: return this
        val isOpen = reading.stars == null && others.all { it.gaveStars == null }
        if (!isNew(stars, past.gaveStars, reading.stars, isOpen)) return this
        return Gift(reading.copy(stars = stars), past.copy(gaveStars = stars))
    }

    /** All it gave. */
    suspend fun takeBack(import: Long): Free {
        books.takeSittings(import)
        return takeBack(books.gave(import))
    }

    /** What [gave] have given. */
    suspend fun takeBack(gave: List<Past>): Free {
        val finish = mutableSetOf<Long>()
        val stars = mutableSetOf<Long>()
        gave.chunked(AtOnce).forEach { some ->
            val readings = readingsOf(some.mapNotNull { it.gaveTo })
            val left = some.mapNotNull { past ->
                readings[past.gaveTo]?.let { before ->
                    before.without(past).also {
                        if (it.finishedAt != before.finishedAt) finish += it.work
                        if (it.stars != before.stars) stars += it.work
                    }
                }
            }
            books.give(left, some.map { PastGift(it.id, gaveTo = null) })
        }
        return Free(finish, stars)
    }

    /** What the reader changed since is theirs, and stays. */
    private fun Reading.without(past: Past): Reading {
        val finished = past.gaveFinish != null && finishedAt == past.gaveFinish
        val said = past.tookFinish
        return copy(
            finishedAt = if (finished) said else finishedAt,
            finishedOffset = if (finished) said?.let(clock::offsetAt) ?: 0 else finishedOffset,
            startedAt = startedAt.takeIf { it != past.gaveStart },
            fraction = if (finished && said == null && openedAt == null) 0.0 else fraction,
            stars = stars.takeIf { it != past.gaveStars }
        )
    }

    private suspend fun readingsOf(works: List<Long>) = books.readings(works).associateBy { it.work }

    private companion object {
        const val AtOnce = 10_000
        const val Best = 5
    }
}

/** What it gave isn't in the history any more. */
private fun Past.hasLost() = finishedAt == null && gaveFinish != null || stars == null && gaveStars != null

/** Whether [given] should take the place of what is [there]: after [gave] only that, and the first time if [isOpen]. */
private fun <T> isNew(given: T, gave: T?, there: T?, isOpen: Boolean) =
    if (gave == null) isOpen else gave != given && there == gave
