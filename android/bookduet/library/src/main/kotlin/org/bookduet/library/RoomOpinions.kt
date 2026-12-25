package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import java.time.Clock
import kotlinx.coroutines.flow.first
import org.bookduet.store.Reading
import org.bookduet.store.Readings

@ContributesBinding(AppScope::class)
@Inject
class RoomOpinions(private val readings: Readings, private val clock: Clock) : Opinions {

    override suspend fun finish(works: List<Long>): Undo = change(works) {
        it.copy(
            fraction = 1.0,
            finishedAt = it.finishedAt ?: clock.millis(),
            startedAt = it.startedAt ?: clock.millis()
        )
    }

    override suspend fun notMyTaste(works: List<Long>, not: Boolean): Undo = change(works) { it.copy(notMyTaste = not) }

    override suspend fun rate(work: Long, stars: Int?, narrator: Boolean): Undo =
        change(listOf(work)) { if (narrator) it.copy(narratorStars = stars) else it.copy(stars = stars) }

    private suspend fun change(works: List<Long>, how: (Reading) -> Reading): Undo {
        val before = works.map { readings.of(it).first() ?: Reading(it) }
        before.forEach { readings.put(how(it)) }
        return Undo { before.forEach { readings.put(it) } }
    }
}
