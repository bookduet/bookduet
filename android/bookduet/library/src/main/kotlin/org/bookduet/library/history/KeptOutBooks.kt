package org.bookduet.library.history

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import org.bookduet.library.Undo
import org.bookduet.store.KeptOut
import org.bookduet.store.PastBooks
import org.bookduet.store.PastGroup

/** Lets books shape suggestions again: a history that left them out counts them, and they are "my taste" once more. */
@Inject
class KeptOutBooks(private val books: PastBooks) {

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

    private suspend fun change(rows: List<Long>, works: List<Long>, out: Boolean) {
        rows.chunked(AtOnce).forEach { books.count(it, counts = !out) }
        works.chunked(AtOnce).forEach { books.notMyTaste(it, out) }
    }

    private companion object {
        const val AtOnce = 10_000
    }
}
