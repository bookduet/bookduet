package org.bookduet.screen.taste

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.history.Histories
import org.bookduet.store.Match
import org.bookduet.store.Others
import org.bookduet.store.Past
import org.bookduet.store.PastBooks
import org.bookduet.store.PastMatch
import org.bookduet.ui.Card
import org.bookduet.ui.Cover
import org.bookduet.ui.Heading
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.RadioRow
import org.bookduet.ui.SearchField
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText

/** The book we weren't sure of, what it may be, and how many there are. */
data class UnsureShown(val book: Past, val perhaps: BookToPick?, val left: Int)

@AssistedInject
class UnsureModel(
    @Assisted private val import: Long,
    private val books: PastBooks,
    private val others: Others,
    private val picking: PickBook,
    private val histories: Histories,
    private val app: CoroutineScope
) : ViewModel() {

    /** Null while looking; [left] is 0 when there is nothing more to ask. */
    val shown: StateFlow<Next?> = combine(
        books.nextUnsure(import),
        books.outcome(import).map { it.unsure }
    ) { past, left ->
        Next(past?.let { UnsureShown(it, picking.of(it.work, it.key), maxOf(left, 1)) })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), null)

    class Next(val shown: UnsureShown?)

    fun find(text: String): Flow<List<BookToPick>> = picking.find(text)

    /** It is [book], or stays as the file has it when null. */
    fun answer(past: Past, book: BookToPick?) {
        viewModelScope.launch {
            book?.other?.let { others.remember(it) }
            books.setMatches(
                listOf(
                    PastMatch(
                        id = past.id,
                        match = if (book == null) Match.Refused else Match.Found,
                        work = book?.work,
                        key = book?.other?.key ?: past.key.takeIf { book != null && book.work == past.work }
                    )
                )
            )
            // One's own book learns now when it was finished, unless what counts is still being chosen.
            if (books.brought(import).first()?.done == true) app.launch { histories.use(import) }
        }
    }

    @AssistedFactory
    fun interface Factory {
        fun of(import: Long): UnsureModel
    }
}

@Composable
fun UnsureScreen(
    shown: UnsureShown,
    find: (String) -> Flow<List<BookToPick>>,
    onAnswer: (BookToPick?) -> Unit,
    onBack: () -> Unit
) {
    var other by rememberSaveable(shown.book.id) { mutableStateOf(false) }
    var searching by rememberSaveable(shown.book.id) { mutableStateOf(false) }
    // A book found by searching can't be kept over a restart, and needn't be: the search is one tap away.
    var found by remember(shown.book.id) { mutableStateOf<BookToPick?>(null) }
    val chosen = if (other) found else shown.perhaps
    Page(
        "G5",
        pluralStringResource(R.plurals.unsure_title, shown.left, shown.left),
        onBack,
        bottom = {
            MainButton(stringResource(R.string.unsure_yes), { onAnswer(chosen) }, enabled = chosen != null)
            SoftButton(stringResource(R.string.unsure_skip), { onAnswer(null) })
        }
    ) {
        item {
            Note(stringResource(R.string.unsure_about))
            Heading(stringResource(R.string.unsure_from))
            Card(Modifier.padding(horizontal = Side, vertical = 4.dp)) {
                Text(
                    if (shown.book.author.isEmpty()) {
                        shown.book.title
                    } else {
                        stringResource(R.string.unsure_by, shown.book.title, shown.book.author)
                    },
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Heading(stringResource(R.string.unsure_question))
        }
        shown.perhaps?.let { item { Candidate(it, !other) { other = false } } }
        item {
            val picked = found
            if (picked != null) {
                Candidate(picked, other) { other = true }
            }
            RadioRow(
                stringResource(R.string.unsure_other),
                other && picked == null,
                {
                    other = true
                    searching = true
                },
                text = stringResource(R.string.unsure_search)
            )
        }
    }
    if (searching) {
        FindSheet(shown.book.title, find, { found = it }) { searching = false }
    }
}

@Composable
private fun Candidate(book: BookToPick, chosen: Boolean, onChoose: () -> Unit) = RadioRow(
    book.title,
    chosen,
    onChoose,
    text = if (book.work == null) book.author else stringResource(R.string.unsure_yours, book.author)
) { Cover(book.title, book.cover, width = 40.dp) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FindSheet(
    atFirst: String,
    find: (String) -> Flow<List<BookToPick>>,
    onFound: (BookToPick) -> Unit,
    onClose: () -> Unit
) {
    var text by rememberSaveable { mutableStateOf(atFirst) }
    val results = foundBooks(text, find)
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding(), Arrangement.spacedBy(8.dp)) {
            SearchField(text, stringResource(R.string.out_find), { text = it }, Modifier.padding(horizontal = Side))
            LazyColumn {
                items(results.orEmpty()) { book ->
                    Candidate(book, false) {
                        onFound(book)
                        onClose()
                    }
                }
            }
            if (results?.isEmpty() == true) {
                SoftText(stringResource(R.string.liked_nothing), Modifier.padding(horizontal = Side))
            }
        }
    }
}
