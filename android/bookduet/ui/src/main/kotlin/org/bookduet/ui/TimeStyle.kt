package org.bookduet.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import kotlin.math.roundToLong

/** How much a length of time says. */
enum class TimeStyle(@param:StringRes internal val both: Int) {
    /** 5 h 40 min */
    Full(R.string.time_hours_minutes),

    /** 2 h 10, and 45 min */
    Short(R.string.time_hours_minutes_short),

    /** 2 h 10, and from ten hours on 12 h */
    Rough(R.string.time_hours_minutes_short)
}

/** A length of time in words. Any time at all is at least a minute. */
fun Resources.timeText(millis: Long, style: TimeStyle = TimeStyle.Full): String {
    val minutes = if (millis <= 0) 0 else (millis / MinuteMillis).roundToLong().coerceAtLeast(1)
    val hours = minutes / MinutesInHour
    val rest = minutes % MinutesInHour
    return when {
        hours == 0L -> getString(R.string.time_minutes, minutes)
        rest == 0L -> getString(R.string.time_hours, hours)
        style == TimeStyle.Rough && hours >= Many ->
            getString(R.string.time_hours, (minutes / MinutesInHour.toDouble()).roundToLong())
        else -> getString(style.both, hours, rest)
    }
}

@Composable
fun timeText(millis: Long, style: TimeStyle = TimeStyle.Full): String = LocalResources.current.timeText(millis, style)

private const val MinuteMillis = 60_000.0
private const val MinutesInHour = 60
private const val Many = 10
