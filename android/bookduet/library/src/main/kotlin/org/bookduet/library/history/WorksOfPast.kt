package org.bookduet.library.history

import org.bookduet.store.Copying
import org.bookduet.store.Match
import org.bookduet.store.Named
import org.bookduet.store.Past
import org.bookduet.store.PastBooks

/** Where the books of a history are in the library, or would be. */
internal class WorksOfPast(private val books: PastBooks, private val works: Copying) {

    /** Those of the reader's own that are surely the books, else the ones that wait for them. */
    suspend fun of(giving: List<Past>, now: Long): List<Long> {
        val there = giving.flatMap { listOfNotNull(it.work, it.gaveTo) }.distinct().chunked(AtOnce)
            .flatMap { books.existing(it) }.toSet()
        fun known(past: Past) = past.work?.takeIf { past.match == Match.Found && it in there }
        val waiting = giving.filter { known(it) == null }
        val made = waiting.zip(works.worksOf(waiting.map { it.named() }, now)).toMap()
        return giving.map { known(it) ?: made.getValue(it) }
    }

    /** By the name a catalogue has for it, as the book would come from a library. */
    private suspend fun Past.named(): Named {
        val known = key?.takeIf { match == Match.Found }?.let { books.known(it) }
        return Named(
            title = known?.title ?: title,
            author = known?.author?.ifEmpty { null } ?: author,
            isbn = isbn,
            series = known?.series ?: series,
            seriesNumber = known?.seriesNumber,
            language = known?.language
        )
    }

    private companion object {
        const val AtOnce = 10_000
    }
}
