package org.bookduet.screen.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import kotlinx.coroutines.flow.takeWhile
import org.bookduet.library.ShelfBook
import org.bookduet.nav.CoverBar
import org.bookduet.ui.ActionRow
import org.bookduet.ui.IconAction
import org.bookduet.ui.LinkText
import org.bookduet.ui.R as UiR
import org.bookduet.ui.besideCutoutAndBars
import org.bookduet.ui.drawn
import org.bookduet.ui.numberText
import org.bookduet.ui.sizeText

/** From here on the actions stand beside the books and not below them. */
private val SideBySide = 700.dp

/** How much of the height the actions may take before they scroll. */
private const val MostHeight = 0.55f

/** B4: the library while books are ticked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectScreen(
    books: LazyPagingItems<ShelfBook>,
    ticked: Set<Long>,
    toSave: ToSave,
    grid: LazyGridState,
    taps: BookTaps,
    actions: SelectTaps
) {
    CoverBar()
    BackHandler(onBack = actions.onClose)
    KeepInSight(books, ticked, grid)
    Column(Modifier.fillMaxSize().drawn("B4")) {
        TopAppBar(
            title = {
                Text(
                    pluralStringResource(R.plurals.selected, ticked.size, numberText(ticked.size)),
                    Modifier.semantics { heading() }
                )
            },
            navigationIcon = { IconAction(UiR.drawable.ic_close, stringResource(R.string.close), actions.onClose) },
            actions = { LinkText(stringResource(R.string.all), actions.onAll) }
        )
        BoxWithConstraints(Modifier.weight(1f)) {
            val most = maxHeight * MostHeight
            if (maxWidth >= SideBySide) {
                Row {
                    BookGrid(books, ticked, taps, Modifier.weight(1f), grid)
                    Panel(toSave, actions, Modifier.width(340.dp).fillMaxHeight())
                }
            } else {
                Column {
                    BookGrid(books, ticked, taps, Modifier.weight(1f), grid)
                    Panel(toSave, actions, Modifier.fillMaxWidth().heightIn(max = most))
                }
            }
        }
    }
}

/** The actions take room from the books, which may push away the one that was just ticked. */
@Composable
private fun KeepInSight(books: LazyPagingItems<ShelfBook>, ticked: Set<Long>, grid: LazyGridState) {
    val now by rememberUpdatedState(ticked)
    LaunchedEffect(grid) {
        val first = now
        val book = first.singleOrNull() ?: return@LaunchedEffect
        // Until the reader goes on ticking.
        snapshotFlow { grid.layoutInfo.viewportSize.takeIf { now == first } }.takeWhile { it != null }.collect {
            val shown = grid.layoutInfo.visibleItemsInfo.find { it.key == book }
            if (shown == null) {
                val index = books.itemSnapshotList.indexOfFirst { it?.work?.id == book }
                if (index >= 0) grid.scrollToItem(index)
            } else {
                val hidden = shown.offset.y + shown.size.height - grid.layoutInfo.viewportEndOffset
                if (hidden > 0) grid.scrollBy(hidden.toFloat())
            }
        }
    }
}

@Composable
private fun Panel(toSave: ToSave, actions: SelectTaps, modifier: Modifier) {
    Surface(modifier, MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).besideCutoutAndBars().padding(vertical = 8.dp)) {
            ActionRow(
                stringResource(R.string.save_here),
                actions.onSave,
                text = textOf(toSave),
                icon = UiR.drawable.ic_download
            )
            ActionRow(stringResource(R.string.add_to_list), actions.onAddToList, icon = UiR.drawable.ic_bookmark)
            ActionRow(stringResource(R.string.mark_finished), actions.onFinish, icon = UiR.drawable.ic_check)
            ActionRow(
                stringResource(R.string.not_my_taste),
                actions.onRefuse,
                text = stringResource(R.string.not_my_taste_text),
                icon = UiR.drawable.ic_person
            )
        }
    }
}

@Composable
private fun textOf(toSave: ToSave): String {
    val what = when {
        toSave.books && toSave.audio -> R.string.save_both
        toSave.books -> R.string.save_books
        toSave.audio -> R.string.save_audio
        else -> return stringResource(R.string.saved_already)
    }
    return stringResource(what, sizeText(toSave.bytes))
}
