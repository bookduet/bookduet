package org.bookduet.screen.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.store.FinishedBook
import org.bookduet.ui.Cover
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.ScoreBadge
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.TimeStyle
import org.bookduet.ui.timeText

@Composable
internal fun FinishedScreen(
    books: List<FinishedOn>?,
    today: LocalDate,
    go: (To) -> Unit,
    onMove: (FinishedBook, LocalDate) -> Unit,
    onForget: (FinishedBook) -> Unit,
    onBack: () -> Unit
) {
    var asked by rememberSaveable { mutableStateOf<Long?>(null) }
    Page("F8", stringResource(R.string.finished_title), onBack, actions = {
        IconAction(UiR.drawable.ic_filter, stringResource(R.string.finished_sort), { go(To.SortAndFilter) })
    }) {
        if (books?.isEmpty() == true) item { Note(stringResource(R.string.finished_none)) }
        books.orEmpty().groupBy { it.on.withDayOfMonth(1) }.forEach { (month, those) ->
            item(key = "$month") {
                Heading(if (month.year == today.year) monthText(month) else dateText(month, "LLLLyyyy"))
            }
            items(those, key = { it.book.work }) { one ->
                FinishedRow(one, today, { asked = one.book.work }) { go(To.Finished(one.book.work)) }
            }
        }
        if (books != null) {
            item(key = "add") {
                GoRow(stringResource(R.string.finished_add), { go(To.LikedBooks) }, icon = UiR.drawable.ic_add)
            }
        }
    }
    books?.find { it.book.work == asked }?.let { one ->
        BookSheet(one, today, go, onMove, onForget) { asked = null }
    }
}

@Composable
private fun FinishedRow(one: FinishedOn, today: LocalDate, onClick: () -> Unit, onRate: () -> Unit) {
    val book = one.book
    val on = dayText(one.on, today)
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .padding(start = Side, end = 8.dp, top = 6.dp, bottom = 6.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically
    ) {
        Cover(book.title, book.cover, width = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(book.title, style = MaterialTheme.typography.titleMedium)
            SoftText(
                if (book.millis ==
                    0L
                ) on else stringResource(R.string.stats_two, on, timeText(book.millis, TimeStyle.Rough))
            )
        }
        val stars = book.stars
        if (stars == null) {
            val rate = stringResource(R.string.finished_rate_book, book.title)
            LinkText(stringResource(R.string.finished_rate), onRate, Modifier.semantics { contentDescription = rate })
        } else {
            Stars(stars, Modifier.clickable(role = Role.Button, onClick = onRate).padding(12.dp))
        }
    }
}

@Composable
private fun Stars(stars: Int, modifier: Modifier) {
    val said = stringResource(R.string.finished_stars, stars)
    ScoreBadge("$stars", modifier.semantics { contentDescription = said })
}

/** What can be done with a finished book. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookSheet(
    one: FinishedOn,
    today: LocalDate,
    go: (To) -> Unit,
    onMove: (FinishedBook, LocalDate) -> Unit,
    onForget: (FinishedBook) -> Unit,
    onClose: () -> Unit
) {
    var dating by rememberSaveable { mutableStateOf(false) }
    if (dating) return DateDialog(one.on, today, { onMove(one.book, it) }, onClose)
    ModalBottomSheet(onClose) {
        SheetContent("F8", one.book.title) {
            GoRow(stringResource(R.string.finished_open), {
                onClose()
                go(To.Book(BookRef.Yours(one.book.work)))
            }, icon = UiR.drawable.ic_book)
            GoRow(stringResource(R.string.finished_date), {
                dating = true
            }, value = dayText(one.on, today), icon = UiR.drawable.ic_clock)
            GoRow(stringResource(R.string.finished_forget), {
                onClose()
                onForget(one.book)
            }, text = stringResource(R.string.finished_forget_text), icon = UiR.drawable.ic_close)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(on: LocalDate, today: LocalDate, onChoose: (LocalDate) -> Unit, onClose: () -> Unit) {
    val dates = rememberDatePickerState(
        initialSelectedDateMillis = on.toEpochDay() * DayMillis,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis / DayMillis <= today.toEpochDay()

            override fun isSelectableYear(year: Int) = year <= today.year
        }
    )
    DatePickerDialog(
        onClose,
        confirmButton = {
            LinkText(stringResource(R.string.finished_date_save), {
                dates.selectedDateMillis?.let { onChoose(LocalDate.ofEpochDay(it / DayMillis)) }
                onClose()
            })
        },
        dismissButton = { LinkText(stringResource(R.string.finished_date_keep), onClose) }
    ) { DatePicker(dates) }
}

private const val DayMillis = 86_400_000L
