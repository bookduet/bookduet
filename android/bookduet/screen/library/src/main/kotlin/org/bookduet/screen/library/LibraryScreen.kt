package org.bookduet.screen.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.nav.LibraryPart
import org.bookduet.ui.IconAction
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SearchField
import org.bookduet.ui.Side
import org.bookduet.ui.Tabs
import org.bookduet.ui.drawn

private val LibraryPart.drawing
    get() = when (this) {
        LibraryPart.Books -> "B2"
        LibraryPart.Series -> "B8"
        LibraryPart.Authors -> "B9"
        LibraryPart.Lists -> "B10"
    }

/** What the four parts of the library have in common: a search in them, sorting, and the way to the others. */
@Composable
fun LibraryFrame(
    part: LibraryPart,
    text: String,
    onText: (String) -> Unit,
    onSort: () -> Unit,
    onPart: (LibraryPart) -> Unit,
    content: @Composable () -> Unit
) {
    val inside = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Column(Modifier.fillMaxSize().drawn(part.drawing).windowInsetsPadding(inside)) {
        Row(Modifier.padding(start = Side, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(text, stringResource(R.string.search_books), onText, Modifier.weight(1f))
            IconAction(UiR.drawable.ic_filter, stringResource(R.string.sort_and_filter), onSort)
        }
        Tabs(LibraryPart.entries, part, { nameOf(it) }, onPart)
        content()
    }
}

@Composable
private fun nameOf(part: LibraryPart) = stringResource(
    when (part) {
        LibraryPart.Books -> R.string.books
        LibraryPart.Series -> R.string.series
        LibraryPart.Authors -> R.string.authors
        LibraryPart.Lists -> R.string.lists
    }
)
