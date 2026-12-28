package org.bookduet.suggestions

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.bookduet.server.Suggestions.Kind
import org.bookduet.store.plainText
import org.bookduet.ui.numberText

/** What a row is called. */
@Composable
fun titleOf(row: SuggestionRow): String = when (row.kind) {
    Kind.BecauseOf ->
        stringResource(if (row.reading) R.string.row_reading else R.string.row_finished, row.about.orEmpty())
    Kind.LovedInGenres -> stringResource(if (row.about == null) R.string.row_many else R.string.row_loved)
    Kind.Genre -> stringResource(R.string.row_genre, row.about.orEmpty())
    Kind.Short -> stringResource(R.string.row_short)
    Kind.Pick -> stringResource(R.string.row_pick)
    Kind.NowAsAudio -> stringResource(R.string.row_audio)
    Kind.NewByAuthors -> stringResource(R.string.row_new)
    Kind.FromListInShops -> stringResource(R.string.row_listed)
}

/** What of the reader's taste led to [one]: a book, a theme or its author. Null when only its readers speak for it. */
@Composable
fun reasonFor(one: Suggestion, likedBy: Map<String, Int>): String? {
    val author = one.book.author
    val books = one.book.because.filterNot { plainText(it) == plainText(author) }
    val theme = one.book.themes.firstOrNull()
    return when {
        books.isNotEmpty() && theme != null -> stringResource(R.string.why_book_theme, books.first(), theme)
        books.isNotEmpty() -> stringResource(R.string.why_book, books.first())
        one.book.because.isNotEmpty() -> {
            val count = likedBy[plainText(author)] ?: 0
            if (count == 0) {
                stringResource(R.string.why_author, author)
            } else {
                pluralStringResource(R.plurals.why_author_count, count, numberText(count), author)
            }
        }
        theme != null -> stringResource(R.string.why_theme, theme)
        else -> null
    }
}
