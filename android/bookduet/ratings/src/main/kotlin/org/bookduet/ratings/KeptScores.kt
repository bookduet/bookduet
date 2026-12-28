package org.bookduet.ratings

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.server.ScoreOf
import org.bookduet.server.bookName
import org.bookduet.store.Books
import org.bookduet.store.Scored
import org.bookduet.store.Work

/**
 * Brings the scores of the books on the screen up to date, and keeps them with the books: a list shows them without a
 * connection, and can be sorted by them. Sites answer slowly, so it asks again until all have. Then a book without a
 * score is known to have none, and is left alone for a day. While a site can't be asked, nothing is known.
 */
@SingleIn(AppScope::class)
@Inject
class KeptScores(
    private val ratings: Ratings,
    private val books: Books,
    private val clock: Clock,
    private val scope: CoroutineScope
) {
    private val asking = ConcurrentHashMap.newKeySet<Long>()
    private val waiting = Channel<Work>(Channel.UNLIMITED)

    /** Those on the screen are among the last that were wanted. */
    private val lately = Collections.synchronizedMap(
        object : LinkedHashMap<Long, Work>(OnScreen, FillsAt, true) {
            override fun removeEldestEntry(eldest: Map.Entry<Long, Work>) = size > OnScreen
        }
    )

    init {
        scope.launch {
            for (first in waiting) {
                // What is scrolled into view comes one by one. Together it is one question.
                delay(Pause)
                val works = mutableListOf(first)
                while (works.size < AtOnce) works += waiting.tryReceive().getOrNull() ?: break
                launch {
                    lookUp(works)
                    asking -= works.map { it.id }.toSet()
                }
            }
        }
        scope.launch {
            ratings.changes.collect { if (ratings.by.first() == AskedBy.Nobody) books.forgetScores() else askAnew() }
        }
    }

    fun wanted(works: List<Work>) = works.forEach { work ->
        val _ = lately.put(work.id, work)
        val isDue = work.scoredAt.let { it == null || clock.millis() - it > FreshFor }
        if (isDue && asking.add(work.id)) waiting.trySend(work)
    }

    private suspend fun askAnew() {
        books.forgetWhenScored()
        wanted(synchronized(lately) { lately.values.toList() }.map { it.copy(scoredAt = null) })
    }

    /** Comes back when all sites have answered, or have had time enough. */
    internal suspend fun lookUp(works: List<Work>) {
        var rest = works
        // A question to the phone's own sites costs nothing but a look at what they said.
        for (wait in if (ratings.by.first() == AskedBy.Phone) PhoneWaits else ServerWaits) {
            delay(wait)
            rest = stillLookedUp(rest)
            if (rest.isEmpty()) break
        }
    }

    /** Keeps what is new of [works], and gives those that sites are still asked about. */
    private suspend fun stillLookedUp(works: List<Work>): List<Work> {
        val told = ratings.scores(works.map { it.bookName() })?.takeIf { it.scores.size == works.size }
            ?: return emptyList()
        val settled = told.settled.toSet()
        val now = works.mapIndexed { at, work -> work.with(told.scores[at], isSettled = at in settled) }
        // Every write makes the lists on the screen read their books again.
        val changed = (now.toSet() - works.toSet()).map { Scored(it.id, it.score, it.ratings, it.scoredAt) }
        if (changed.isNotEmpty()) books.setScores(changed)
        return (told.looking - settled).map { now[it] }
    }

    /** What the others said is shown while a site is still being asked. That nobody rated it they must all say. */
    private fun Work.with(score: ScoreOf?, isSettled: Boolean): Work = when {
        isSettled -> copy(score = score?.score, ratings = score?.ratings ?: 0, scoredAt = clock.millis())
        score != null -> copy(score = score.score, ratings = score.ratings)
        else -> this
    }

    private companion object {
        val Pause = 300.milliseconds
        const val AtOnce = 100
        const val OnScreen = 40
        const val FillsAt = 0.75f
        val FreshFor = 1.days.inWholeMilliseconds
        val ServerWaits = listOf(Duration.ZERO, 10.seconds, 30.seconds, 2.minutes, 10.minutes)
        val PhoneWaits = listOf(Duration.ZERO) + List(30) { 2.seconds } + List(30) { 10.seconds }
    }
}
