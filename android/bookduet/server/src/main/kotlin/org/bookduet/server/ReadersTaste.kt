package org.bookduet.server

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.bookduet.store.Hidden
import org.bookduet.store.PastBooks
import org.bookduet.store.PastSignal
import org.bookduet.store.SettingRows
import org.bookduet.store.TasteKind
import org.bookduet.store.Tastes

/** Gathers what the phone knows of the reader's taste into the question [Advice.suggestions] takes. */
@Inject
class ReadersTaste(private val tastes: Tastes, private val books: PastBooks, private val settings: SettingRows) {

    /** [among] only when the suggestions are to be from the reader's own books. */
    suspend fun asked(country: String, languages: List<String>, among: List<BookName>? = null): SuggestionsAsked =
        withContext(Dispatchers.Default) { 
            SuggestionsAsked(taste(), country, languages, among?.take(MostNamed)?.map { it.short() })
        }

    private suspend fun taste(): TasteSent {
        val chosen = settings.all().first().associate { it.name to it.value }
        // Themes and authors are liked in the same way as genres: the server tells them apart by itself.
        val (likes, never) = tastes.all().first().sortedBy { Order.indexOf(it.kind) }.partition { it.liked }
        return TasteSent(
            words = chosen[Words].orEmpty(),
            likes = likes.map { it.name },
            never = never.map { it.name },
            popular = chosen[Popular]?.toIntOrNull() ?: PopularAtFirst,
            past = past(),
            hidden = (hiddenBooks() + books.keptOutKeys()).distinct().take(MostNamed)
        )
    }

    /** The latest first. */
    private suspend fun hiddenBooks() =
        tastes.hidden().first().filter { it.kind != Hidden.Row }.sortedByDescending { it.at }.map { it.key }

    /** Each book once, what the reader said of it here before what a history says. The strongest signs first. */
    private suspend fun past(): List<PastSent> =
        (books.ownSignals() + books.pastSignals()).groupBy { it.same }.values.map(::together)
            .sortedWith(compareByDescending<PastSent> { it.stars != null }.thenByDescending { it.at ?: 0 })
            .take(MostSent)

    private fun together(same: List<PastSignal>): PastSent {
        val first = same.first()
        return PastSent(
            BookName(
                first.title,
                first.author,
                isbn = same.firstNotNullOfOrNull { it.isbn },
                language = same.firstNotNullOfOrNull { it.language },
                key = same.firstNotNullOfOrNull { it.key }
            ).short(),
            stars = same.firstNotNullOfOrNull { it.stars },
            finished = same.any { it.finished },
            at = same.mapNotNull { it.at }.maxOrNull()
        )
    }

    /** The server refuses a whole question for one name that is longer than any real one. */
    private fun BookName.short(): BookName {
        fun String?.code() = this?.takeIf { it.length <= LongestCode }
        return BookName(title.take(LongestName), author.take(LongestName), isbn.code(), language.code(), key.code())
    }

    companion object {
        /** Settings: what the reader wrote in their own words, and [TasteSent.popular]. */
        const val Words = "taste.words"
        const val Popular = "taste.popular"
        const val PopularAtFirst = 2

        /** Enough to know a reader by. The question is also what its last answer is kept under, so it stays small. */
        private const val MostSent = 500
        private const val MostNamed = 1_000
        private const val LongestName = 500
        private const val LongestCode = 40
        private val Order = listOf(TasteKind.Genre, TasteKind.Author, TasteKind.Theme)
    }
}
