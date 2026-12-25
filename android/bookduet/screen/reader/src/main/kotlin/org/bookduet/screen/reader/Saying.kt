package org.bookduet.screen.reader

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.TimeZone
import kotlin.math.roundToInt

// Pages, minutes, sizes and days in words.

/** The end is 100, and nothing before it is. */
internal fun percentOf(fraction: Double): Int = when {
    fraction >= 1 -> Whole
    else -> (fraction * Whole).roundToInt().coerceAtMost(Whole - 1)
}

private const val Whole = 100
private const val MinutesInHour = 60

@Composable
internal fun duration(minutes: Int): String = when {
    minutes < MinutesInHour -> stringResource(R.string.minutes, minutes)
    minutes % MinutesInHour == 0 -> stringResource(R.string.hours, minutes / MinutesInHour)
    else -> stringResource(R.string.hours_minutes, minutes / MinutesInHour, minutes % MinutesInHour)
}

/** Without the minutes: they say too much about ten hours. */
@Composable
internal fun roughly(minutes: Int): String = if (minutes < MinutesInHour) {
    duration(minutes)
} else {
    stringResource(R.string.hours, minutes / MinutesInHour)
}

private const val Mega = 1_000_000.0

@Composable
internal fun sizeOf(bytes: Long): String = if (bytes < Mega) {
    stringResource(R.string.under_a_megabyte)
} else {
    stringResource(R.string.megabytes, (bytes / Mega).roundToInt())
}

/** "yesterday at 22:10" */
@Composable
internal fun dayAndTime(at: Long, now: ZonedDateTime): String {
    val then = Instant.ofEpochMilli(at).atZone(now.zone)
    // With 24 hours or 12, as the phone's clock.
    val time = DateFormat.getTimeFormat(
        LocalContext.current
    ).apply { timeZone = TimeZone.getTimeZone(now.zone) }.format(at)
    return when (then.toLocalDate()) {
        now.toLocalDate() -> stringResource(R.string.today_at, time)
        now.toLocalDate().minusDays(1) -> stringResource(R.string.yesterday_at, time)
        else -> stringResource(R.string.day_at, DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).format(then), time)
    }
}
