package org.bookduet.screen.library

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.NextReads
import org.bookduet.library.Order
import org.bookduet.library.ShelfBook
import org.bookduet.library.Shown
import org.bookduet.server.KnownBook
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.bookduet.store.Tastes
import org.bookduet.store.Work
import org.bookduet.ui.LinkText
import org.bookduet.ui.NumberedRow
import org.bookduet.ui.Page
import org.bookduet.ui.RowCover
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.Tabs
import org.bookduet.ui.numberText

enum class AuthorPart { All, Yours, Audiobooks }

/** [rest] is what our server knows and the reader doesn't have, the best first. */
data class AuthorState(
    val name: String,
    val part: AuthorPart = AuthorPart.All,
    val yours: Int = 0,
    val rest: List<KnownBook> = emptyList(),
    val followed: Boolean = false
) {
    val shownRest: List<KnownBook> get() = when (part) {
        AuthorPart.All -> rest
        AuthorPart.Yours -> emptyList()
        AuthorPart.Audiobooks -> rest.filter { it.audio }
    }
}

/** Someone with a few hundred books here and more elsewhere is still one list: the reader's own are read in pages. */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthorViewModel(
    private val parts: LibraryParts,
    next: NextReads,
    private val tastes: Tastes,
    private val name: String
) : ViewModel() {
    private val part = MutableStateFlow(AuthorPart.All)
    private val yours = parts.shelf.count(Shown(author = name))

    // Looked at again when the reader gets or loses a book.
    private val rest: Flow<List<KnownBook>> = combine(
        parts.advice.author(name).map { it.what.books }.onStart { emit(emptyList()) },
        yours
    ) { known, _ ->
        val had = next.yours(known.map { it.title to it.author })
        known.filterIndexed { index, _ -> index !in had }
            .sortedWith(compareByDescending(nullsFirst<Double>()) { it.score })
    }

    val state: StateFlow<AuthorState> = combine(part, yours, rest, tastes.all()) { part, count, rest, all ->
        AuthorState(name, part, count, rest, all.any { it.liked && it.isThisAuthor() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), AuthorState(name))

    val books: Flow<PagingData<ShelfBook>> = part.map { it == AuthorPart.Audiobooks }
        .flatMapLatest { audio -> parts.shelf.books(Shown(Order.Score, author = name, audio = audio)) }
        .cachedIn(viewModelScope)

    fun show(part: AuthorPart) {
        this.part.value = part
    }

    /** An author one follows is one of the reader's likes: their new books come first in Discover. */
    fun follow(on: Boolean) {
        viewModelScope.launch {
            if (on) {
                tastes.put(Taste(kind = TasteKind.Author, name = name, liked = true))
            } else {
                tastes.delete(TasteKind.Author, name)
            }
        }
    }

    fun seen(work: Work) = parts.scores.wanted(listOf(work))

    private fun Taste.isThisAuthor() = kind == TasteKind.Author && name == this@AuthorViewModel.name
}

data class AuthorTaps(
    val onOpen: (Long) -> Unit,
    val onGet: (KnownBook) -> Unit,
    val onPart: (AuthorPart) -> Unit,
    val onFollow: (Boolean) -> Unit,
    val onSeen: (Work) -> Unit,
    val onBack: () -> Unit
)

/** B11 */
@Composable
fun AuthorScreen(state: AuthorState, books: LazyPagingItems<ShelfBook>, taps: AuthorTaps) {
    Page("B11", state.name.ifBlank { stringResource(R.string.unknown_author) }, taps.onBack) {
        item { Head(state, taps) }
        item { Tabs(AuthorPart.entries, state.part, { nameOf(it) }, taps.onPart) }
        items(books.itemCount, key = books.itemKey { it.work.id }) { index ->
            books[index]?.let { book ->
                LaunchedEffect(book.work.id) { taps.onSeen(book.work) }
                NumberedRow(
                    numberText(index + 1),
                    book.work.title,
                    { taps.onOpen(book.work.id) },
                    book.work.year?.toString(),
                    book.score?.stars,
                    book.score?.ratings ?: 0,
                    { RowCover(book.work.title, book.work.cover) }
                ) { SoftText(stringResource(R.string.yours)) }
            }
        }
        itemsIndexed(state.shownRest, key = { _, book -> book.key }) { index, book ->
            NumberedRow(
                numberText(books.itemCount + index + 1),
                book.title,
                { taps.onGet(book) },
                book.year?.toString(),
                book.score,
                book.ratings,
                { RowCover(book.title, book.cover) }
            ) { LinkText(stringResource(R.string.get), { taps.onGet(book) }) }
        }
    }
}

@Composable
private fun Head(state: AuthorState, taps: AuthorTaps) {
    Row(Modifier.fillMaxWidth().padding(start = Side, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        SoftText(
            if (state.rest.isEmpty()) {
                stringResource(R.string.yours_count, numberText(state.yours))
            } else {
                stringResource(R.string.yours_and_more, numberText(state.yours), numberText(state.rest.size))
            },
            Modifier.weight(1f)
        )
        if (state.name.isNotBlank()) {
            LinkText(
                stringResource(if (state.followed) R.string.following else R.string.follow),
                { taps.onFollow(!state.followed) }
            )
        }
    }
}

@Composable
private fun nameOf(part: AuthorPart) = stringResource(
    when (part) {
        AuthorPart.All -> R.string.all
        AuthorPart.Yours -> R.string.yours
        AuthorPart.Audiobooks -> R.string.audiobooks
    }
)
