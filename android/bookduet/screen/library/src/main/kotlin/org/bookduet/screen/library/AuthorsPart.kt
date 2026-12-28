package org.bookduet.screen.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import org.bookduet.library.AuthorOnShelf
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.R as UiR
import org.bookduet.ui.booksText

/** B9, below its frame. */
@Composable
fun AuthorsPart(read: List<AuthorOnShelf>, all: LazyPagingItems<AuthorOnShelf>, onOpen: (String) -> Unit) {
    LazyVerticalGrid(RowCells, Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        if (read.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Heading(stringResource(R.string.you_read_these)) }
            items(read.size) { AuthorRow(read[it], onOpen) }
            item(span = { GridItemSpan(maxLineSpan) }) { Heading(stringResource(R.string.all_a_to_z)) }
        }
        items(all.itemCount) { index -> all[index]?.let { AuthorRow(it, onOpen) } }
    }
}

@Composable
private fun AuthorRow(author: AuthorOnShelf, onOpen: (String) -> Unit) {
    val books = booksText(author.books)
    GoRow(
        author.name.ifBlank { stringResource(R.string.unknown_author) },
        { onOpen(author.name) },
        text = if (author.read == 0) books else stringResource(R.string.books_and_read, books, readText(author.read)),
        icon = UiR.drawable.ic_person
    )
}
