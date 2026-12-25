package org.bookduet.screen.taste

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Undo
import org.bookduet.library.history.Histories
import org.bookduet.library.history.KeptOutBooks
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.store.KeptOut
import org.bookduet.store.KeptOutRow
import org.bookduet.store.Other
import org.bookduet.store.Others
import org.bookduet.store.PastBooks
import org.bookduet.store.PastGroup
import org.bookduet.store.wordsToFind
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SearchField
import org.bookduet.ui.Side

/** How many are kept out, how many of these were never opened, and whether those were bought. */
data class KeptOutShown(val all: Int, val neverOpened: Int, val bought: Boolean, val hiddenRows: Int = 0)

@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class KeptOutModel(
    private val books: PastBooks,
    private val back: KeptOutBooks,
    private val others: Others,
    private val hidden: HiddenRows,
    histories: Histories
) : ViewModel() {
    val text = MutableStateFlow("")
    val openAuthor = MutableStateFlow<String?>(null)
    val neverOpenedIsOpen = MutableStateFlow(false)

    val shown: StateFlow<KeptOutShown?> =
        combine(
            books.keptOutCount(),
            books.neverOpenedCount(),
            books.imports(),
            hidden.count
        ) { all, never, imports, rows ->
            KeptOutShown(all, never, imports.any { histories.buys(it.from.format) }, rows)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), null)

    /** An author with all of their books, or one book. */
    val rows: Flow<PagingData<KeptOutRow>> = text.flatMapLatest { typed ->
        val (a, b, c) = wordsToFind(typed)
        Pager(Pages) { books.keptOut(a, b, c) }.flow
    }.cachedIn(viewModelScope)

    val opened: StateFlow<List<KeptOut>> = openAuthor
        .flatMapLatest { author -> author?.let(books::keptOutBy) ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), emptyList())

    val neverOpened: Flow<PagingData<KeptOut>> = combine(
        text,
        neverOpenedIsOpen,
        ::Pair
    ).flatMapLatest { (typed, open) ->
        val (a, b, c) = wordsToFind(typed)
        if (open || typed.isNotBlank()) Pager(Pages) { books.neverOpened(a, b, c) }.flow else flowOf(PagingData.empty())
    }.cachedIn(viewModelScope)

    fun bringBack(what: suspend KeptOutBooks.() -> Undo, then: (Undo) -> Unit) {
        viewModelScope.launch { then(back.what()) }
    }

    fun bringBackRows(then: (Undo) -> Unit) {
        viewModelScope.launch { then(hidden.bringBack()) }
    }

    /** The page of a book, which may be one the reader only has in a history. */
    fun open(book: KeptOut, go: (To) -> Unit) {
        viewModelScope.launch {
            val ref = book.work?.let { BookRef.Yours(it) } ?: BookRef.Elsewhere(
                book.key?.let { books.known(it) }?.id
                    ?: others.remember(Other(key = "past:${book.same}", title = book.title, author = book.author))
            )
            go(To.Book(ref))
        }
    }
}

/** What one can do on G6. */
interface KeptOutActions {
    fun find(text: String)
    fun openAuthor(row: KeptOutRow)
    fun openNeverOpened()
    fun open(book: KeptOut)
    fun bringBack(book: KeptOut)
    fun bringBackAuthor(author: String)
    fun bringBackNeverOpened()
    fun bringBackRows()
    fun back()
}

@Composable
fun KeptOutScreen(
    shown: KeptOutShown,
    rows: LazyPagingItems<KeptOutRow>,
    text: String,
    opened: Pair<String?, List<KeptOut>>,
    neverOpened: LazyPagingItems<KeptOut>,
    does: KeptOutActions
) {
    Page("G6", stringResource(R.string.taste_not_mine_title), does::back) {
        if (shown.hiddenRows > 0) item(key = "rows") { HiddenRowsRow(shown.hiddenRows, does::bringBackRows) }
        if (shown.all == 0) {
            item { NothingKeptOut(isEmpty = shown.hiddenRows == 0) }
            return@Page
        }
        item {
            Note(pluralStringResource(R.plurals.out_about, shown.all, shown.all))
            SearchField(
                text,
                stringResource(R.string.out_find),
                does::find,
                Modifier.padding(horizontal = Side, vertical = 8.dp)
            )
        }
        items(rows.itemCount, rows.itemKey { "${it.author} ${it.same}" }) { index ->
            rows[index]?.let { OneRow(it, opened, does) }
        }
        // Not before what is over it, which would push it away from under a finger.
        val loaded = rows.itemCount > 0 || rows.isNothing
        if (loaded && shown.neverOpened > 0 && text.isBlank()) {
            item(key = "never opened") {
                PlainRow(
                    stringResource(if (shown.bought) R.string.counts_unopened else R.string.counts_unread),
                    Modifier.clickable(role = Role.Button, onClick = does::openNeverOpened),
                    text = books(shown.neverOpened)
                ) { LinkText(stringResource(R.string.out_back), does::bringBackNeverOpened) }
            }
        }
        items(neverOpened.itemCount, neverOpened.itemKey { "never ${it.same}" }) { index ->
            neverOpened[index]?.let { OneBook(it, does, Modifier.padding(start = 28.dp)) }
        }
        if (rows.isNothing && neverOpened.isNothing && text.isNotBlank()) {
            item { Note(stringResource(R.string.counts_nothing)) }
        }
    }
}

/** One book, or an author with those of theirs when it is the [opened] one. */
@Composable
private fun OneRow(row: KeptOutRow, opened: Pair<String?, List<KeptOut>>, does: KeptOutActions) {
    if (row.books == 1) return OneBook(row.toBook(), does)
    Column(Modifier.animateContentSize()) {
        PlainRow(
            row.author,
            Modifier.clickable(role = Role.Button) { does.openAuthor(row) },
            text = books(row.books)
        ) { LinkText(stringResource(R.string.out_back), { does.bringBackAuthor(row.author) }) }
        if (row.author == opened.first) {
            ManyOf(opened.second) { OneBook(it, does, Modifier.padding(start = 28.dp), ofAuthor = true) }
        }
    }
}

/** [isEmpty] when there isn't even a hidden row. */
@Composable
private fun NothingKeptOut(isEmpty: Boolean) = Column {
    if (isEmpty) Heading(stringResource(R.string.out_none))
    Note(stringResource(R.string.out_none_text))
}

@Composable
private fun OneBook(book: KeptOut, does: KeptOutActions, modifier: Modifier = Modifier, ofAuthor: Boolean = false) =
    PlainRow(
        book.title,
        modifier.clickable(role = Role.Button) { does.open(book) },
        text = book.author.takeIf { it.isNotEmpty() && !ofAuthor }
    ) {
        LinkText(stringResource(R.string.out_back), { does.bringBack(book) })
        Icon(painterResource(UiR.drawable.ic_forward), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }

private fun KeptOutRow.toBook() = KeptOut(past, work, title, author, same, key, PastGroup.Read)
