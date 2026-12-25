package org.bookduet.screen.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToLong
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.store.GenreTime
import org.bookduet.store.TimeSpent
import org.bookduet.ui.Cover
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Note
import org.bookduet.ui.ProgressLine
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.TimeStyle
import org.bookduet.ui.timeText

@Composable
internal fun YearPart(year: YearStats, go: (To) -> Unit) {
    BigNumber(
        pluralStringResource(R.plurals.stats_books, year.finished, year.finished),
        when {
            year.goal == 0 -> null
            year.finished >= year.goal -> stringResource(R.string.stats_goal_reached)
            else -> stringResource(R.string.stats_to_go, year.goal - year.finished)
        }
    )
    if (year.goal > 0) {
        ProgressLine(
            (year.finished.toFloat() / year.goal).coerceAtMost(1f),
            Modifier.padding(horizontal = Side, vertical = 8.dp)
        )
    }
    Note(totalText(year.spent))
    if (year.genres.isNotEmpty()) {
        Heading(stringResource(R.string.stats_what_you_read))
        val most = year.genres.maxOf { it.millis }
        year.genres.forEach { Genre(it, most) }
    }
    if (year.best.isNotEmpty()) {
        Heading(stringResource(R.string.stats_best_rated))
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Side, vertical = 8.dp),
            Arrangement.spacedBy(10.dp)
        ) {
            year.best.forEach { book ->
                Cover(
                    book.title,
                    book.cover,
                    Modifier.clickable(role = Role.Button) { go(To.Book(BookRef.Yours(book.work))) }
                )
            }
        }
    }
    GoRow(
        stringResource(R.string.stats_awards),
        { go(To.Awards) },
        text = pluralStringResource(R.plurals.stats_earned, year.awards, year.awards),
        icon = UiR.drawable.ic_award
    )
}

@Composable
internal fun AllPart(all: AllStats, go: (To) -> Unit) {
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    BigNumber(
        pluralStringResource(R.plurals.stats_books, all.finished, all.finished),
        all.since?.let { stringResource(R.string.stats_since, "$it") }
    )
    Note(totalText(all.spent))
    if (all.years.isNotEmpty()) {
        val most = all.years.maxBy { it.millis }
        Bars(
            all.years.map { Bar("${it.on.year}", "${it.on.year}", it) },
            stringResource(R.string.stats_all_summary, "${most.on.year}", timeText(most.millis, TimeStyle.Rough)),
            chosen,
            { chosen = it }
        )
        val year = chosen?.let(all.years::getOrNull)
        if (year != null) Note(year.on.year.toString())
        Legend(year)
    }
    if (all.authors.isNotEmpty()) {
        Heading(stringResource(R.string.stats_most_read))
        all.authors.forEach { author ->
            val books = pluralStringResource(R.plurals.stats_books, author.books, author.books)
            GoRow(
                author.author,
                { go(To.Author(author.author)) },
                text = stringResource(R.string.stats_two, books, timeText(author.millis, TimeStyle.Rough)),
                icon = UiR.drawable.ic_person
            )
        }
    }
}

/** "196 h: 74 read, 122 listened"; the first hours are said in full. */
@Composable
private fun totalText(spent: TimeSpent): String = if (spent.millis < Few * Hour) spentText(spent) else {
    fun hours(millis: Long) = (millis / Hour.toDouble()).roundToLong()
    stringResource(R.string.stats_hours, hours(spent.millis), hours(spent.read), hours(spent.heard))
}

@Composable
private fun Genre(genre: GenreTime, most: Long) {
    val name = genre.genre ?: stringResource(R.string.stats_other)
    val line = @Composable { modifier: Modifier ->
        ProgressLine(genre.millis.toFloat() / most, modifier.clearAndSetSemantics {})
    }
    Column(Modifier.semantics(mergeDescendants = true) {}.padding(horizontal = Side, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            SoftText(name, Modifier.weight(1f))
            if (!isTextLarge()) line(Modifier.weight(2f))
            Text(
                timeText(genre.millis, TimeStyle.Rough),
                if (isTextLarge()) Modifier else Modifier.weight(0.7f),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.End
            )
        }
        if (isTextLarge()) line(Modifier.fillMaxWidth().padding(top = 6.dp))
    }
}

private const val Hour = 3_600_000L
private const val Few = 10
