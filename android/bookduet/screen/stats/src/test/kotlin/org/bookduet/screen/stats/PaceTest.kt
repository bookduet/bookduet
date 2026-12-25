package org.bookduet.screen.stats

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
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

    @Test
    fun `the reminder comes at the reader's time, also when the clocks change`() {
        val london = ZoneId.of("Europe/London")
        val nine = 21 * 60
        val evening = ZonedDateTime.of(2026, 12, 24, 20, 30, 0, 0, london)
        assertThat(untilNext(nine, evening).toMinutes()).isEqualTo(30)
        assertThat(untilNext(nine, evening.plusMinutes(30)).toHours()).isEqualTo(24)
        // The night of 28 March 2027 has an hour less.
        assertThat(untilNext(nine, ZonedDateTime.of(2027, 3, 27, 21, 0, 0, 0, london)).toHours()).isEqualTo(23)
    }

    private companion object {
        const val Minute = 60_000L
    }
}
