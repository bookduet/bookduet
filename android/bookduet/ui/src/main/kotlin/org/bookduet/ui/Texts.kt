package org.bookduet.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Numbers and dates as every screen writes them.

private const val MinuteMillis = 60_000L

/** "12 h 40 min" */
@Composable
fun lengthText(minutes: Int): String = timeText(minutes * MinuteMillis)

/** "48K ratings" */
@Composable
fun ratingsText(count: Int): String = pluralStringResource(R.plurals.ratings, count, countText(count))

/** "187 books" */
@Composable
fun booksText(count: Int): String = pluralStringResource(R.plurals.books, count, numberText(count))

/** "14 December", with the year when it is another one than [today]'s. */
@Composable
fun dayText(day: LocalDate, today: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    val pattern = DateFormat.getBestDateTimePattern(locale, if (day.year == today.year) "dMMMM" else "dMMMMy")
    return DateTimeFormatter.ofPattern(pattern, locale).format(day)
}

/** The same, for a moment as this phone's clock has it. */
@Composable
fun dayText(millis: Long, today: LocalDate): String =
    dayText(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate(), today)

/** "2%", never more than is read. */
@Composable
fun percentText(fraction: Double): String {
    // To a computer 0.29 * 100 is a little less than 29.
    val whole = (fraction * 100 + 1e-9).toInt()
    return NumberFormat.getPercentInstance(LocalConfiguration.current.locales[0]).format(whole / 100.0)
}

/** "1,403" */
@Composable
fun numberText(number: Int): String =
    NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(number)

/** A language in its own words: "ru" is "Русский". */
fun languageName(code: String): String {
    val locale = Locale.forLanguageTag(code)
    return locale.getDisplayLanguage(locale).ifEmpty { code }.replaceFirstChar { it.titlecase(locale) }
}
