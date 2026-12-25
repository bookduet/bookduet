package org.bookduet.screen.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Order
import org.bookduet.library.Shelf
import org.bookduet.library.Shown
import org.bookduet.library.ShownBooks
import org.bookduet.store.Connected
import org.bookduet.store.Connections
import org.bookduet.ui.Chips
import org.bookduet.ui.Heading
import org.bookduet.ui.MainButton
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.numberText

data class SortState(val shown: Shown, val count: Int, val sources: List<Connected>)

@OptIn(ExperimentalCoroutinesApi::class)
class SortViewModel(private val books: ShownBooks, shelf: Shelf, connections: Connections) : ViewModel() {
    /** With what the reader looks for: the button leads back to those books. */
    private val count = combine(books.shown, books.text) { shown, text -> shown.copy(text = text) }
        .flatMapLatest(shelf::count)

    val state: StateFlow<SortState?> =
        combine(books.shown, count, connections.all(), ::SortState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    fun change(how: (Shown) -> Shown) {
        viewModelScope.launch { books.change(how) }
    }
}

private enum class Filter { Unread, Finished, HasAudiobook, NotMyTaste }

/** B7. What is chosen counts at once; the button only leads back to the books. */
@Composable
fun SortAndFilter(state: SortState, onChange: ((Shown) -> Shown) -> Unit, onShow: () -> Unit) {
    val shown = state.shown
    SheetContent("B7", stringResource(R.string.sort_and_filter)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Heading(stringResource(R.string.sort_by))
            Chips(
                Order.entries,
                setOf(shown.order),
                { nameOf(it) },
                { onChange { s -> s.copy(order = it) } },
                wrap = true
            )
            Heading(stringResource(R.string.show))
            Chips(Filter.entries, filtersOf(shown), { nameOf(it) }, { onChange { s -> s.with(it) } }, wrap = true)
            Heading(stringResource(R.string.from))
            Chips(
                listOf(null) + state.sources,
                if (shown.sources.isEmpty()) setOf(null) else state.sources.filter { it.id in shown.sources }.toSet(),
                { it?.name ?: stringResource(R.string.all_sources) },
                { onChange { s -> s.from(it?.id) } },
                wrap = true
            )
        }
        MainButton(
            pluralStringResource(R.plurals.show_books, state.count, numberText(state.count)),
            onShow,
            Modifier.padding(horizontal = Side, vertical = 12.dp)
        )
    }
}

private fun filtersOf(shown: Shown): Set<Filter> = listOfNotNull(
    Filter.Unread.takeIf { shown.unread },
    Filter.Finished.takeIf { shown.finished },
    Filter.HasAudiobook.takeIf { shown.audio },
    Filter.NotMyTaste.takeIf { shown.notMyTaste }
).toSet()

private fun Shown.with(filter: Filter) = when (filter) {
    Filter.Unread -> copy(unread = !unread)
    Filter.Finished -> copy(finished = !finished)
    Filter.HasAudiobook -> copy(audio = !audio)
    Filter.NotMyTaste -> copy(notMyTaste = !notMyTaste)
}

/** One source more or less; null for all of them. */
private fun Shown.from(source: String?) = copy(
    sources = when (source) {
        null -> emptySet()
        in sources -> sources - source
        else -> sources + source
    }
)

@Composable
private fun nameOf(order: Order) = stringResource(
    when (order) {
        Order.Opened -> R.string.by_opened
        Order.Title -> R.string.by_title
        Order.Author -> R.string.by_author
        Order.Score -> R.string.by_score
        Order.Added -> R.string.by_added
    }
)

@Composable
private fun nameOf(filter: Filter) = stringResource(
    when (filter) {
        Filter.Unread -> R.string.unread
        Filter.Finished -> R.string.finished
        Filter.HasAudiobook -> R.string.has_audiobook
        Filter.NotMyTaste -> R.string.not_my_taste
    }
)
