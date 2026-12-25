package org.bookduet.screen.stats

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAccessor
import java.util.Locale

/** Dates as the phone's language writes them, by what they say: "EEEEd" is "Thursday 24" in English. */
internal fun dateText(date: TemporalAccessor, parts: String): String {
    val locale = Locale.getDefault()
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, parts), locale).format(date)
        .replaceFirstChar { it.titlecase(locale) }
}

/** "18 December", with the year when it isn't that of [today]. */
internal fun dayText(date: LocalDate, today: LocalDate): String =
    dateText(date, if (date.year == today.year) "dMMMM" else "dMMMMyyyy")

/** The month by itself: many languages write it otherwise beside a day. */
internal fun monthText(date: LocalDate): String =
    date.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
        .replaceFirstChar { it.titlecase(Locale.getDefault()) }

/** "T" for Thursday, as calendars head their columns. */
internal fun letterOf(day: DayOfWeek): String = day.getDisplayName(TextStyle.NARROW_STANDALONE, Locale.getDefault())

/** "21:00", or "9:00 pm" when the phone is set to twelve hours. */
@Composable
internal fun clockText(time: LocalTime): String {
    val parts = if (DateFormat.is24HourFormat(LocalContext.current)) "Hmm" else "hmma"
    return dateText(time, parts)
}

/** What a screen reader says for a part of a row, instead of its texts one by one. */
internal fun Modifier.said(text: String) = semantics(mergeDescendants = true) { contentDescription = text }
