package org.bookduet.screen.taste

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.ui.Chips
import org.bookduet.ui.Heading
import org.bookduet.ui.MainButton
import org.bookduet.ui.Page
import org.bookduet.ui.SearchField
import org.bookduet.ui.Side

/** The genres to choose from, and while something is typed what is called so. Every tap counts at once. */
@Composable
fun AddTasteScreen(shown: AddTasteShown, does: AddTasteActions) {
    Page(
        if (shown.text.isBlank()) "G11" else "G13",
        stringResource(R.string.genres_title),
        does::back,
        bottom = { MainButton(stringResource(R.string.liked_done), does::back) }
    ) {
        item(key = "ask") {
            Chips(
                listOf(true, false),
                setOf(shown.liked),
                { stringResource(if (it) R.string.genres_like else R.string.taste_never) },
                does::likes
            )
            SearchField(
                shown.text,
                stringResource(R.string.add_find),
                does::find,
                Modifier.padding(horizontal = Side, vertical = 8.dp)
            )
        }
        shown.groups.forEach { (group, all) ->
            item(key = group) {
                Heading(stringResource(group.title))
                Chips(all, all.filter { it.plain in shown.chosen }.toSet(), { it.name }, does::tap, wrap = true)
            }
        }
    }
}

private val Group.title: Int
    get() = when (this) {
        Group.ReadMost -> R.string.genres_most
        Group.AllGenres -> R.string.genres_all
        Group.AuthorsReadMost -> R.string.genres_authors
        Group.Genres -> R.string.add_genres
        Group.Authors -> R.string.add_authors
        Group.Themes -> R.string.add_themes
    }
