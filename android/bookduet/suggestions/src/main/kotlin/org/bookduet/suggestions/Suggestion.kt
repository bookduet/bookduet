package org.bookduet.suggestions

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import org.bookduet.library.FreeBook
import org.bookduet.library.NextReads
import org.bookduet.library.ShelfBook
import org.bookduet.library.history.SaidOfOthers
import org.bookduet.nav.BookRef
import org.bookduet.server.KnownBook
import org.bookduet.server.Suggestions
import org.bookduet.server.toOther
import org.bookduet.store.Other
import org.bookduet.store.Others
import org.bookduet.store.Work
import org.bookduet.store.plainText
import org.bookduet.store.samenessOf
import org.bookduet.store.worthOf

/** A book in one of the lists of Discover, and the reader's own copies when they have it. */
data class Suggestion(val book: KnownBook, val yours: ShelfBook? = null) {
    val cover: String? get() = yours?.work?.cover ?: book.cover
    val score: Double? get() = book.score ?: yours?.score?.stars
    val ratings: Int get() = if (book.score != null) book.ratings else yours?.score?.ratings ?: 0
    /** Where it stands among the best. Null when nobody rated it. */
    val worth: Double? get() = score?.let { worthOf(it, ratings) }
    val same: String get() = sameName(book.title, book.author)

    /** With what else it is called, and what the reader's own copy is. */
    val names: Sequence<String> get() = sequence {
        yield(same)
        yours?.work?.let { yield(sameName(it.title, it.author)) }
        book.names.forEach { yield(sameName(it.title, it.author)) }
    }

    /** For lists, each of which has it once: the reader can have several books that go by one name. */
    val key: String get() = yours?.let { "work ${it.work.id}" } ?: same
    val free: Boolean get() = book.key.startsWith(FreeBook.Free)
}

fun sameName(title: String, author: String) = samenessOf(title, author) ?: plainText(title)

/** One row of Discover. */
data class SuggestionRow(
    val kind: Suggestions.Kind,
    val about: String? = null,
    val books: List<Suggestion>,
    /** For what is suggested because of a book: the reader is still in it. */
    val reading: Boolean = false
) {
    /** Stays the same when its books change, so that a row that was hidden stays hidden. */
    val id: String get() = when (kind) {
        Suggestions.Kind.BecauseOf, Suggestions.Kind.Genre -> "${kind.name} ${about.orEmpty()}"
        else -> kind.name
    }
}

/** A book of the reader's own as the lists have it. */
fun ShelfBook.toSuggestion(because: List<String> = emptyList(), themes: List<String> = emptyList()) =
    Suggestion(work.toKnown(because, themes), this)

private fun Work.toKnown(because: List<String>, themes: List<String>) = KnownBook(
    "work $id", title, author, series, seriesNumber, language, year, cover, score, ratings,
    minutes = minutes, because = because, themes = themes
)

/** What the reader has read, and what they never want to see again, by [Suggestion.names]. */
data class Known(val read: Set<String> = emptySet(), val refused: Set<String> = emptySet()) {
    fun isRead(one: Suggestion) = one.names.any { it in read } || one.yours?.finished == true
    fun isRefused(one: Suggestion) = one.names.any { it in refused } || one.yours?.reading?.notMyTaste == true
}

/** Brings together what the server and the free libraries name and what the phone knows of it. */
@Inject
class BooksAtHand(private val next: NextReads, private val others: Others, said: SaidOfOthers) {

    val known: Flow<Known> = combine(said.read, said.refused) { read, refused -> Known(read.toSet(), refused.toSet()) }
        .distinctUntilChanged()

    suspend fun suggestions(books: List<KnownBook>): List<Suggestion> {
        val yours = next.yoursOnShelf(books.map { it.called })
        return books.mapIndexed { index, book -> Suggestion(book, yours[index]) }
    }

    /** The same for a row or a grid. Sites don't always see that two books are one, and some have no author. */
    suspend fun eachOnce(books: List<KnownBook>): List<Suggestion> = 
        suggestions(books).distinctBy { it.same }.distinctBy { it.key }

    /** Where the page of [one] is. */
    suspend fun open(one: Suggestion): BookRef =
        one.yours?.let { BookRef.Yours(it.work.id) } ?: BookRef.Elsewhere(others.remember(one.toOther()))
}

fun Suggestion.toOther(): Other = book.toOther().copy(free = free)
