package org.bookduet.screen.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.ShelfBook
import org.bookduet.library.Shown
import org.bookduet.library.Undo
import org.bookduet.store.BookList
import org.bookduet.store.Other
import org.bookduet.store.Work
import org.bookduet.ui.Cover
import org.bookduet.ui.EmptyScreen
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.TopBar
import org.bookduet.ui.drawn

data class ListState(val list: BookList, val others: List<Other>)

/** One of the reader's lists, in the order they last chose for the library. */
@OptIn(ExperimentalCoroutinesApi::class)
class ListViewModel(private val parts: LibraryParts, private val list: Long) : ViewModel() {
    /** Null until the database has answered, and once the list is deleted. */
    val state: StateFlow<ListState?> = combine(parts.lists.all, parts.lists.othersOn(list)) { all, others ->
        all.find { it.list.id == list }?.let { ListState(it.list, others) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    val books: Flow<PagingData<ShelfBook>> = parts.shown.shown.map { it.order }.distinctUntilChanged()
        .flatMapLatest { parts.shelf.books(Shown(it, list = list)) }.cachedIn(viewModelScope)

    fun rename(name: String) {
        viewModelScope.launch { parts.lists.rename(list, name) }
    }

    suspend fun delete(): Undo = parts.lists.delete(list)

    fun seen(work: Work) = parts.scores.wanted(listOf(work))
}

/** What can be done with the list itself. */
data class ListTaps(
    val onOther: (Long) -> Unit,
    val onRename: (String) -> Unit,
    val onDelete: () -> Unit,
    val onBack: () -> Unit
)

@Composable
fun ListScreen(state: ListState, books: LazyPagingItems<ShelfBook>, taps: BookTaps, listTaps: ListTaps) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = listTaps.onBack)
    // The library's own screen, with a list for all books.
    Column(Modifier.fillMaxSize().drawn("B2")) {
        TopBar(nameOf(state.list), listTaps.onBack) {
            if (!state.list.wanted) ListMenu({ renaming = true }, listTaps.onDelete)
        }
        if (renaming) {
            NameField(state.list.name, {
                listTaps.onRename(it)
                renaming = false
            })
        }
        if (books.itemCount == 0 && state.others.isEmpty() && books.loadState.refresh is LoadState.NotLoading) {
            EmptyScreen(
                UiR.drawable.ic_bookmark,
                stringResource(R.string.empty_list),
                stringResource(R.string.empty_list_text)
            )
        } else {
            BookGrid(books, emptySet(), taps) {
                if (state.others.isNotEmpty()) wideItem {
                    Heading(
                        stringResource(R.string.not_yours_yet),
                        Modifier.intoMargins()
                    )
                }
                items(
                    state.others,
                    span = { GridItemSpan(maxLineSpan) }
                ) { other ->
                    PlainRow(
                        other.title,
                        Modifier.intoMargins().clickable { listTaps.onOther(other.id) },
                        text = other.author,
                        start = { Cover(other.title, other.cover, width = 48.dp) }
                    )
                }
            }
        }
    }
}

/** The grid keeps a margin for its covers, and rows bring their own. */
private fun Modifier.intoMargins() = layout { row, room ->
    val margin = Side.roundToPx()
    val placed = row.measure(Constraints.fixedWidth(room.maxWidth + 2 * margin))
    layout(room.maxWidth, placed.height) { placed.place(-margin, 0) }
}

@Composable
private fun ListMenu(onRename: () -> Unit, onDelete: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        IconAction(UiR.drawable.ic_dots, stringResource(R.string.list_options), { open = true })
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.rename)) }, {
                open = false
                onRename()
            })
            DropdownMenuItem({ Text(stringResource(R.string.delete_list)) }, {
                open = false
                onDelete()
            })
        }
    }
}
