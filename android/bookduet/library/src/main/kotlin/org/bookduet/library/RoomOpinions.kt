package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import java.time.Clock
import org.bookduet.library.history.HearsRatings
import org.bookduet.store.Places
import org.bookduet.store.Reading
import org.bookduet.store.Readings

@ContributesBinding(AppScope::class)
@Inject
class RoomOpinions(
    private val readings: Readings,
    private val places: Places,
    private val clock: Clock,
    private val hears: HearsRatings
) : Opinions {

    /** Of a book that was finished before it is news too: the servers may not know it, or not any more. */
    override suspend fun finish(works: List<Long>): Undo {
        val now = clock.millis()
        return change(works, now) {
            (if (it.finishedAt != null) it.copy(fraction = 1.0) else it.finished(now, clock)).copy(finishSaidAt = now)
        }
    }

    override suspend fun notFinished(works: List<Long>): Undo {
        val were = works.chunked(AtOnce).flatMap { places.lastHere(it) }.associate { it.work to it.fraction }
        return change(works) { it.openedAgain(were[it.work] ?: it.fraction) }
    }

    override suspend fun notMyTaste(works: List<Long>, not: Boolean): Undo = change(works) { it.copy(notMyTaste = not) }

    override suspend fun rate(work: Long, stars: Int?, narrator: Boolean): Undo {
        if (narrator) return change(listOf(work)) { it.copy(narratorStars = stars) }
        val undo = change(listOf(work)) { it.copy(stars = stars) }
        hears.rated(work)
        return Undo {
            undo.undo()
            hears.rated(work)
        }
    }

    /** A whole library can be ticked at once, so everything goes in large pieces. */
    private suspend fun change(works: List<Long>, now: Long = clock.millis(), how: (Reading) -> Reading): Undo {
        val before = works.chunked(AtOnce).flatMap { readings.ofSome(it) }.associateBy { it.work }
        val after = works.map { how(before[it] ?: Reading(it)).saidSince(before[it], now) }
        after.chunked(AtOnce).forEach { readings.putAll(it) }
        return Undo {
            // A server may have heard of it meanwhile, and has to hear this too.
            val (told, untold) = after.map { (before[it.work] ?: Reading(it.work)).saidSince(it, clock.millis()) }
                .partition { it.work in before || it.finishSaidAt != null }
            told.chunked(AtOnce).forEach { readings.putAll(it) }
            untold.map { it.work }.chunked(AtOnce).forEach { readings.delete(it) }
        }
    }

    private companion object {
        const val AtOnce = 10_000
    }
}
