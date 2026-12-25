package org.bookduet.screen.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import org.bookduet.library.AuthorOnShelf
import org.bookduet.ui.GoRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.numberText

@Composable
internal fun booksText(count: Int) = pluralStringResource(R.plurals.books, count, numberText(count))

/** B9, below its frame. */
@Composable
fun AuthorsPart(all: LazyPagingItems<AuthorOnShelf>, onOpen: (String) -> Unit) {
    LazyVerticalGrid(RowCells, Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(all.itemCount) { index ->
            all[index]?.let { author ->
                GoRow(
                    author.name.ifBlank { stringResource(R.string.unknown_author) },
                    { onOpen(author.name) },
                    text = booksText(author.books),
                    icon = UiR.drawable.ic_person
                )
            }
        }
    }
}
