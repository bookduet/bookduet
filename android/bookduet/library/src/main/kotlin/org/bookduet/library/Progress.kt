package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.bookduet.store.Books
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Places
import org.bookduet.store.Reading
import org.bookduet.store.Readings
import org.bookduet.store.Sitting
import org.bookduet.store.Sittings

/** Where the reader is, as the page or the player says it. */
data class Here(
    val work: Long,
    val kind: PlaceKind,
    val fraction: Double,
    val at: String,
    val page: Int? = null,
    val chapter: String? = null
)

/** Remembers places and the time spent. The page and the player both report to it. */
@SingleIn(AppScope::class)
@Inject
class Progress(
    private val books: Books,
    private val readings: Readings,
    private val places: Places,
    private val sittings: Sittings,
    private val clock: Clock
) {
    private val one = Mutex()
    private var open: Sitting? = null
    private var movedAt = 0L

    /** The reader is [here] now, and was reading or listening since the last time this was said. */
    suspend fun at(here: Here) = one.withLock {
        val now = clock.millis()
        val before = readings.of(here.work).first() ?: Reading(here.work)
        books.setOpened(here.work, now)
        readings.put(before.copy(fraction = here.fraction, startedAt = before.startedAt ?: now, openedAt = now))
        places.put(
            Place(here.work, Place.ThisDevice, here.kind, here.fraction, here.at, here.page, here.chapter, null, now)
        )
        val sitting = open?.takeIf { it.work == here.work && it.kind == here.kind && now - movedAt < LongestPause }
            ?: Sitting(
                UUID.randomUUID().toString(),
                here.work,
                here.kind,
                now,
                now,
                0,
                utcOffset = clock.zone.rules.getOffset(clock.instant()).totalSeconds * Second
            ).also { movedAt = now }
        val since = (now - movedAt).coerceIn(0, longestStep(here.kind))
        val turned = if (here.kind == PlaceKind.Text && movedAt != now) 1 else 0
        open = sitting.copy(endedAt = now, millis = sitting.millis + since, pages = sitting.pages + turned)
            .also { sittings.put(it) }
        movedAt = now
    }

    /** The book was closed or the voice stopped: what follows is another sitting. */
    suspend fun stopped() = one.withLock { open = null }

    /** A page left open while making tea isn't reading. A voice reports far more often than this. */
    private fun longestStep(kind: PlaceKind) = if (kind == PlaceKind.Text) LongestPage else LongestSilence

    private companion object {
        const val LongestPage = 5 * 60_000L
        const val LongestSilence = 60_000L

        /** After this the reader has sat down again. A sitting that went on for days would count for each of them. */
        const val LongestPause = 2 * 60 * 60_000L
        const val Second = 1_000
    }
}
