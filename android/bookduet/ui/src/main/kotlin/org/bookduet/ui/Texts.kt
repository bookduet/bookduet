package org.bookduet.ui

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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

/** "310 MB" */
@Composable
fun sizeText(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** "14 December", with the year when it is another one than [today]'s. */
@Composable
fun dayText(millis: Long, today: LocalDate): String {
    val day = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    val locale = LocalConfiguration.current.locales[0]
    val pattern = DateFormat.getBestDateTimePattern(locale, if (day.year == today.year) "dMMMM" else "dMMMMy")
    return DateTimeFormatter.ofPattern(pattern, locale).format(day)
}

/** "2%", never more than is read. */
@Composable
fun percentText(fraction: Double): String =
    NumberFormat.getPercentInstance(LocalConfiguration.current.locales[0]).format((fraction * 100).toInt() / 100.0)

/** "1,403" */
@Composable
fun numberText(number: Int): String =
    NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(number)

/** A language in its own words: "ru" is "Русский". */
fun languageName(code: String): String {
    val locale = Locale.forLanguageTag(code)
    return locale.getDisplayLanguage(locale).ifEmpty { code }.replaceFirstChar { it.titlecase(locale) }
}
