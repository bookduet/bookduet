package org.bookduet.ratings

import java.time.Clock
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.bookduet.server.BookName
import org.bookduet.sources.SourceProblem

/**
 * Asks one site about one book after the other, never faster than it allows, and gives it a rest when it has no answer.
 * What was wanted last comes first: that is what is on the screen now.
 */
internal class SiteQueue(
    private val site: RatingSite,
    private val clock: Clock,
    scope: CoroutineScope,
    /** Whether the reader still wants the site asked. Looked at before every question. */
    private val isWanted: suspend () -> Boolean,
    private val isOnline: suspend () -> Boolean,
    private val keep: suspend (BookName, Rated?) -> Unit
) {
    private val waiting = LinkedHashSet<BookName>()
    private var asking: BookName? = null

    /** The books it had no answer about, though it is there. One of them mustn't keep the others waiting. */
    private val aside = HashMap<BookName, Long>()
    private val wanted = Channel<Unit>(Channel.CONFLATED)
    private val back = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var rest = Duration.ZERO

    @Volatile
    private var restsUntil = 0L

    /** Whether it rests because there was no connection, and not because the site was silent. */
    @Volatile
    private var isCutOff = false

    /** Whether it had no answer several times in a row. Nobody waits for it then. */
    val isAway get() = rest >= LongRest && isBefore(restsUntil, rest)

    /** Whether it has nothing to do. */
    val isIdle get() = synchronized(waiting) { waiting.isEmpty() && asking == null }

    init {
        scope.launch {
            wanted.consumeEach {
                while (!isIdle) {
                    // A connection that is back ends the rest.
                    if (isBefore(restsUntil, rest)) withTimeoutOrNull(restsUntil - clock.millis()) { back.receive() }
                    askNext()
                }
            }
        }
    }

    /** False for a book that it was asked about in vain not long ago. */
    fun mayAnswer(book: BookName) = !isAway && synchronized(waiting) { !isAside(book) }

    /** The first of [books] is asked about first. Those that wait already keep their place. */
    fun want(books: List<BookName>) {
        if (isAway) return
        synchronized(waiting) {
            waiting += books.asReversed().filter { it != asking && !isAside(it) }
            while (waiting.size > MostWaiting) waiting.remove(waiting.first())
        }
        wanted.trySend(Unit)
    }

    /** There is a connection again. */
    fun connected() {
        if (!isCutOff) return
        isCutOff = false
        rest = Duration.ZERO
        back.trySend(Unit)
    }

    private suspend fun askNext() {
        val book = synchronized(waiting) { waiting.lastOrNull()?.also(waiting::remove).also { asking = it } } ?: return
        try {
            if (isWanted()) ask(book) else synchronized(waiting) { waiting.clear() }
        } finally {
            synchronized(waiting) { asking = null }
        }
        delay(site.pause)
    }

    private suspend fun ask(book: BookName) = try {
        keep(book, site.find(book))
        rest = Duration.ZERO
        isCutOff = false
    } catch (_: SourceProblem.Unreachable) {
        // Without a connection every site is silent, and is back as soon as there is one.
        isCutOff = !isOnline()
        restFor(ShortestRest, LongRest)
        // Below the others: it may be this one the site has no answer about in time.
        synchronized(waiting) {
            val others = waiting.toList()
            waiting.clear()
            if (!isAway) waiting += listOf(book) + others
        }
    } catch (stopped: CancellationException) {
        throw stopped
    } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
        // Whatever it was, the next book is still asked about.
        isCutOff = false
        restFor(ShortRest, LongestRest)
        synchronized(waiting) {
            aside[book] = clock.millis() + AsideFor.inWholeMilliseconds
            if (isAway) waiting.clear()
        }
    }

    private fun restFor(least: Duration, most: Duration) {
        rest = (rest * 2).coerceIn(least, most)
        restsUntil = clock.millis() + rest.inWholeMilliseconds
        // One that came before this rest doesn't end it.
        val _ = back.tryReceive()
    }

    private fun isAside(book: BookName): Boolean {
        val until = aside[book] ?: return false
        return isBefore(until, AsideFor).also { if (!it) aside -= book }
    }

    /** Whether [until], which was [length] away when it was set, is still to come. The clock may have been set back. */
    private fun isBefore(until: Long, length: Duration) = until - clock.millis() in 1..length.inWholeMilliseconds

    private companion object {
        /** A few screens of books. The rest is asked for again when it is seen again. */
        const val MostWaiting = 200
        val ShortestRest = 10.seconds
        val ShortRest = 30.seconds
        val LongRest = 2.minutes
        val LongestRest = 1.hours
        val AsideFor = 1.hours
    }
}
