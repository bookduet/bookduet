package org.bookduet.suggestions

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import org.bookduet.library.CloseBook
import org.bookduet.library.Common
import org.bookduet.library.NextReads
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.library.Shown
import org.bookduet.library.history.looksForChildren
import org.bookduet.server.BookName
import org.bookduet.server.Suggestions.Kind
import org.bookduet.server.bookName
import org.bookduet.sources.Genre
import org.bookduet.sources.broadGenre

/**
 * What the phone suggests by itself from the reader's own unread books: those many readers love, in the languages the
 * reader has most books in. Books for children are only for who reads or likes them.
 */
@Inject
class PhoneRows(private val next: NextReads, private val shelf: Shelf, private val ways: ReadersWays) {

    // Counted anew when a book comes or goes.
    val rows: Flow<List<SuggestionRow>> = combine(
        next.closeToLast(InRow),
        shelf.count(Shown()),
        combine(ways.genres, ways.languages, ::Pair)
    ) { close, _, (genres, languages) ->
        fun List<ShelfBook>.suiting() = filter { it.suits(genres, languages) }.take(InRow).map { it.toSuggestion() }
        val best = next.bestUnread(MostNamed)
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
            SuggestionRow(Kind.Pick, books = because?.books ?: best.suiting()),
            loved(best, genres) { it.suiting() },
            SuggestionRow(Kind.Short, books = next.short(Many).suiting())
        ).filter { it.books.isNotEmpty() }
    }

    /** Those of the reader's genres when there are enough for a row, or else of all. */
    private fun loved(
        best: List<ShelfBook>,
        genres: List<String>,
        suiting: (List<ShelfBook>) -> List<Suggestion>
    ): SuggestionRow {
        val rated = best.filter { it.score != null }
        val wanted = genres.flatMap { listOf(it, broadGenre(it)) }.map { it.lowercase() }.toSet()
        val inGenres = suiting(rated.filter { book -> book.genres().any { it.lowercase() in wanted } })
        return if (inGenres.size >= Enough) {
            SuggestionRow(Kind.LovedInGenres, genres.take(MostNamedGenres).joinToString(), inGenres)
        } else {
            SuggestionRow(Kind.LovedInGenres, books = suiting(rated))
        }
    }

    private fun ShelfBook.suits(genres: List<String>, languages: List<String>) =
        (work.language == null || work.language in languages) &&
            (!looksForChildren(work.author, genres()) || genres.any { Genre.of(it) == Genre.Children })

    private fun ShelfBook.genres(): List<String> = work.genres?.lines().orEmpty()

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
        const val Enough = 4
        const val MostNamedGenres = 3

        /** So many that a row is left when some don't suit the reader. */
        const val Many = 100
        const val MostAlike = 5

        /** Enough to choose well from, and the question stays small. */
        const val MostNamed = 500
    }
}
