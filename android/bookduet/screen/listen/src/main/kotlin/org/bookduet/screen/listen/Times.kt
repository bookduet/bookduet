package org.bookduet.screen.listen

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.bookduet.library.Sleep

/** "12 h 40 min", "31 min". */
@Composable
internal fun lengthText(minutes: Int): String {
    val hours = minutes / MinutesPerHour
    val rest = minutes % MinutesPerHour
    return when {
        hours == 0 -> stringResource(R.string.minutes, rest)
        rest == 0 -> stringResource(R.string.hours, hours)
        else -> stringResource(R.string.hours_minutes, hours, rest)
    }
}

/** "14:05", "1:02:03". */
internal fun clockText(millis: Long): String = DateUtils.formatElapsedTime(millis / MillisPerSecond)

/** What the sleep timer is about to do. Null without one. */
@Composable
internal fun sleepText(sleep: Sleep?, now: Long): String? = when (sleep) {
    null -> null
    Sleep.EndOfChapter -> stringResource(R.string.stops_at_chapter_end)
    is Sleep.At -> stringResource(R.string.stops_in, lengthText(minutesUntil(sleep.until, now)))
}

/** The last minute counts as one until it is over. */
private fun minutesUntil(until: Long, now: Long) =
    ((until - now + MillisPerMinute - 1) / MillisPerMinute).toInt().coerceAtLeast(1)

private const val MinutesPerHour = 60
private const val MillisPerSecond = 1_000L
private const val MillisPerMinute = 60_000L
