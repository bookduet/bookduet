package org.bookduet.screen.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.WeekFields
import org.bookduet.nav.To
import org.bookduet.store.BookTime
import org.bookduet.store.Spent
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Note
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.timeText

@Composable
internal fun MonthPart(
    month: MonthStats,
    chosen: LocalDate,
    books: List<BookTime>?,
    onChoose: (LocalDate) -> Unit,
    go: (To) -> Unit
) {
    Heading(monthText(month.today))
    Calendar(month, chosen, onChoose)
    Heading(dateText(chosen, "EEEEd"))
    if (books?.isEmpty() == true) Note(stringResource(R.string.stats_nothing))
    books.orEmpty().forEach { book ->
        GoRow(
            book.title,
            { go(To.TimeByBook(book.work)) },
            text = spentText(book),
            icon = if (book.heard > book.read) UiR.drawable.ic_headphones else UiR.drawable.ic_book
        )
    }
}

/** A week in each row, starting on the day it does in the phone's language. */
@Composable
private fun Calendar(month: MonthStats, chosen: LocalDate, onChoose: (LocalDate) -> Unit) {
    val first = WeekFields.of(LocalLocale.current.platformLocale).firstDayOfWeek
    val before = month.month.atDay(1).dayOfWeek.let { Math.floorMod(it.value - first.value, DaysInWeek) }
    val cells = List(before) { null } + (1..month.month.lengthOfMonth()).toList()
    Column(Modifier.widthIn(max = 480.dp).padding(horizontal = Side)) {
        Row(Modifier.clearAndSetSemantics {}) {
            repeat(DaysInWeek) { Letter(first.plus(it.toLong()), Modifier.weight(1f)) }
        }
        cells.chunked(DaysInWeek).forEach { week ->
            Row {
                week.forEach { day ->
                    if (day == null) Spacer(Modifier.weight(1f)) else {
                        val date = month.month.atDay(day)
                        Day(date, month, date == chosen, Modifier.weight(1f)) { onChoose(date) }
                    }
                }
                repeat(DaysInWeek - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Letter(day: DayOfWeek, modifier: Modifier) = Text(
    letterOf(day),
    modifier.padding(vertical = 4.dp),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodySmall,
    textAlign = TextAlign.Center
)

@Composable
private fun Day(date: LocalDate, month: MonthStats, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val spent = month.days[date.dayOfMonth]
    val said = dateText(date, "EEEEdMMMM") + ", " + if (spent == null) {
        stringResource(R.string.stats_nothing)
    } else {
        timeText(spent.millis)
    }
    val colours = MaterialTheme.colorScheme
    val (ground, ink) = colours.levelOf(spent)
    val shape = MaterialTheme.shapes.small
    val outline = if (chosen) Modifier.border(2.dp, colours.onSurface, shape) else Modifier
    Box(
        modifier.heightIn(min = 48.dp).selectable(chosen, enabled = !date.isAfter(month.today), onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = said }.padding(2.dp)
    ) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).background(ground, shape).then(outline),
            Alignment.Center
        ) { Text(date.dayOfMonth.toString(), color = ink, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
    }
}

/** The colour of a day and of its number: the longer the reading, the stronger. */
private fun ColorScheme.levelOf(spent: Spent?): Pair<Color, Color> = when {
    spent == null || spent.millis == 0L -> surfaceContainerHigh to onSurfaceVariant
    spent.millis < HalfHour -> primaryContainer to onSurface
    spent.millis < 2 * HalfHour -> lerp(surface, primary, Middle) to onSurface
    else -> primary to onPrimary
}

private const val DaysInWeek = 7
private const val HalfHour = 30 * 60_000L
private const val Middle = 0.45f
