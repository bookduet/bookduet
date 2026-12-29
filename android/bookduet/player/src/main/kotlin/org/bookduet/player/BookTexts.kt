package org.bookduet.player

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import org.bookduet.library.ShelfBook
import org.bookduet.library.WhySilent
import org.bookduet.library.toRead
import org.bookduet.player.text.BookText
import org.bookduet.player.text.NoWords
import org.bookduet.player.text.Texts
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Places

/** Finds the text that a voice reads of a book. */
@Inject
internal class BookTexts(private val texts: Texts, private val places: Places) {

    /**
     * Of the copy that the page shows too, or of the next one that has a text: [read] first, else the one the reader
     * was in last. Throws a [SourceProblem] or [NoWords].
     */
    suspend fun of(book: ShelfBook, read: Long? = null): Pair<Copy, BookText> {
        var problem: SourceProblem? = null
        var silent: NoWords? = null
        book.copies.toRead(last = read ?: lastRead(book.work.id)).forEach { copy ->
            try {
                texts.whySilent(copy, book.work.title, isHere = false)?.let { throw NoWords(it) }
                return copy to texts.of(copy, book.work.title, book.work.language)
            } catch (one: NoWords) {
                silent = silent ?: one
            } catch (one: SourceProblem) {
                problem = problem ?: one
            }
        }
        throw problem ?: silent ?: NoWords(WhySilent.Format)
    }

    private suspend fun lastRead(work: Long): Long? =
        places.of(work).first().find { it.device == Place.ThisDevice && it.kind == PlaceKind.Text }?.copy
}
