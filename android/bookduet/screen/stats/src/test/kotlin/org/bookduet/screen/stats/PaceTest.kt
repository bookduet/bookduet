package org.bookduet.screen.stats

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import org.bookduet.store.PlaceKind
import org.bookduet.store.Sitting
import org.junit.Test

class PaceTest {

    private val today = LocalDate.of(2026, 12, 24)

    @Test
    fun `what is left follows from the time until here`() {
        // 235 minutes for 34% make 691 for the whole, and 456 for the rest.
        val left = timeLeft(235 * Minute, 0.34, 680 * Minute)!!
        assertThat(left / Minute).isEqualTo(456)
        assertThat(roughly(left)).isEqualTo(460 * Minute)
    }

    @Test
    fun `a book begun elsewhere goes by its length`() {
        // Ten minutes in this app, but already half way through a book of ten hours.
        assertThat(timeLeft(10 * Minute, 0.5, 600 * Minute)).isEqualTo(300 * Minute)
        assertThat(timeLeft(10 * Minute, 0.5, null)).isEqualTo(10 * Minute)
        // Twice as fast is still reading.
        assertThat(timeLeft(150 * Minute, 0.5, 600 * Minute)).isEqualTo(150 * Minute)
    }

    @Test
    fun `nothing is guessed at the start, at the end, or without time`() {
        assertThat(timeLeft(Minute, 0.005, 600 * Minute)).isNull()
        assertThat(timeLeft(Minute, 0.0, null)).isNull()
        assertThat(timeLeft(Minute, 1.0, null)).isNull()
        assertThat(timeLeft(0, 0.5, null)).isNull()
        assertThat(roughly(20_000)).isEqualTo(5 * Minute)
        assertThat(roughly(42 * Minute)).isEqualTo(40 * Minute)
    }

    @Test
    fun `the day it ends goes by the last days`() {
        // 456 minutes at 30 a day.
        assertThat(finishDay(456 * Minute, 210 * Minute, 7, today)).isEqualTo(LocalDate.of(2027, 1, 8))
        assertThat(finishDay(456 * Minute, 0, 7, today)).isNull()
        assertThat(finishDay(60_000 * Minute, Minute, 7, today)).isNull()
        assertThat(finishDay(0, Minute, 7, today)).isEqualTo(today)
    }

    private fun sat(day: Int, from: String, minutes: Long, ahead: Int = 0): Sitting {
        val start = today.withDayOfMonth(day).atTime(LocalTime.parse(from)).toInstant(ZoneOffset.ofHours(ahead))
        return Sitting(
            "$day $from",
            1,
            PlaceKind.Text,
            start.toEpochMilli(),
            start.toEpochMilli() + minutes * Minute,
            minutes * Minute,
            utcOffset = ahead * 60 * Minute.toInt()
        )
    }

    @Test
    fun `the usual hour has the most time in it, on the reader's own clock`() {
        assertThat(usualHour(emptyList())).isNull()
        val evenings = (1..5).map { sat(it, "20:55", 60) }
        assertThat(usualHour(evenings)).isEqualTo(21)
        assertThat(usualHour(evenings + sat(6, "10:00", 8 * 60))).isEqualTo(21)
        assertThat(usualHour(listOf(sat(1, "21:10", 30, ahead = 5), sat(2, "21:50", 10), sat(3, "08:00", 35))))
            .isEqualTo(21)
        // Past midnight, most of it after.
        assertThat(usualHour(listOf(sat(1, "23:40", 70)))).isEqualTo(0)
    }

    private companion object {
        const val Minute = 60_000L
    }
}
