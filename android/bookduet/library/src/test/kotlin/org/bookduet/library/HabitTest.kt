package org.bookduet.library

import com.google.common.truth.Truth.assertThat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.bookduet.store.DayTime
import org.bookduet.store.TimeSpent
import org.junit.Test

class HabitTest {

    private val habit = Habit(countsFrom = 5, restDays = 2, weekStart = DayOfWeek.MONDAY)

    /** Reading on a day of December 2026, in which the 7th, 14th and 21st are Mondays. */
    private fun day(day: Int, minutes: Int = 30, heard: Int = 0, hour: Int = 20, ahead: Int = 0): DayTime {
        val at = LocalDateTime.of(2026, 12, day, hour, 0).toInstant(ZoneOffset.ofHours(ahead)).toEpochMilli()
        return DayTime(epoch(day), minutes * Minute, heard * Minute, at, at + (minutes + heard) * Minute)
    }

    private fun epoch(day: Int) = LocalDate.of(2026, 12, day).toEpochDay()

    private fun Habit.of(vararg days: Int, today: Int) = streak(days.map { day(it) }, epoch(today), late(today))

    /** The end of [day] in London. */
    private fun late(day: Int) = (epoch(day) + 1) * 24 * 60 * Minute - 1

    @Test
    fun `days one after the other are a row, and the longest is remembered`() {
        val strict = habit.copy(restDays = 0)
        assertThat(strict.of(1, 2, 3, 4, 10, 11, today = 11)).isEqualTo(Streak(2, 4))
        assertThat(strict.of(today = 11)).isEqualTo(Streak(0, 0))
    }

    @Test
    fun `today isn't missed until it is over`() {
        val strict = habit.copy(restDays = 0)
        assertThat(strict.of(9, 10, today = 11).now).isEqualTo(2)
        assertThat(strict.of(9, 10, today = 12).now).isEqualTo(0)
    }

    @Test
    fun `a day counts from five minutes, read and heard together`() {
        assertThat(habit.counts(day(1, minutes = 2, heard = 3))).isTrue()
        assertThat(habit.counts(TimeSpent(5 * Minute - 1, 0))).isFalse()
        val row = habit.copy(restDays = 0).streak(listOf(day(1), day(2, minutes = 4), day(3)), epoch(3), late(3))
        assertThat(row).isEqualTo(Streak(1, 1))
    }

    @Test
    fun `two rest days a week don't end a row and don't count, the third does`() {
        // Tuesday and Thursday off.
        assertThat(habit.of(7, 9, 11, 12, 13, today = 13)).isEqualTo(Streak(5, 5))
        // Saturday too.
        assertThat(habit.of(7, 9, 11, 13, today = 13)).isEqualTo(Streak(1, 3))
        // Four in a row, but two in each week: Saturday to Tuesday.
        assertThat(habit.of(10, 11, 16, 17, today = 17)).isEqualTo(Streak(4, 4))
        // With weeks from Sunday the same days are one in the first and three in the second.
        assertThat(habit.copy(weekStart = DayOfWeek.SUNDAY).of(10, 11, 16, 17, today = 17)).isEqualTo(Streak(2, 2))
    }

    @Test
    fun `rest days since the last reading count too`() {
        assertThat(habit.of(14, 15, 16, today = 19).now).isEqualTo(3)
        assertThat(habit.of(14, 15, 16, today = 20).now).isEqualTo(0)
        assertThat(habit.of(14, 16, today = 18).now).isEqualTo(2)
        assertThat(habit.of(14, 16, today = 19).now).isEqualTo(0)
    }

    @Test
    fun `a new row starts with all its rest days`() {
        // Monday to Wednesday missed; then only Friday.
        assertThat(habit.of(3, 10, 12, 13, today = 13)).isEqualTo(Streak(3, 3))
    }

    @Test
    fun `a year without reading ends a row at once`() {
        val days = listOf(day(1), day(1).copy(day = epoch(1) + 100_000, firstAt = Long.MAX_VALUE / 2))
        assertThat(habit.streak(days, epoch(1) + 100_000, Long.MAX_VALUE / 2)).isEqualTo(Streak(1, 1))
    }

    @Test
    fun `the day that the date line took isn't missed`() {
        val strict = habit.copy(restDays = 0)
        // Thursday evening in Los Angeles, then Saturday morning in Sydney, 15 hours later.
        val flown = listOf(day(17, hour = 22, ahead = -8), day(19, hour = 8, ahead = 11))
        assertThat(strict.streak(flown, epoch(19), late(19)).now).isEqualTo(2)
        // The same dates at home are 34 hours apart.
        val home = listOf(day(17, hour = 22), day(19, hour = 8))
        assertThat(strict.streak(home, epoch(19), late(19)).now).isEqualTo(1)
    }

    @Test
    fun `who flew back over the date line is still in the day they have read in`() {
        assertThat(Habit.today(epoch(24), epoch(25))).isEqualTo(epoch(25))
        assertThat(Habit.today(epoch(24), epoch(24))).isEqualTo(epoch(24))
        assertThat(Habit.today(epoch(24), null)).isEqualTo(epoch(24))
        // A clock that was once wrong by years doesn't make it so for good.
        assertThat(Habit.today(epoch(24), epoch(24) + 900)).isEqualTo(epoch(24))
    }

    @Test
    fun `each day in a row has its number`() {
        assertThat(habit.inRow(listOf(day(1), day(2), day(3, minutes = 1), day(4))))
            .containsExactly(DayInRow(epoch(1), 1), DayInRow(epoch(2), 2), DayInRow(epoch(4), 3)).inOrder()
    }

    @Test
    fun `the daily goal is met by reading and listening together, and never when it is off`() {
        assertThat(Habit.met(TimeSpent(20 * Minute, 10 * Minute), 30)).isTrue()
        assertThat(Habit.met(TimeSpent(20 * Minute, 9 * Minute), 30)).isFalse()
        assertThat(Habit.met(TimeSpent(20 * Minute, 0), 0)).isFalse()
    }

    private companion object {
        const val Minute = 60_000L
    }
}
