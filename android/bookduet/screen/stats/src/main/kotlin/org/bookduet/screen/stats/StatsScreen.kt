package org.bookduet.screen.stats

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import java.time.LocalTime
import kotlin.math.absoluteValue
import org.bookduet.library.Habit
import org.bookduet.nav.Period
import org.bookduet.nav.To
import org.bookduet.store.TimeSpent
import org.bookduet.ui.GoRow
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Tabs
import org.bookduet.ui.timeText

private enum class Shown(val period: Period, val code: String, @param:StringRes val title: Int) {
    Week(Period.Week, "F2", R.string.stats_week),
    Month(Period.Month, "F3", R.string.stats_month),
    Year(Period.Year, "F4", R.string.stats_year),
    All(Period.All, "F13", R.string.stats_all)
}

/** The four stretches of time, one tab each. [content] shows the open one. */
@Composable
internal fun StatsScreen(open: Period, onOpen: (Period) -> Unit, onBack: () -> Unit, content: @Composable () -> Unit) {
    val shown = Shown.entries.first { it.period == open }
    Page(shown.code, stringResource(R.string.stats_title), onBack) {
        item(key = "tabs") { Tabs(Shown.entries, shown, { stringResource(it.title) }, { onOpen(it.period) }) }
        item(key = shown.code) { content() }
    }
}

@Composable
internal fun WeekPart(week: WeekStats, go: (To) -> Unit) {
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    val total = week.days.sumOf { it.millis }
    BigNumber(timeText(total), changeText(total, week.before))
    val most = week.days.maxBy { it.millis }
    val summary = if (total == 0L) stringResource(R.string.stats_week_nothing) else {
        stringResource(R.string.stats_week_summary, dateText(most.on, "EEEE"), timeText(most.millis))
    }
    Bars(
        week.days.map { Bar(letterOf(it.on.dayOfWeek), dateText(it.on, "EEEEd"), it) },
        summary,
        chosen,
        { chosen = it },
        line = week.dailyGoal * Minute
    )
    val day = chosen?.let(week.days::getOrNull)
    if (day != null) Note(dateText(day.on, "EEEEd"))
    Legend(day ?: TimeSpent(week.days.sumOf { it.read }, week.days.sumOf { it.heard }))
    if (week.dailyGoal > 0) {
        val met = week.days.count { Habit.met(it, week.dailyGoal) }
        Note(pluralStringResource(R.plurals.stats_daily_goal, week.dailyGoal, week.dailyGoal, met, week.days.size))
    }
    Tiles(tilesOf(week, go))
    GoRow(stringResource(R.string.stats_by_book), { go(To.TimeByBook()) }, icon = UiR.drawable.ic_book)
}

@Composable
private fun tilesOf(week: WeekStats, go: (To) -> Unit): List<Tile> = listOfNotNull(
    week.streak?.let {
        Tile(
            pluralStringResource(R.plurals.stats_days, it.now, it.now),
            stringResource(R.string.stats_in_a_row, it.best)
        ) { go(To.Goals) }
    },
    Tile(
        if (week.goal > 0) stringResource(R.string.stats_of, week.finished, week.goal) else "${week.finished}",
        stringResource(R.string.stats_books_this_year)
    ) { go(To.FinishedBooks) },
    week.pagesAnHour?.let {
        Tile(pluralStringResource(R.plurals.stats_pages, it, it), stringResource(R.string.stats_an_hour)) {
            go(To.TimeByBook())
        }
    },
    week.usualHour?.let {
        Tile(clockText(LocalTime.of(it, 0)), stringResource(R.string.stats_usual_time)) { go(To.Stats(Period.Month)) }
    }
)

/** Nothing when there is nothing to compare with. */
@Composable
private fun changeText(now: Long, before: Long): String? {
    val change = now / Minute - before / Minute
    return when {
        before == 0L -> null
        change > 0 -> stringResource(R.string.stats_up, timeText(change * Minute))
        change < 0 -> stringResource(R.string.stats_down, timeText(change.absoluteValue * Minute))
        else -> stringResource(R.string.stats_same)
    }
}

private const val Minute = 60_000L
