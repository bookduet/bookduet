package org.bookduet.screen.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import org.bookduet.library.ShelfBook
import org.bookduet.ui.Cover
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.percentText

/** Books by their covers: three beside each other on a phone, more where there is room. */
@Composable
fun BookGrid(
    books: LazyPagingItems<ShelfBook>,
    ticked: Set<Long>,
    taps: BookTaps,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    after: LazyGridScope.() -> Unit = {}
) {
    LazyVerticalGrid(
        GridCells.Adaptive(96.dp),
        modifier.fillMaxSize(),
        state,
        contentPadding = PaddingValues(Side, 12.dp, Side, 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(books.itemCount, key = books.itemKey { it.work.id }) { index ->
            val book = books[index]
            if (book == null) {
                NotReadYet()
            } else {
                LaunchedEffect(book.work.id) { taps.onSeen(book.work) }
                if (ticked.isEmpty()) BookDoor(book, taps) else TickedBook(book, book.work.id in ticked, taps.onTick)
            }
        }
        after()
    }
}

/** Over the whole width of the grid. */
fun LazyGridScope.wideItem(content: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }) { content() }

/** Keeps the place of a book the database hasn't given yet, so that scrolling far doesn't jump. */
@Composable
private fun NotReadYet() = Surface(
    Modifier.fillMaxWidth().aspectRatio(PlaceShape),
    MaterialTheme.shapes.extraSmall,
    MaterialTheme.colorScheme.surfaceContainerHigh
) {}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookDoor(book: ShelfBook, taps: BookTaps) {
    val work = book.work
    Column(
        Modifier.combinedClickable(
            role = Role.Button,
            onLongClickLabel = stringResource(R.string.select),
            onLongClick = { taps.onTick(work.id) },
            onClick = { taps.onOpen(work.id) }
        ),
        Arrangement.spacedBy(4.dp)
    ) {
        Cover(work.title, work.cover, width = null, audio = book.hasAudio)
        SoftText(stateOf(book))
    }
}

/** "2%, saved", "Unread" */
@Composable
private fun stateOf(book: ShelfBook): String {
    val read = percentText(book.reading?.fraction ?: 0.0)
    return when {
        book.finished -> stringResource(R.string.finished)
        !book.started -> stringResource(R.string.unread)
        book.saved -> stringResource(R.string.percent_saved, read)
        else -> read
    }
}

@Composable
private fun TickedBook(book: ShelfBook, ticked: Boolean, onTick: (Long) -> Unit) {
    val line = if (ticked) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null
    Box(
        Modifier.toggleable(ticked, role = Role.Checkbox) { onTick(book.work.id) }
            .then(if (line != null) Modifier.border(line, RoundedCornerShape(4.dp)) else Modifier)
    ) {
        Cover(book.work.title, book.work.cover, width = null)
        Surface(
            Modifier.align(Alignment.TopEnd).padding(4.dp),
            MaterialTheme.shapes.small,
            MaterialTheme.colorScheme.surface
        ) { Checkbox(ticked, onCheckedChange = null, Modifier.padding(4.dp)) }
    }
}

/** A cover and a line of text below it. */
private const val PlaceShape = 0.57f
