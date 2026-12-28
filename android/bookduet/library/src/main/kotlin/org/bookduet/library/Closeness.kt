package org.bookduet.library

import kotlin.math.ln
import org.bookduet.library.history.looksForChildren
import org.bookduet.sources.Genre
import org.bookduet.sources.broadGenre
import org.bookduet.store.Work
import org.bookduet.store.Unproven

/** What two books have in common, for the reader to read: the strongest reason. */
sealed interface Common {
    data class Genre(val name: String) : Common
    data class Author(val name: String) : Common
}

/** What the reader thinks, as far as it says which book is close: names in small letters. */
internal data class Liking(
    val liked: Set<String> = emptySet(),
    val never: Set<String> = emptySet(),
    /** Average stars, by the name an author is sorted by. */
    val stars: Map<String, Double> = emptyMap(),
    /** Empty while nothing was read. */
    val languages: Set<String> = emptySet()
)

/**
 * How close an unread book is to one the reader has read. It is a sum of points:
 *
 * - Each shared genre: from 0, when every book has it, to nearly 1, when hardly any other does. "Fiction" says little.
 * - The same author: 1, as much as the rarest genre.
 * - An author or genre the reader likes: 0.5. An author whose books they gave 4 stars or more: 0.25.
 * - What readers think: half of what the book's place among the best ([Work.worth]) lies above one that nobody rated.
 *   Books that many love come first among those equally close, but love alone makes no book close.
 *
 * Left out: authors and genres the reader never wants to see, authors they gave 2 stars or less, languages they don't
 * read, and books for children, unless they like those or this is about one.
 */
internal class Closeness(private val to: Work, private val worth: Map<String, Double>, private val liking: Liking) {

    private val withChildren = to.isForChildren() || liking.liked.any { Genre.of(it) == Genre.Children }

    /** Null when [book] isn't close at all. */
    fun of(book: Work): Pair<Double, Common>? {
        val shared = book.genreList().filter { it in worth }.associateWith(worth::getValue)
        val sameAuthor = book.sortAuthor == to.sortAuthor && book.sortAuthor.isNotEmpty()
        val common = if (sameAuthor) SameAuthor + shared.values.sum() else shared.values.sum()
        if (common < Least || isRefused(book)) return null
        val reason = shared.maxByOrNull { it.value }?.takeIf { !sameAuthor }?.let { Common.Genre(it.key) }
            ?: Common.Author(book.author)
        return common + pointsForTaste(book) + pointsForScore(book) to reason
    }

    private fun isRefused(book: Work): Boolean {
        val stars = liking.stars[book.sortAuthor]
        return book.isOneOf(liking.never) || (stars != null && stars <= Disliked) ||
            (!withChildren && book.isForChildren()) ||
            (book.language != null && liking.languages.isNotEmpty() && book.language !in liking.languages)
    }

    private fun pointsForTaste(book: Work): Double = (if (book.names().any { it in liking.liked }) Liked else 0.0) +
        (if ((liking.stars[book.sortAuthor] ?: 0.0) >= WellRated) RatedWell else 0.0)

    private fun pointsForScore(book: Work): Double =
        book.worth?.let { (it - Unproven) / 2 } ?: 0.0

    private fun Work.names() = (genreList() + author).map { it.lowercase() }

    companion object {
        /** Below this there is only a genre in common that nearly every book has. */
        private const val Least = 0.1
        private const val SameAuthor = 1.0
        private const val Liked = 0.5
        private const val RatedWell = 0.25
        private const val WellRated = 4.0
        private const val Disliked = 2.0

        /** What sharing a genre is worth when [with] of [all] books have it. */
        fun worthOfGenre(with: Int, all: Int): Double =
            if (with <= 0 || all <= 1) 0.0 else ln(all.toDouble() / with) / ln(all.toDouble())
    }
}

internal fun Work.genreList(): List<String> = genres?.lines().orEmpty()

/** Whether the author, a genre or what it is a part of is among [names], which are in small letters. */
fun Work.isOneOf(names: Set<String>): Boolean = names.isNotEmpty() &&
    (genreList() + genreList().map(::broadGenre) + author).any { it.lowercase() in names }

fun Work.isForChildren(): Boolean = looksForChildren(author, genreList())
