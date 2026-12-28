package org.bookduet.screen.taste

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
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

    internal suspend fun all(import: Long) {
        for (some in books.unknown(import).chunked(AtOnce)) {
            val answer = advice.match(some.map { BookName(it.title, it.author, it.isbn) })?.matches
            // Without a server, or when it is out of reach, the rest would go unanswered too.
            if (answer == null || answer.size != some.size) break
            books.recognise(
                some.zip(answer).mapNotNull { (past, match) -> match.book?.let { recognised(past, it, match) } }
            )
        }
        // Some may be the reader's own under another title: those now learn when they were finished.
        if (books.brought(import).first()?.done == true) histories.use(import)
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
