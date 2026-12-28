package org.bookduet.suggestions

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import org.bookduet.library.Opinions
import org.bookduet.library.Undo
import org.bookduet.library.history.SaidOfOthers
import org.bookduet.nav.BookRef
import org.bookduet.store.Others
import org.bookduet.store.PastBooks
import org.bookduet.store.plainText

/** What the reader can say of a book that is suggested, whether or not it is theirs. */
@Inject
class SuggestionSays(
    private val opinions: Opinions,
    private val said: SaidOfOthers,
    private val others: Others,
    private val past: PastBooks
) {
    suspend fun read(book: BookRef): Undo = when (book) {
        is BookRef.Yours -> opinions.finish(listOf(book.work))
        is BookRef.Elsewhere -> others.of(book.id).first()?.let { said.read(it) } ?: Undo {}
    }

    suspend fun refuse(book: BookRef): Undo = when (book) {
        is BookRef.Yours -> opinions.notMyTaste(listOf(book.work))
        is BookRef.Elsewhere -> others.of(book.id).first()?.let { said.refuse(it) } ?: Undo {}
    }

    /** How many books the reader read and didn't dislike, by the plain name of the author. */
    suspend fun likedBy(): Map<String, Int> = (past.ownSignals() + past.pastSignals())
        .filter { it.stars?.let { stars -> stars >= Liked } ?: it.finished }.distinctBy { it.same }
        .groupingBy { plainText(it.author) }.eachCount()

    private companion object {
        const val Liked = 4.0
    }
}
