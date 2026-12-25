package org.bookduet.screen.library

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.text.NumberFormat
import java.time.Clock
import java.time.LocalDate
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import org.bookduet.library.NextReads
import org.bookduet.library.ShelfBook
import org.bookduet.server.KnownBook
import org.bookduet.ui.LinkText
import org.bookduet.ui.NumberedRow
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.RowCover
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.dayText
import org.bookduet.ui.numberText

/** One part of a series: the reader's own, or one that only our server knows. */
data class SeriesPartRow(val number: Double?, val yours: ShelfBook? = null, val known: KnownBook? = null)

data class SeriesState(val name: String, val author: String, val parts: List<SeriesPartRow>, val today: LocalDate) {
    val yours: Int get() = parts.count { it.yours != null }
}

/**
 * The reader's books and those our server [known]s, each once, in order. [same] says which of the known ones the
 * reader has under the same title; a part with the same number is the same too, whatever its language.
 */
internal fun partsOf(yours: List<ShelfBook>, known: List<KnownBook>, same: Map<Int, Long>): List<SeriesPartRow> {
    val numbers = yours.mapNotNull { it.work.seriesNumber }.toSet()
    val ids = yours.map { it.work.id }.toSet()
    val missing = known.filterIndexed { index, book ->
        same[index] !in ids &&
            (book.number == null || book.number !in numbers)
    }
    return (
        yours.map {
            SeriesPartRow(
                it.work.seriesNumber,
                it
            )
        } + missing.map { SeriesPartRow(it.number, known = it) }
        )
        .sortedWith(compareBy(nullsLast()) { it.number })
}

class SeriesViewModel(
    private val parts: LibraryParts,
    next: NextReads,
    clock: Clock,
    name: String,
    author: String
) : ViewModel() {
    private val known = parts.advice.series(name, author).map { it.what.books }.onStart { emit(emptyList()) }

    val state: StateFlow<SeriesState?> = combine(
        parts.shelf.inSeries(name, author).onEach { all -> parts.scores.wanted(all.map { it.work }) },
        known
    ) { yours, books ->
        val same = next.yours(books.map { it.title to it.author })
        SeriesState(name, author, partsOf(yours, books, same), LocalDate.now(clock))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)
}

/** What a tap on a book does that is the reader's, or isn't. */
data class PartTaps(
    val onOpen: (Long) -> Unit,
    val onRead: (ShelfBook) -> Unit,
    val onFind: (KnownBook) -> Unit,
    val onBack: () -> Unit
)

/** B3 */
@Composable
fun SeriesScreen(state: SeriesState, taps: PartTaps) {
    Page("B3", state.name, taps.onBack) {
        item {
            SoftText(
                stringResource(
                    R.string.you_have_of,
                    state.author.ifBlank { stringResource(R.string.unknown_author) },
                    numberText(state.yours),
                    numberText(state.parts.size)
                ),
                Modifier.padding(horizontal = Side, vertical = 4.dp)
            )
        }
        items(state.parts) { part ->
            val number = part.number?.let { NumberFormat.getInstance().format(it) }
            part.yours?.let { YourPart(number, it, state.today, taps) }
            part.known?.let { MissingPart(number, it, taps) }
        }
    }
}

@Composable
private fun YourPart(number: String?, book: ShelfBook, today: LocalDate, taps: PartTaps) {
    val finished = book.reading?.finishedAt
    val open = { taps.onOpen(book.work.id) }
    if (finished != null) {
        NumberedRow(number, book.work.title, open, stringResource(R.string.finished_on, dayText(finished, today))) {
            Icon(painterResource(UiR.drawable.ic_check), null, tint = MaterialTheme.colorScheme.primary)
        }
    } else {
        NumberedRow(
            number,
            book.work.title,
            open,
            stars = book.score?.stars,
            ratings = book.score?.ratings ?: 0,
            cover = { RowCover(book.work.title, book.work.cover) }
        ) {
            LinkText(stringResource(if (book.hasText) R.string.read else R.string.listen), { taps.onRead(book) })
        }
    }
}

@Composable
private fun MissingPart(number: String?, book: KnownBook, taps: PartTaps) {
    NumberedRow(
        number,
        book.title,
        { taps.onFind(book) },
        stringResource(R.string.not_in_library),
        cover = book.cover?.let { { RowCover(book.title, it) } }
    ) { LinkText(stringResource(R.string.find), { taps.onFind(book) }) }
}
