package org.bookduet.screen.taste

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bookduet.library.history.Histories
import org.bookduet.server.Advice
import org.bookduet.server.BookName
import org.bookduet.server.KnownBook
import org.bookduet.server.Matches
import org.bookduet.store.Match
import org.bookduet.store.Nexts
import org.bookduet.store.Other
import org.bookduet.store.Others
import org.bookduet.store.Past
import org.bookduet.store.PastBooks
import org.bookduet.store.PastMatch

/**
 * Asks the reader's server which books those of a history are that aren't on the phone. Only titles, authors and ISBNs
 * of what counts are sent. It goes on when the screen is left, and what isn't recognised stays as it is.
 */
@SingleIn(AppScope::class)
@Inject
class Recognise(
    private val books: PastBooks,
    private val others: Others,
    private val nexts: Nexts,
    private val advice: Advice,
    private val histories: Histories,
    private val app: CoroutineScope
) {
    private val now = MutableStateFlow(emptySet<Long>())

    /** The imports it is busy with. */
    val running: StateFlow<Set<Long>> = now

    fun start(import: Long) {
        if (import in now.value) return
        now.update { it + import }
        app.launch {
            try {
                all(import)
            } finally {
                now.update { it - import }
            }
        }
    }

    /**
     * A server that doesn't know a book asks the sites about it, one after the other: it is asked again later. What
     * the reader lets count meanwhile is asked too.
     */
    internal suspend fun all(import: Long) {
        val asked = mutableSetOf<Long>()
        // The app may have been closed before the last ones were in the statistics.
        var isBetter = true
        var failed = 0
        for (round in 0 until Times) {
            val unknown = books.unknown(import).filter { it.id !in asked }
            val answered = ask(unknown, asked)
            isBetter = isBetter || answered.any { it }
            failed = if (answered.isEmpty()) failed + 1 else 0
            val isLast = asked.containsAll(unknown.map { it.id }) || round == Times - 1 ||
                failed > (if (round < failed) 0 else MostFailed)
            // Some may be the reader's own under another title, and all have a better name now for the statistics.
            if (isBetter && (isLast || round % UsedEvery == 0)) {
                if (books.brought(import).first()?.done == true) histories.use(import)
                isBetter = false
            }
            if (isLast) break
            delay(Pause)
        }
    }

    /**
     * Adds to [asked] those of [unknown] that the server knows or never will. For each hundred that it answered,
     * whether it knew any.
     */
    private suspend fun ask(unknown: List<Past>, asked: MutableSet<Long>): List<Boolean> {
        val answered = mutableListOf<Boolean>()
        for (some in unknown.chunked(AtOnce)) {
            val answer = advice.match(some.map { BookName(it.title, it.author, it.isbn) })?.matches
            // Without a server, or when it is out of reach, the rest would go unanswered too.
            if (answer == null || answer.size != some.size) break
            val both = some.zip(answer)
            val known = both.mapNotNull { (past, match) -> match.book?.let { recognised(past, it, match) } }
            books.recognise(known)
            asked += both.filterNot { (_, match) -> match.waiting }.map { (past, _) -> past.id }
            answered += known.isNotEmpty()
        }
        return answered
    }

    private suspend fun recognised(past: Past, book: KnownBook, match: Matches.Match): PastMatch {
        val _ = others.remember(book.toOther())
        return PastMatch(
            id = past.id,
            match = if (match.sure) Match.Found else Match.Unsure,
            key = book.key,
            work = nexts.yours(listOf(book.title to book.author), ever = true)[0]
        )
    }

    private companion object {
        const val AtOnce = 100

        /** Half an hour in all. What takes longer is asked when the screen is opened again. */
        const val Times = 120
        val Pause = 15.seconds
        const val MostFailed = 3

        /** Working it into the statistics takes a while. */
        const val UsedEvery = 8
    }
}

internal fun KnownBook.toOther() = Other(
    key = key,
    title = title,
    author = author,
    series = series,
    seriesNumber = number,
    language = language,
    cover = cover
)
