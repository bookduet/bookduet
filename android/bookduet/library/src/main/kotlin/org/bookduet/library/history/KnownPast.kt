package org.bookduet.library.history

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** A book of a history that the reader has gone through. */
data class KnownPast(
    val book: FoundPast,
    /** Whether it may shape suggestions, and is in the statistics. */
    val counts: Boolean = true,
    val forChildren: Boolean = false,
    /** What our server calls it, when it is known which book it is. */
    val key: String? = null
)

/** Noon, so that it is the same day wherever the reader goes. Null for a day that is yet to come. */
internal fun Clock.noonOf(day: LocalDate): Long? = day.atTime(LocalTime.NOON).atZone(zone).toInstant()
    .takeIf { it < Instant.now(this).plusSeconds(DaySeconds) }?.toEpochMilli()

/** The day of a [noonOf], also when that was in another part of the world: there it is the same day in Greenwich. */
internal fun Clock.dayAtNoon(noon: Long): LocalDate {
    val here = Instant.ofEpochMilli(noon).atZone(zone)
    return (if (here.toLocalTime() == LocalTime.NOON) here else here.withZoneSameInstant(ZoneOffset.UTC)).toLocalDate()
}

private const val DaySeconds = 86_400L
