package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import java.time.Clock
import org.bookduet.store.Places
import org.bookduet.library.history.HearsRatings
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

    override suspend fun finish(works: List<Long>): Undo = change(works) {
        val now = clock.millis()
        val read = it.copy(fraction = 1.0)
        if (it.finishedAt != null) read else read.copy(finishedAt = now, finishedOffset = clock.offsetAt(now))
    }

    /** Back to where the reader was. At the end of a book there is nothing to go on with. */
    override suspend fun notFinished(works: List<Long>): Undo {
        val were = works.chunked(AtOnce).flatMap { places.lastHere(it) }.associate { it.work to it.fraction }
        return change(works) {
            val before = (were[it.work] ?: it.fraction).takeIf { was -> was < 1 } ?: 0.0
            it.copy(finishedAt = null, finishedOffset = 0, fraction = before)
        }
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
    private suspend fun change(works: List<Long>, how: (Reading) -> Reading): Undo {
        val before = works.chunked(AtOnce).flatMap { readings.ofSome(it) }.associateBy { it.work }
        works.map { how(before[it] ?: Reading(it)) }.chunked(AtOnce).forEach { readings.putAll(it) }
        return Undo {
            before.values.chunked(AtOnce).forEach { readings.putAll(it) }
            works.filter { it !in before }.chunked(AtOnce).forEach { readings.delete(it) }
        }
    }

    private companion object {
        const val AtOnce = 10_000
    }
}
