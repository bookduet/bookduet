package org.bookduet.screen.listen

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.util.Locale
import org.bookduet.library.Playing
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

@Composable
internal fun speedText(speed: Double) = stringResource(R.string.speed, speedNumber(speed))

/** "1.0", and "1.25" where a tenth isn't fine enough. */
internal fun speedNumber(speed: Double): String {
    val hundredths = Math.round(speed * Hundred)
    return String.format(Locale.getDefault(), if (hundredths % Ten == 0L) "%.1f" else "%.2f", hundredths / Hundred)
}

/** Where the chapter that is heard starts and ends, in milliseconds since the start of the book. */
internal val Playing.chapterStart: Long get() = chapters.getOrNull(chapterIndex)?.atMillis ?: 0

internal val Playing.chapterEnd: Long get() = chapters.getOrNull(chapterIndex + 1)?.atMillis ?: ofMillis ?: atMillis

/** How many minutes one still listens to the chapter, at the speed it is read. */
internal val Playing.minutesLeft: Int get() = ((chapterEnd - atMillis) / speed / MillisPerMinute).toInt()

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
private const val Hundred = 100.0
private const val Ten = 10L
