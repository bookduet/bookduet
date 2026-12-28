package org.bookduet.library.history

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.bookduet.library.Undo
import org.bookduet.store.KeptOut
import org.bookduet.store.PastBooks
import org.bookduet.store.PastGroup

/** Lets books a history left out count again, in suggestions and statistics, and makes them "my taste" once more. */
@Inject
class KeptOutBooks(private val books: PastBooks, private val histories: Histories) {

    suspend fun bringBack(book: KeptOut): Undo = bringBack(listOf(book))

    suspend fun bringBackAuthor(author: String): Undo = bringBack(books.keptOutBy(author).first())

    suspend fun bringBackNeverOpened(): Undo = bringBack(books.keptOutIn(PastGroup.Unopened))

    private suspend fun bringBack(back: List<KeptOut>): Undo {
        val rows = back.map { it.same }.chunked(AtOnce).flatMap { books.leftOut(it) }
        val works = back.mapNotNull { it.work }.chunked(AtOnce).flatMap { books.readings(it) }
            .filter { it.notMyTaste }.map { it.work }
        change(rows, works, out = false)
        return Undo { change(rows, works, out = true) }
    }

    /** As a whole, also when the reader leaves the screen meanwhile. */
    private suspend fun change(rows: List<Long>, works: List<Long>, out: Boolean) = withContext(NonCancellable) {
        rows.chunked(AtOnce).forEach { books.count(it, counts = !out) }
        works.chunked(AtOnce).forEach { books.notMyTaste(it, out) }
        if (rows.isNotEmpty()) histories.countAgain()
    }

    private companion object {
        const val AtOnce = 10_000
    }
}
