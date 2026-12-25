package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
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
    val chapter: String? = null,
    /** As in [Place.copy]. */
    val copy: Long? = null,
    /** Whether the reader has turned a page to it, and not leapt there or laid the page out anew. */
    val turned: Boolean = true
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

    private val putDown = MutableSharedFlow<Long>(extraBufferCapacity = 16)

    /** The books the reader has closed or paused, by the number of the work. */
    val rested: SharedFlow<Long> = putDown

    /** The reader is [here] now, and was reading or listening since the last time this was said. */
    suspend fun at(here: Here) = one.withLock { keep(here, clock.millis()) }

    /**
     * Like [at], for a voice, which moves the page too: to [text] in the copy [textOf] when the voice knows what it
     * reads, else to the same part of the whole, unless the page is there already. [over] when the voice stops here.
     */
    suspend fun heard(here: Here, text: String? = null, textOf: Long? = null, over: Boolean = false) = one.withLock {
        val page = places.of(here.work).first().find { it.device == Place.ThisDevice && it.kind == PlaceKind.Text }
        val now = clock.millis()
        keep(here, now, over)
        if (over) rest(here.work)
        if (text != null || page == null || abs(page.fraction - here.fraction) > SamePage) {
            places.put(
                Place(
                    here.work,
                    Place.ThisDevice,
                    PlaceKind.Text,
                    here.fraction,
                    text.orEmpty(),
                    chapter = here.chapter,
                    seenAt = now - Behind,
                    copy = textOf
                )
            )
        }
    }

    private suspend fun keep(here: Here, now: Long, over: Boolean = false) {
        val before = readings.of(here.work).first() ?: Reading(here.work)
        books.setOpened(here.work, now)
        readings.put(before.copy(fraction = here.fraction, startedAt = before.startedAt ?: now, openedAt = now))
        places.put(
            Place(here.work, Place.ThisDevice, here.kind, here.fraction, here.at, here.page, here.chapter, null, now)
                .copy(copy = here.copy)
        )
        val step = longestStep(here.kind)
        val last = open?.takeIf { it.work == here.work && it.kind == here.kind && now - movedAt < LongestPause }
        // Time is shared out over a sitting by the clock, so a pause must not be in one: it could be past midnight.
        val paused = last?.takeIf { now - movedAt > step }
        if (paused != null) sittings.put(paused.after(step, here.turned))
        val sitting = last.takeIf { paused == null }
            ?: Sitting(
                UUID.randomUUID().toString(),
                here.work,
                here.kind,
                now,
                now,
                0,
                utcOffset = clock.zone.rules.getOffset(clock.instant()).totalSeconds * Second
            ).also { movedAt = now }
        // Going elsewhere during a pause is no sitting.
        open = sitting.after(now - movedAt, here.turned).also { if (!over || it.millis > 0) sittings.put(it) }
        movedAt = now
    }

    /** It went on for [since] from the last time, to the next page when it was [turned]. */
    private fun Sitting.after(since: Long, turned: Boolean): Sitting {
        val page = if (kind == PlaceKind.Text && turned && since != 0L) 1 else 0
        return copy(endedAt = movedAt + since, millis = millis + since.coerceAtLeast(0), pages = pages + page)
    }

    /**
     * The book was closed or the voice stopped: what follows is another sitting. [work] tells which book, when it may
     * be that nothing was read in it.
     */
    suspend fun stopped(work: Long? = null) = one.withLock { rest(work) }

    private fun rest(work: Long?) {
        (open?.work ?: work)?.let(putDown::tryEmit)
        open = null
    }

    /** Whether [sitting] still goes on. */
    internal suspend fun isOpen(sitting: String): Boolean = one.withLock { open?.id == sitting }

    /** Forgets all time spent. A book that is open begins anew. */
    suspend fun clear() = one.withLock {
        open = null
        sittings.clear()
    }

    /** A page left open while making tea isn't reading. A voice reports far more often than this. */
    private fun longestStep(kind: PlaceKind) = if (kind == PlaceKind.Text) LongestPage else LongestSilence

    companion object {
        /** About half a page of a book. */
        const val SamePage = 0.003

        /**
         * The place in the text follows the voice, and the other way round. The one that followed is this much earlier
         * than the one that led, in milliseconds.
         */
        const val Behind = 1L
        private const val LongestPage = 5 * 60_000L
        private const val LongestSilence = 60_000L

        /** After this the reader has sat down again. A sitting that went on for days would count for each of them. */
        private const val LongestPause = 2 * 60 * 60_000L
        private const val Second = 1_000
    }
}
