package org.bookduet.screen.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import org.bookduet.store.BookTime
import org.bookduet.ui.Cover
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.ProgressLine
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.TimeStyle
import org.bookduet.ui.timeText

/** [book] on top, and the others of this month, to put on top instead. */
@Composable
internal fun BookTimeScreen(book: BookStats?, month: List<BookTime>, onShow: (Long) -> Unit, onBack: () -> Unit) {
    Page("F9", stringResource(R.string.book_time_title), onBack) {
        if (book == null) {
            item { Note(stringResource(R.string.book_time_none)) }
            return@Page
        }
        item(key = "book") {
            TopBook(book)
            BookTiles(book)
            book.until?.let { Note(stringResource(R.string.book_time_until, dayText(it, it))) }
        }
        val others = month.filter { it.work != book.work.id }
        if (others.isNotEmpty()) item(key = "also") { Heading(stringResource(R.string.book_time_also)) }
        items(others, key = { it.work }) { other ->
            val time = timeText(other.millis, TimeStyle.Short)
            GoRow(
                other.title,
                { onShow(other.work) },
                text = if (other.finishedAt == null) time else stringResource(R.string.book_time_finished, time),
                icon = if (other.heard > other.read) UiR.drawable.ic_headphones else UiR.drawable.ic_book
            )
        }
    }
}

@Composable
private fun TopBook(book: BookStats) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 12.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically
    ) {
        Cover(book.work.title, book.work.cover, width = 64.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            Text(
                book.work.title,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge
            )
            val fraction = book.reading?.fraction ?: 0.0
            val done = NumberFormat.getPercentInstance().format(fraction)
            val left = book.left
            SoftText(
                when {
                    book.finishedOn != null ->
                        stringResource(R.string.book_time_finished_on, dayText(book.finishedOn, book.today))
                    left != null -> stringResource(R.string.book_time_left, done, timeText(left, TimeStyle.Short))
                    else -> done
                }
            )
            if (book.finishedOn == null) ProgressLine(fraction.toFloat())
        }
    }
}

/** A tap on either says the same in more detail: read and heard apart, and the date it began. */
@Composable
private fun BookTiles(book: BookStats) {
    var split by rememberSaveable(book.work.id) { mutableStateOf(false) }
    var dated by rememberSaveable(book.work.id) { mutableStateOf(false) }
    val began = book.began
    val until = book.finishedOn ?: book.today
    Tiles(
        listOfNotNull(
            Tile(
                timeText(book.spent.millis, TimeStyle.Short),
                if (split) spentText(book.spent) else stringResource(R.string.book_time_so_far)
            ) { split = !split },
            began?.let {
                val days = (until.toEpochDay() - it.toEpochDay()).toInt().coerceAtLeast(0)
                Tile(
                    pluralStringResource(R.plurals.stats_days, days, days),
                    when {
                        dated -> stringResource(R.string.book_time_since, dayText(it, book.today))
                        book.finishedOn != null -> stringResource(R.string.book_time_to_finish)
                        else -> stringResource(R.string.book_time_began)
                    }
                ) { dated = !dated }
            }
        )
    )
}
