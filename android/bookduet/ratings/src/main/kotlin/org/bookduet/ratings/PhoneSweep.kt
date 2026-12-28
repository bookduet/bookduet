package org.bookduet.ratings

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import java.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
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
class PhoneSweep(
    private val ratings: Ratings,
    private val kept: KeptScores,
    private val sites: PhoneSites,
    private val books: Books,
    private val settings: Settings,
    private val clock: Clock,
    private val scope: CoroutineScope
) : AtStart {
    override fun start() {
        scope.launch {
            sites.tidy()
            ratings.by.collectLatest { by ->
                // What is on the screen goes first.
                delay(Quiet)
                while (by == AskedBy.Phone) {
                    sweep()
                    delay(LookEvery)
                }
            }
        }
    }

    internal suspend fun sweep() {
        val tried = mutableSetOf<Long>()
        val day = clock.millis() / 1.days.inWholeMilliseconds
        var asked = settings.of(Today).first().takeIf { it.day == day }?.books ?: 0
        while (asked < PerDay) {
            val next = books.unscored(tried.size + 1).firstOrNull { it.id !in tried } ?: return
            tried += next.id
            kept.lookUp(listOf(next))
            settings.set(Today, Count(day, ++asked))
        }
    }

    /** How many books were asked about on a day, counted from 1970. */
    internal data class Count(val day: Long, val books: Int)

    internal companion object {
        const val PerDay = 500
        private val Quiet = 1.minutes
        private val LookEvery = 1.hours
        val Today = Choice("${Choices.OnThisPhone}ratings.today", Count(0, 0), { "${it.day} ${it.books}" }) { text ->
            val (day, books) = text.split(' ').map { it.toLongOrNull() }.takeIf { it.size == 2 } ?: return@Choice null
            if (day == null || books == null) null else Count(day, books.toInt())
        }
    }
}
