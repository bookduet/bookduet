package org.bookduet.screen.book

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Common
import org.bookduet.library.ReadNext
import org.bookduet.library.ShelfBook
import org.bookduet.store.Reading
import org.bookduet.ui.Cover
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.Page
import org.bookduet.ui.ScoreBadge
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.StarRow
import org.bookduet.ui.countText
import org.bookduet.ui.lengthText

data class FinishedState(
    val book: ShelfBook,
    /** From the first day to the last. Null when it isn't known when the book was begun. */
    val days: Int?,
    /** Read and heard, in minutes. */
    val minutes: Int,
    val next: ReadNext?
)

/** A book begun and finished on one day took one day. */
internal fun Reading.days(zone: ZoneId): Int? {
    fun dayOf(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    val from = startedAt ?: return null
    val to = finishedAt ?: return null
    return ChronoUnit.DAYS.between(dayOf(from), dayOf(to)).toInt().coerceAtLeast(1)
}

class FinishedViewModel(parts: BookParts, private val more: BookAdvice, private val work: Long) : ViewModel() {
    /** In a large library it takes seconds to find, and the rest doesn't wait for it. */
    private val next: StateFlow<ReadNext?> = flow {
        emit(more.next.after(parts.shelf.book(work).filterNotNull().first().work))
    }.stateIn(viewModelScope, SharingStarted.Lazily, null)

    val state: StateFlow<FinishedState?> = flow {
        val minutes = (parts.sittings.of(work).first().sumOf { it.millis } / MinuteMillis).toInt()
        emitAll(
            combine(parts.shelf.book(work).filterNotNull(), next) { book, next ->
                FinishedState(book, book.reading?.days(parts.clock.zone), minutes, next)
            }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    /** The screen may be left right after a tap, which counts all the same. */
    fun rate(stars: Int?, narrator: Boolean) {
        viewModelScope.launch(NonCancellable) { more.opinions.rate(work, stars, narrator) }
    }
}

data class FinishedTaps(
    val onRate: (stars: Int?, narrator: Boolean) -> Unit,
    val onOpen: (Long) -> Unit,
    val onRead: (ShelfBook) -> Unit,
    val onBack: () -> Unit
)

private const val MinuteMillis = 60_000L

/** D5 */
@Composable
fun FinishedScreen(state: FinishedState, taps: FinishedTaps) {
    val book = state.book
    Page("D5", "", taps.onBack) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = Side),
                Arrangement.spacedBy(6.dp),
                Alignment.CenterHorizontally
            ) {
                Cover(book.work.title, book.work.cover, width = 132.dp)
                Text(
                    stringResource(R.string.you_finished),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall
                )
                SoftText(whatItTook(state), textAlign = TextAlign.Center)
                StarRow(book.reading?.stars, { taps.onRate(it, false) })
                SoftText(stringResource(R.string.how_was_book))
            }
        }
        if (book.hasAudio) {
            item {
                Heading(stringResource(R.string.and_narrator))
                StarRow(book.reading?.narratorStars, { taps.onRate(it, true) }, Modifier.padding(horizontal = 12.dp))
            }
        }
        state.next?.let { next ->
            item {
                Heading(stringResource(R.string.read_next))
                NextBook(next, taps)
            }
        }
    }
}

/** "Жизнь Пи, 12 days, 11 h 20 min" */
@Composable
private fun whatItTook(state: FinishedState) = listOfNotNull(
    state.book.work.title,
    state.days?.let { pluralStringResource(R.plurals.days, it, it) },
    state.minutes.takeIf { it > 0 }?.let { lengthText(it) }
).joinToString(", ")

@Composable
private fun NextBook(next: ReadNext, taps: FinishedTaps) {
    val work = next.book.work
    Row(
        Modifier.fillMaxWidth().clickable { taps.onOpen(work.id) }.padding(horizontal = Side, vertical = 8.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically
    ) {
        Cover(work.title, work.cover, width = 64.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text(work.title, style = MaterialTheme.typography.titleMedium)
            next.book.score?.let { ScoreBadge(it.stars, ratings = countText(it.ratings)) }
            SoftText(whyOf(next))
        }
        LinkText(stringResource(if (next.book.hasText) R.string.read else R.string.listen), { taps.onRead(next.book) })
    }
}

@Composable
private fun whyOf(next: ReadNext): String = when (next) {
    is ReadNext.Part -> stringResource(
        R.string.part_of,
        next.book.work.series.orEmpty(),
        NumberFormat.getInstance().format(next.book.work.seriesNumber ?: 0.0)
    )
    is ReadNext.Close -> when (val common = next.common) {
        is Common.Genre -> stringResource(R.string.also_genre, common.name)
        is Common.Author -> stringResource(R.string.also_by, common.name)
    }
}
