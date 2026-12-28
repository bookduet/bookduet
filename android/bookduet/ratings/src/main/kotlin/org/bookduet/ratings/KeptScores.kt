package org.bookduet.ratings

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bookduet.library.Score
import org.bookduet.server.ScoreOf
import org.bookduet.server.Sites
import org.bookduet.server.bookName
import org.bookduet.store.Books
import org.bookduet.store.Connected
import org.bookduet.store.Scored
import org.bookduet.store.Work

/**
 * Brings the scores of the books on the screen up to date, and keeps them with the books: a list shows them without a
 * connection, and can be sorted by them. Sites answer slowly, so it asks again until all have. Then a book without a
 * score is known to have none, and is left alone for a day. While a site can't be asked, nothing is known.
 */
@SingleIn(AppScope::class)
@Inject
@Suppress("TooManyFunctions") // They share what is being asked.
class KeptScores(
    private val ratings: Ratings,
    private val books: Books,
    private val clock: Clock,
    private val scope: CoroutineScope
) {
    private val asking = ConcurrentHashMap.newKeySet<Long>()

    /** Goes up whenever [asking] is another. */
    private val turns = MutableStateFlow(0)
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
                launch { lookUp(works, ::isDone) }
            }
        }
        scope.launch {
            ratings.changes.collect { if (ratings.by.first().asks) askAnew() else books.forgetScores() }
        }
        scope.launch {
            ratings.back.collect { wanted(onScreen().mapNotNull { books.work(it.id).first() }) }
        }
    }

    private fun onScreen() = synchronized(lately) { lately.values.toList() }

    private fun isDone(works: List<Work>) {
        asking -= works.map { it.id }.toSet()
        turns.update { it + 1 }
    }

    fun wanted(works: List<Work>) = works.forEach { work ->
        val _ = lately.put(work.id, work)
        if (work.isOld() && asking.add(work.id)) {
            turns.update { it + 1 }
            waiting.trySend(work)
        }
    }

    /** The rating of one of the reader's own books, which is looked up when it is due. */
    fun of(work: Long): Flow<Rating> = flow {
        books.work(work).first()?.let { wanted(listOf(it)) }
        val known = books.work(work).filterNotNull().distinctUntilChanged()
        emitAll(combine(known, ratings.by, ratings.shut, turns) { now, by, shut, _ -> now.rating(by, shut) })
    }.distinctUntilChanged()

    /** Asks the sites that had no rating of it once more, and gives what each has said. */
    suspend fun askAgain(work: Long): Sites? {
        val now = books.work(work).first() ?: return null
        val said = ratings.sites(now.bookName(), again = true)
        wanted(listOf(now.copy(scoredAt = null)))
        return said
    }

    private fun Work.rating(by: AskedBy, shut: Connected?): Rating {
        val stars = score
        return when {
            !by.asks -> Rating.Off
            stars != null -> Rating.Known(Score(stars, ratings), scoredAt?.takeIf { isOld() && id !in asking })
            id in asking -> Rating.Looking
            scoredAt != null -> Rating.None
            else -> shut?.let(Rating::SignIn) ?: Rating.Silent
        }
    }

    private fun Work.isOld() = scoredAt.let { it == null || clock.millis() - it > FreshFor }

    private suspend fun askAnew() {
        books.forgetWhenScored()
        wanted(onScreen().map { it.copy(scoredAt = null) })
    }

    /**
     * The page of a book had [now] from its server or sites. That can be more than a list was told: a server asks some
     * sites only about a book that is opened. Whether all sites have answered isn't known here.
     */
    suspend fun told(work: Long, now: Score) {
        val before = books.work(work).first() ?: return
        val isNews = before.score != now.stars || before.ratings != now.ratings
        if (isNews && ratings.by.first().asks) books.setScore(work, now.stars, now.ratings, at = null)
    }

    /**
     * Comes back when all sites have answered, or have had time enough. False when there was nobody to ask. [onDone]
     * is told of each book as soon as nobody is asked about it any more.
     */
    internal suspend fun lookUp(works: List<Work>, onDone: (List<Work>) -> Unit = {}): Boolean {
        var rest = works
        var isAsked = false
        for (wait in ratings.by.first().waits) {
            delay(wait)
            val before = rest
            rest = stillLookedUp(rest)
            val left = rest.map { it.id }.toSet()
            onDone(before.filter { it.id !in left })
            if (rest.isEmpty()) break
            isAsked = true
        }
        onDone(rest)
        return isAsked
    }

    /** Keeps what is new of [works], and gives those that sites are still asked about. */
    private suspend fun stillLookedUp(works: List<Work>): List<Work> {
        val told = ratings.scores(works.map { it.bookName() })?.takeIf { it.scores.size == works.size }
            ?: return emptyList()
        // The answer may be to a question from before the reader wanted no ratings any more.
        if (!ratings.by.first().asks) return emptyList()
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
    }
}
