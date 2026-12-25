package org.bookduet.screen.reader.book

import java.time.Clock
import kotlinx.coroutines.flow.first
import org.bookduet.library.Settings
import org.bookduet.screen.reader.look.PageChoices
import org.bookduet.screen.reader.page.FromPage

/** Works out where in the book the page is: the page knows its number in the section, and where sections start. */
internal class Spots {
    /** Where the sections of the book start, once it is measured. */
    private var starts = emptyList<Double>()
    private var last: FromPage.Moved? = null

    fun moved(said: FromPage.Moved, now: BookNow): Spot {
        last = said
        val from = starts.getOrNull(said.sectionIndex)
        val to = starts.getOrNull(said.sectionIndex + 1) ?: 1.0
        val start = when {
            from == null -> now.spot?.takeIf { it.cfi == said.cfi }?.start ?: said.fraction
            said.page == null || said.pages == null -> if (now.pictures) from else said.fraction
            else -> from + (said.page - 1.0) / said.pages.coerceAtLeast(1) * (to - from)
        }
        return Spot(
            said.cfi,
            start,
            maxOf(start, said.fraction),
            said.tocId,
            said.atEnd,
            said.turned,
            said.bookmarkIds
        )
    }

    fun measured(said: FromPage.Measured, now: BookNow): Spot? {
        starts = said.starts
        return last?.takeIf { now.spot != null }?.let { moved(it, now).copy(turned = false) } ?: now.spot
    }
}

/** Learns how fast the reader reads, from the pages they turn. */
internal class Pace(private val settings: Settings, private val clock: Clock) {
    private var turnedAt = 0L

    /** The page was away for a while: how long the next one takes says nothing. */
    fun interrupted() {
        turnedAt = 0
    }

    /** The reader has turned from [before], or the book has come to [after] by itself when that is null. */
    suspend fun turned(before: Spot?, after: Spot, characters: Int) {
        val millis = clock.millis() - turnedAt
        turnedAt = clock.millis()
        val read = (after.start - (before ?: after).start) * characters
        if (read <= 0 || millis <= 0) return
        settings.set(PageChoices.Speed, learnt(settings.of(PageChoices.Speed).first(), read, millis))
    }
}
