package org.bookduet.screen.discover

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.bookduet.server.Suggestions.Kind
import org.bookduet.suggestions.Suggestion
import org.bookduet.suggestions.SuggestionRow
import org.bookduet.ui.numberText

/** How its books were chosen. */
@Composable
internal fun aboutOf(row: SuggestionRow): String {
    val about = row.about.orEmpty()
    return when (row.kind) {
        Kind.BecauseOf -> stringResource(R.string.about_because, about)
        Kind.LovedInGenres ->
            if (about.isEmpty()) stringResource(
                R.string.about_loved_all
            ) else stringResource(R.string.about_loved, about)
        Kind.Genre -> stringResource(R.string.about_genre, about)
        Kind.Short -> stringResource(R.string.about_short)
        Kind.Pick -> stringResource(R.string.about_pick)
        Kind.NowAsAudio -> stringResource(R.string.about_audio)
        Kind.NewByAuthors -> stringResource(R.string.about_new)
        Kind.FromListInShops -> stringResource(R.string.about_listed)
    }
}

/** What its readers say of [one]. Null when nobody rated it. */
@Composable
internal fun crowdOf(one: Suggestion): String? {
    val score = one.score?.takeIf { one.ratings > 0 } ?: return null
    val said = if (score >= Good) R.plurals.why_liked else R.plurals.why_rated
    return pluralStringResource(said, one.ratings, numberText(one.ratings))
}

/** From here on most of those who rated a book gave it four or five stars. */
private const val Good = 4.0
