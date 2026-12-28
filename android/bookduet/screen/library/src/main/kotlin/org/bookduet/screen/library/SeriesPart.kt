package org.bookduet.screen.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import org.bookduet.library.SeriesOnShelf
import org.bookduet.ui.Cover
import org.bookduet.ui.EmptyScreen
import org.bookduet.ui.ProgressLine
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.numberText

/** Rows as wide as a phone, two or more beside each other where there is room. */
internal val RowCells = GridCells.Adaptive(320.dp)

/** B8, below its frame. */
@Composable
fun SeriesPart(
    all: LazyPagingItems<SeriesOnShelf>,
    sizeOf: suspend (SeriesOnShelf) -> Int?,
    onOpen: (SeriesOnShelf) -> Unit
) {
    if (all.itemCount == 0 && all.loadState.refresh is LoadState.NotLoading) {
        EmptyScreen(
            UiR.drawable.ic_library,
            stringResource(R.string.no_series),
            stringResource(R.string.no_series_text)
        )
        return
    }
    LazyVerticalGrid(RowCells, Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(all.itemCount) { index -> all[index]?.let { SeriesRow(it, sizeOf, onOpen) } }
    }
}

@Composable
internal fun readText(count: Int) =
    if (count == 0) stringResource(R.string.none_read) else stringResource(R.string.so_many_read, numberText(count))

@Composable
private fun SeriesRow(series: SeriesOnShelf, sizeOf: suspend (SeriesOnShelf) -> Int?, onOpen: (SeriesOnShelf) -> Unit) {
    val known by produceState<Int?>(null, series.name, series.author) { value = sizeOf(series) }
    val total = maxOf(known ?: 0, series.yours)
    val text = if (series.yours == total) {
        stringResource(R.string.you_have_all_read, numberText(total), readText(series.read))
    } else {
        stringResource(R.string.you_have_some_read, numberText(series.yours), numberText(total), readText(series.read))
    }
    val said = series.name + " " + text
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(series) }
            .semantics { contentDescription = said }
            .padding(horizontal = Side, vertical = 8.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically
    ) {
        Cover(series.face?.title ?: series.name, series.face?.cover, width = 64.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            Text(series.name, style = MaterialTheme.typography.titleMedium)
            SoftText(text)
            ProgressLine(series.read.toFloat() / total)
        }
        Icon(painterResource(UiR.drawable.ic_forward), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
