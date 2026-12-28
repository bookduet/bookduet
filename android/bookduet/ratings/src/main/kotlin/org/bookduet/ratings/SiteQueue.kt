package org.bookduet.ratings

import java.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    private val keep: suspend (BookName, Rated?) -> Unit
) {
    private val waiting = LinkedHashSet<BookName>()
    private val wanted = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var rest = Duration.ZERO

    @Volatile
    private var restsUntil = 0L

    /** Whether it had no answer several times in a row. Nobody waits for it then. */
    val isAway get() = rest >= LongRest && clock.millis() < restsUntil

    init {
        scope.launch {
            wanted.consumeEach {
                var book = next()
                while (book != null) {
                    delay(restsUntil - clock.millis())
                    ask(book)
                    delay(site.pause)
                    book = next()
                }
            }
        }
    }

    /** The first of [books] is asked about first. Those that wait already keep their place. */
    fun want(books: List<BookName>) {
        if (isAway || books.isEmpty()) return
        synchronized(waiting) {
            waiting += books.asReversed()
            while (waiting.size > MostWaiting) waiting.remove(waiting.first())
        }
        wanted.trySend(Unit)
    }

    private fun next(): BookName? = synchronized(waiting) { waiting.lastOrNull()?.also(waiting::remove) }

    private suspend fun ask(book: BookName) = try {
        keep(book, site.find(book))
        rest = Duration.ZERO
    } catch (_: SourceProblem.Unreachable) {
        // Without a connection every site is silent, and is back as soon as there is one.
        restFrom(ShortestRest, book)
    } catch (_: SourceProblem) {
        restFrom(ShortRest, book)
    }

    private fun restFrom(least: Duration, book: BookName) {
        rest = (rest * 2).coerceIn(least, LongestRest)
        restsUntil = clock.millis() + rest.inWholeMilliseconds
        synchronized(waiting) { if (isAway) waiting.clear() else waiting += book }
    }

    private companion object {
        /** A few screens of books. The rest is asked for again when it is seen again. */
        const val MostWaiting = 200
        val ShortestRest = 10.seconds
        val ShortRest = 1.minutes
        val LongRest = 2.minutes
        val LongestRest = 1.hours
    }
}
