package org.bookduet.library.history

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.bookduet.library.Undo
import org.bookduet.store.Import
import org.bookduet.store.Imports
import org.bookduet.store.Match
import org.bookduet.store.Other
import org.bookduet.store.Past
import org.bookduet.store.PastBooks
import org.bookduet.store.plainText
import org.bookduet.store.samenessOf

/**
 * What the reader says of books they don't have. It is kept as a small history of its own, so that it shapes
 * suggestions, and is taken back in "Not my taste", as with every other book.
 */
@SingleIn(AppScope::class)
@Inject
class SaidOfOthers(
    private val imports: Imports,
    private val books: PastBooks,
    private val histories: Histories,
    private val clock: Clock
) {
    private val one = Mutex()

    /** The names, as [samenessOf] makes them, of what isn't to be suggested again. */
    val refused: Flow<List<String>> = books.refused()

    /** The names of what was read, elsewhere or here. */
    val read: Flow<List<String>> = books.read()

    fun of(book: Other): Flow<Past?> = books.said(nameOf(book))

    /** Read in another app, or on paper. */
    suspend fun read(book: Other): Undo = say(book) { it.copy(finished = true, counts = true) }

    suspend fun rate(book: Other, stars: Int?): Undo =
        say(book) { it.copy(finished = true, stars = stars?.toDouble(), counts = true) }

    suspend fun refuse(book: Other): Undo = say(book) { it.copy(counts = false) }

    /** One at a time: "Already read" is still being kept when the reader taps the stars. */
    private suspend fun say(book: Other, how: (Past) -> Past): Undo = one.withLock {
        val before = of(book).first()
        keep(how(before ?: new(book)))
        Undo {
            val now = of(book).first()
            if (before != null) {
                keep((now ?: before).copy(finished = before.finished, stars = before.stars, counts = before.counts))
            } else if (now != null) {
                books.delete(now.id)
            }
        }
    }

    /** One with a day came from the website, and is in the statistics. */
    private suspend fun keep(book: Past) {
        books.keep(listOf(book))
        if (book.finishedAt != null) histories.saidAgain(book.import)
    }

    /** It is for the reader after all. */
    suspend fun bringBack(book: Past) = one.withLock {
        if (book.isOnlyRefused) books.delete(book.id) else keep(book.copy(counts = true))
    }

    private suspend fun new(book: Other) = Past(
        import = imports.all().first().find { it.format == Import.Said }?.id
            ?: imports.start(Import(format = Import.Said, from = "", at = clock.millis(), done = true)),
        title = book.title,
        author = book.author,
        series = book.series,
        // Else "Not my taste" would have it among what was bought and never opened.
        opened = true,
        match = Match.Found,
        key = book.key
    )

    private fun nameOf(book: Other) = samenessOf(book.title, book.author) ?: plainText(book.title)
}
