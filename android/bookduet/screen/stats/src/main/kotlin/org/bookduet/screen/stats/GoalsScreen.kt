package org.bookduet.screen.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.time.LocalTime
import org.bookduet.library.Goals
import org.bookduet.ui.ChoiceSheet
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SureSheet
import org.bookduet.ui.SwitchRow
import org.bookduet.ui.ValueRow
import org.bookduet.ui.timeText

data class GoalsNow(
    val yearly: Int = Goals.Yearly.atFirst,
    val daily: Int = Goals.Daily.atFirst,
    val streak: Boolean = Goals.Streak.atFirst,
    val dayFrom: Int = Goals.DayFrom.atFirst,
    val restDays: Int = Goals.RestDays.atFirst,
    val remind: Boolean = Goals.Remind.atFirst,
    /** Minutes after midnight. */
    val remindAt: Int = Goals.RemindAt.atFirst
)

/** What the reader changes there. */
internal interface GoalChanges {
    fun yearly(books: Int)

    fun daily(minutes: Int)

    fun streak(on: Boolean)

    fun dayFrom(minutes: Int)

    fun restDays(days: Int)

    fun remind(on: Boolean)

    fun remindAt(minutes: Int)

    fun clear()
}

private enum class Asked { Yearly, Daily, DayFrom, RestDays, RemindAt, Clear }

@Composable
internal fun GoalsScreen(now: GoalsNow, change: GoalChanges, onBack: () -> Unit) {
    var asked by rememberSaveable { mutableStateOf<Asked?>(null) }
    val off = stringResource(R.string.goals_off)
    Page("F5", stringResource(R.string.goals_title), onBack) {
        item {
            GoalRow(
                stringResource(R.string.goals_yearly),
                if (now.yearly == 0) off else booksText(now.yearly),
                now.yearly > 0,
                { change.yearly(if (it) Goals.Yearly.atFirst else 0) }
            ) { asked = Asked.Yearly }
            GoalRow(
                stringResource(R.string.goals_daily),
                if (now.daily == 0) off else minutesText(now.daily),
                now.daily > 0,
                { change.daily(if (it) FirstDaily else 0) }
            ) { asked = Asked.Daily }
            Heading(stringResource(R.string.goals_in_a_row))
            SwitchRow(
                stringResource(R.string.goals_count),
                now.streak,
                change::streak,
                text = stringResource(R.string.goals_count_text),
                icon = UiR.drawable.ic_check
            )
            ValueRow(stringResource(R.string.goals_day_from), minutesText(now.dayFrom), { asked = Asked.DayFrom })
            ValueRow(stringResource(R.string.goals_rest_days), "${now.restDays}", { asked = Asked.RestDays })
            Note(stringResource(R.string.goals_note))
            GoalRow(
                stringResource(R.string.goals_remind),
                if (now.remind) timeOf(now.remindAt) else off,
                now.remind,
                change::remind,
                UiR.drawable.ic_alert
            ) { asked = Asked.RemindAt }
            GoRow(stringResource(R.string.goals_clear), { asked = Asked.Clear }, icon = UiR.drawable.ic_close)
        }
    }
    asked?.let { Question(it, now, change) { asked = null } }
}

/** A switch, and beside it what it is set to, which a tap changes. */
@Composable
private fun GoalRow(
    title: String,
    value: String,
    on: Boolean,
    onSwitch: (Boolean) -> Unit,
    icon: Int = UiR.drawable.ic_clock,
    onChoose: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(end = Side),
        Arrangement.Start,
        Alignment.CenterVertically
    ) {
        PlainRow(
            title,
            Modifier.weight(1f).clickable(role = Role.Button, onClick = onChoose),
            text = value,
            icon = icon
        )
        Switch(on, onSwitch, Modifier.semantics { contentDescription = title })
    }
}

@Composable
private fun Question(asked: Asked, now: GoalsNow, change: GoalChanges, onClose: () -> Unit) = when (asked) {
    Asked.Yearly -> ChoiceSheet(
        stringResource(R.string.goals_yearly),
        YearlyChoices,
        now.yearly,
        { booksText(it) },
        change::yearly,
        onClose
    )
    Asked.Daily -> ChoiceSheet(
        stringResource(R.string.goals_daily),
        DailyChoices,
        now.daily,
        { minutesText(it) },
        change::daily,
        onClose
    )
    Asked.DayFrom -> ChoiceSheet(
        stringResource(R.string.goals_day_from),
        DayFromChoices,
        now.dayFrom,
        { minutesText(it) },
        change::dayFrom,
        onClose
    )
    Asked.RestDays -> ChoiceSheet(
        stringResource(R.string.goals_rest_days),
        RestDaysChoices,
        now.restDays,
        { "$it" },
        change::restDays,
        onClose
    )
    Asked.RemindAt -> ChoiceSheet(
        stringResource(R.string.goals_remind),
        RemindAtChoices,
        now.remindAt,
        { timeOf(it) },
        change::remindAt,
        onClose
    )
    Asked.Clear -> SureSheet(
        stringResource(R.string.goals_clear_title),
        stringResource(R.string.goals_clear_text),
        stringResource(R.string.goals_clear_action),
        change::clear,
        onClose
    )
}

@Composable
private fun booksText(books: Int) = pluralStringResource(R.plurals.stats_books, books, books)

@Composable
private fun minutesText(minutes: Int) = timeText(minutes * 60_000L)

@Composable
private fun timeOf(minutes: Int) = clockText(LocalTime.MIDNIGHT.plusMinutes(minutes.toLong()))

private const val FirstDaily = 30
private val YearlyChoices = listOf(6, 12, 24, 36, 52, 75, 100)
private val DailyChoices = listOf(10, 15, 20, 30, 45, 60, 90)
private val DayFromChoices = listOf(1, 5, 10, 15, 30)
private val RestDaysChoices = listOf(0, 1, 2, 3)
private val RemindAtChoices = listOf(7, 9, 12, 18, 20, 21, 22).map { it * 60 }
