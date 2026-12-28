package org.bookduet.ratings

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import java.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.library.AtStart
import org.bookduet.library.Choice
import org.bookduet.library.Choices
import org.bookduet.library.Settings
import org.bookduet.store.Books

/**
 * Without a server, looks up the books nobody has scrolled to yet, one after the other, so that the library can be
 * sorted by rating. A few hundred a day while the app is open: the sites are run for people, not for this.
 */
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@SingleIn(AppScope::class)
@Inject
@Suppress("LongParameterList") // It joins what each of them does.
class PhoneSweep(
    private val ratings: Ratings,
    private val kept: KeptScores,
    private val sites: PhoneSites,
    private val books: Books,
    private val settings: Settings,
    private val clock: Clock,
    private val isOpen: AppIsOpen,
    private val scope: CoroutineScope
) : AtStart {
    override fun start() {
        scope.launch {
            sites.tidy()
            combine(ratings.by, isOpen.now) { by, isOpen -> isOpen && by == AskedBy.Phone }.distinctUntilChanged()
                .collectLatest { isWanted ->
                    // What the reader opens the app for goes first.
                    delay(Quiet)
                    while (isWanted) {
                        sweep()
                        delay(LookEvery)
                    }
                }
        }
    }

    /** Goes on where it was, also on another day: else the same few would be tried for ever while one site is down. */
    internal suspend fun sweep() {
        val day = clock.millis() / 1.days.inWholeMilliseconds
        var now = settings.of(Today).first().let { if (it.day == day) it else Count(day, 0, it.before) }
        while (now.books < PerDay && !sites.areAway()) {
            // What is on the screen goes first.
            sites.quiet()
            val next = books.unscored(now.before)
            if (next == null) {
                // Those that are left had no answer today, and wait for tomorrow.
                val isAnyLeft = books.unscored(Top) != null
                return settings.set(Today, Count(day, if (isAnyLeft) PerDay else now.books, Top))
            }
            val isAsked = kept.lookUp(listOf(next))
            now = Count(day, if (isAsked) now.books + 1 else now.books, next.id)
            if (isAsked) settings.set(Today, now)
        }
    }

    /** How many books were asked about on a day, counted from 1970, and the last of them. */
    internal data class Count(val day: Long, val books: Int, val before: Long)

    internal companion object {
        const val PerDay = 500
        private const val Top = Long.MAX_VALUE
        private val Quiet = 1.minutes
        private val LookEvery = 10.minutes
        val Today = Choice(
            "${Choices.OnThisPhone}ratings.swept",
            Count(0, 0, Top),
            { "${it.day} ${it.books} ${it.before}" }
        ) { text ->
            text.split(' ').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 3 }
                ?.let { (day, books, before) -> Count(day, books.toInt(), before) }
        }
    }
}
