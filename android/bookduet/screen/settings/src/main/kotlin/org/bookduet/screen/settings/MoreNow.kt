package org.bookduet.screen.settings

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.bookduet.library.ReadingTime
import org.bookduet.store.Connections
import org.bookduet.store.Stats

/** What the rows of More say about where they lead. */
data class MoreNow(
    val weekMillis: Long = 0,
    /** Days in a row; null when the reader doesn't count them. */
    val streak: Int? = null,
    val notes: Int = 0,
    /** Books finished this year. */
    val finished: Int = 0,
    val sources: Int = 0,
    val savedBytes: Long = 0
)

@Inject
class MoreCounts(time: ReadingTime, stats: Stats, connections: Connections) {
    private val reading = combine(time.lastWeek, time.streak, time.finishedThisYear, ::Triple)

    val now: Flow<MoreNow> = combine(
        reading,
        stats.markCount(),
        connections.all(),
        stats.savedBytes()
    ) { (week, streak, finished), notes, sources, bytes ->
        MoreNow(week.millis, streak?.now, notes, finished, sources.size, bytes)
    }
}
