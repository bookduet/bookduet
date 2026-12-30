package org.bookduet.screen.discover

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import org.bookduet.nav.To
import org.bookduet.server.BestAsked.Order
import org.bookduet.suggestions.Suggestion
import org.bookduet.suggestions.SuggestionRow
import org.bookduet.suggestions.titleOf
import org.bookduet.ui.Chips
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.NumberedRow
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.RowCover
import org.bookduet.ui.SoftText
import org.bookduet.ui.numberText
import org.bookduet.ui.scoreText

data class BestState(
    val genre: String?,
    val order: Order = Order.Loved,
    /** Without a server, and not by the reader's own wish. */
    val onlyYours: Boolean = false,
    /** Asked for from among the reader's own books. */
    val yours: Boolean = false,
    /** Not when nobody can say which are the best. */
    val ranked: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class)
class BestModel(lists: BestLists, private val filter: KeptFilter, genre: String?, yours: Boolean = false) :
    ViewModel() {
    init {
        filter.order.value = Order.Loved
    }

    private val ask = combine(filter.order, filter.now) { order, now ->
        BestAsk(genre, order, if (yours) now.copy(yours = true) else now)
    }.distinctUntilChanged()

    val state: StateFlow<BestState> =
        combine(
            filter.order,
            ask.flatMapLatest(lists::isOnlyYours),
            ask.flatMapLatest(lists::isRanked)
        ) { order, own, ranked -> BestState(genre, order, own, yours, ranked) }
            .stateIn(viewModelScope, whileShown, BestState(genre, yours = yours))

    /** Cached twice: the pages, which can be asked for once, and the list, so that it is there when one comes back. */
    val books: Flow<PagingData<Suggestion>> =
        lists.wanted(ask.flatMapLatest(lists::books).cachedIn(viewModelScope), filter.now).cachedIn(viewModelScope)

    fun show(order: Order) {
        filter.order.value = order
    }
}

/** C3 */
@Composable
internal fun BestScreen(
    state: BestState,
    books: LazyPagingItems<Suggestion>,
    onOrder: (Order) -> Unit,
    onOpen: (Suggestion) -> Unit,
    go: (To) -> Unit,
    onBack: () -> Unit
) {
    // The server can also be silent, and then none has a score.
    val ranked = state.ranked && (books.itemCount == 0 || books.itemSnapshotList.items.any { it.score != null })
    // The first of the list are enough to see the rule by.
    val example = if (state.order == Order.Loved) lowerDespiteScore(books.itemSnapshotList.items.take(Page)) else null
    Page("C3", bestOf(state.genre, ranked), onBack, actions = { FilterAction(state.genre, go) }) {
        if (ranked) item(key = "orders") { Chips(Order.entries, setOf(state.order), { nameOf(it) }, onOrder) }
        val own = if (state.yours) R.string.best_only_yours else R.string.best_yours.takeIf { state.onlyYours }
        if (own != null) item(key = "yours") { Note(stringResource(own)) }
        items(books.itemCount, key = books.itemKey { "book ${it.key}" }) { index ->
            books[index]?.let { one ->
                Column {
                    BestRow((index + 1).takeIf { ranked && one.score != null }, one, onOpen)
                    if (index == example) Note(stringResource(R.string.ranks_lower))
                }
            }
        }
        whatFollows(books)
    }
}

@Composable
private fun bestOf(genre: String?, ranked: Boolean) = when {
    !ranked -> genre ?: stringResource(R.string.free_books)
    genre == null -> stringResource(R.string.best_books)
    else -> stringResource(R.string.best_of, genre.replaceFirstChar(Char::lowercase))
}

/** What stands after the books that are there: more to come, a server that is silent, or that none fits. */
private fun LazyListScope.whatFollows(books: LazyPagingItems<Suggestion>) {
    val loading = books.loadState.refresh
    when {
        loading is LoadState.Loading && books.itemCount == 0 -> item(key = "waiting") { Waiting() }
        books.loadState.append is LoadState.Loading -> item(key = "waiting") { Waiting() }
        loading is LoadState.Error || books.loadState.append is LoadState.Error ->
            item(key = "silent") { Silent(books::retry) }
        loading is LoadState.NotLoading && books.itemCount == 0 && books.loadState.append.endOfPaginationReached ->
            item(key = "none") { NoneFits() }
    }
}

/** Every book of one row of Discover, for who wants to see them all at once. */
@Composable
internal fun WholeRow(row: SuggestionRow?, onOpen: (Suggestion) -> Unit, onBack: () -> Unit) =
    Page("C3", row?.let { titleOf(it) }.orEmpty(), onBack) {
        itemsIndexed(
            row?.books.orEmpty(),
            key = { _, one -> one.key }
        ) { index, one -> BestRow(index + 1, one, onOpen) }
    }

/** Without a [number] nobody has said yet how good it is. */
@Composable
internal fun BestRow(
    number: Int?,
    one: Suggestion,
    onOpen: (Suggestion) -> Unit,
    onHold: ((Suggestion) -> Unit)? = null
) = NumberedRow(
    number?.let { numberText(it) },
    one.book.title,
    { onOpen(one) },
    one.book.author,
    one.score,
    one.ratings,
    { RowCover(one.book.title, one.cover) },
    onHold?.let { { it(one) } }
) {
    if (one.yours != null) {
        SoftText(stringResource(R.string.yours))
    } else {
        LinkText(stringResource(R.string.get), { onOpen(one) })
    }
}

@Composable
internal fun FilterAction(genre: String?, go: (To) -> Unit) =
    IconAction(UiR.drawable.ic_filter, stringResource(R.string.sort_and_filter), { go(To.Filter(genre)) })

@Composable
internal fun Silent(onAgain: () -> Unit, modifier: Modifier = Modifier) = Column(modifier) {
    Note(stringResource(R.string.server_silent))
    LinkText(stringResource(R.string.try_again), onAgain, Modifier.padding(start = 8.dp))
}

@Composable
internal fun NoneFits() = Column {
    Heading(stringResource(R.string.best_none))
    Note(stringResource(R.string.best_none_text))
}

/** The first that is below one of the same score, which many more have read: it could look like a mistake. */
internal fun lowerDespiteScore(books: List<Suggestion>): Int? = books.withIndex().firstOrNull { (index, one) ->
    one.score != null && books.take(index).any { above ->
        above.score?.let(::scoreText) == scoreText(one.score!!) && above.ratings > one.ratings * FarFewer
    }
}?.index

private const val FarFewer = 10
private const val Page = 100

@Composable
private fun nameOf(order: Order) = stringResource(
    when (order) {
        Order.Loved -> R.string.loved_by_many
        Order.Highest -> R.string.highest_rated
        Order.Gems -> R.string.hidden_gems
    }
)
