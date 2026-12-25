package org.bookduet.screen.discover

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import org.bookduet.library.CloseBook
import org.bookduet.library.Common
import org.bookduet.library.NextReads
import org.bookduet.library.Shelf
import org.bookduet.library.Shown
import org.bookduet.server.BookName
import org.bookduet.server.Suggestions.Kind
import org.bookduet.server.bookName

/** What the phone suggests by itself from the reader's own unread books. */
@Inject
class PhoneRows(private val next: NextReads, private val shelf: Shelf) {

    // Counted anew when a book comes or goes.
    val rows: Flow<List<SuggestionRow>> = combine(next.closeToLast(InRow), shelf.count(Shown())) { close, _ ->
        val best = next.bestUnread(InRow)
        val because = close?.let { (to, books) ->
            SuggestionRow(
                Kind.BecauseOf,
                to.title,
                books.map { it.toSuggestion(to.title) },
                reading = shelf.book(to.id).first()?.finished != true
            )
        }
        listOfNotNull(
            because,
            // The best of all, when the reader hasn't read anything yet that others could be close to.
            SuggestionRow(Kind.Pick, books = because?.books ?: best.map { it.toSuggestion() }),
            SuggestionRow(Kind.Short, books = next.short(InRow).map { it.toSuggestion() })
        ).filter { it.books.isNotEmpty() }
    }

    /** Whether the book of the reader's that is called [title] is one they are still in. */
    suspend fun isReading(title: String): Boolean =
        shelf.search(title, MostAlike).find { it.work.title == title }?.finished == false

    /** The books the server may choose from when it suggests among the reader's own. */
    suspend fun unread(): List<BookName> = next.bestUnread(MostNamed).map { it.work.bookName() }

    private fun CloseBook.toSuggestion(to: String) = when (val common = common) {
        is Common.Genre -> book.toSuggestion(listOf(to), listOf(common.name))
        is Common.Author -> book.toSuggestion(listOf(common.name))
    }

    private companion object {
        const val InRow = 20
        const val MostAlike = 5

        /** Enough to choose well from, and the question stays small. */
        const val MostNamed = 500
    }
}
