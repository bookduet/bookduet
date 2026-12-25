package org.bookduet.screen.stats

import java.time.LocalDate
import kotlin.math.roundToLong
import org.bookduet.store.Sitting

/**
 * How long the rest of a book takes, going by the [spent] time until [fraction]. Null when it is too early to say.
 *
 * [length] is how long the whole book is thought to take. It is used when much less was spent than that says: the
 * reader began the book somewhere else.
 */
fun timeLeft(spent: Long, fraction: Double, length: Long?): Long? {
    if (fraction < TooEarly || fraction >= 1 || spent <= 0) return null
    val whole = (spent / fraction).toLong()
    val likely = if (length != null && whole < length / FastestReader) length else whole
    return (likely * (1 - fraction)).toLong()
}

/** Round enough for a guess: to ten minutes, and to five in the last hour. */
fun roughly(millis: Long): Long {
    val step = if (millis >= Hour) 2 * Five else Five
    return ((millis / step.toDouble()).roundToLong() * step).coerceAtLeast(Five)
}

/**
 * The day the book ends when the reader goes on as in the last [days] days, in which they spent [lately]. Null when
 * they didn't read it, or when it would take so long that a date says nothing.
 */
fun finishDay(left: Long, lately: Long, days: Int, today: LocalDate): LocalDate? {
    if (lately <= 0 || days <= 0) return null
    val more = (left * days.toDouble() / lately).roundToLong()
    return if (more > LongestGuess) null else today.plusDays(more)
}

/** The hour of the day with the most reading in it. The time of a sitting is shared out over it by the clock. */
fun usualHour(sittings: List<Sitting>): Int? {
    val hours = LongArray(HoursInDay)
    for (sitting in sittings) {
        val end = sitting.endedAt + sitting.utcOffset
        var at = sitting.startedAt + sitting.utcOffset
        val long = end - at
        while (at < end) {
            val hour = at / Hour
            val until = minOf((hour + 1) * Hour, end)
            hours[(hour % HoursInDay).toInt()] += sitting.millis * (until - at) / long
            at = until
        }
    }
    return hours.indices.maxBy { hours[it] }.takeIf { hours[it] > 0 }
}

private const val HoursInDay = 24
private const val TooEarly = 0.01
private const val FastestReader = 3
private const val Five = 5 * 60_000L
private const val Hour = 60 * 60_000L
private const val LongestGuess = 365L
