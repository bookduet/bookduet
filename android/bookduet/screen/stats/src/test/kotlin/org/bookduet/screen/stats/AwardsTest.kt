package org.bookduet.screen.stats

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import org.bookduet.library.Habit
import org.bookduet.store.DayTime
import org.bookduet.store.FinishedBook
import org.bookduet.store.SeriesSize
import org.junit.Test

class AwardsTest {

    private val zone = ZoneOffset.UTC
    private var made = 0L

    private fun day(date: String, hours: Int = 1): DayTime {
        val at = LocalDate.parse(date)
        val start = at.atStartOfDay(zone).toInstant().toEpochMilli()
        return DayTime(at.toEpochDay(), hours * Hour, 0, start, start + hours * Hour)
    }

    private fun finished(date: String, language: String? = "en", series: String? = null, minutes: Int = 60) =
        FinishedBook(
            made++, "Book", "A", series, language, null,
            LocalDate.parse(date).atTime(12, 0).toInstant(zone).toEpochMilli(), 0, null, minutes * Hour / 60
        )

    private fun year(
        days: List<DayTime> = emptyList(),
        finished: List<FinishedBook> = emptyList(),
        series: List<SeriesSize> = emptyList(),
        night: String? = null,
        habit: Habit? = Habit(5, 2, DayOfWeek.MONDAY)
    ) = awardsOf(Year(2026, days, finished, series, night?.let { LocalDate.parse(it).toEpochDay() }, habit))

    private fun Awards.on(what: AwardFor, number: Int) =
        earned.find { it.what == what && it.number == number }?.on?.toString()

    @Test
    fun `books earn an award on the day the last of them was finished`() {
        val awards = year(finished = (1..6).map { finished("2026-03-0$it") }.shuffled())
        assertThat(awards.on(AwardFor.Books, 5)).isEqualTo("2026-03-05")
        assertThat(awards.nextBooks).isEqualTo(10)
        assertThat(awards.books).isEqualTo(6)
    }

    @Test
    fun `a book that was only marked as finished earns nothing`() {
        val awards = year(finished = (1..9).map { finished("2026-03-0$it", minutes = 4) })
        assertThat(awards.earned).isEmpty()
        assertThat(awards.books).isEqualTo(0)
    }

    @Test
    fun `last year's books don't count for this one`() {
        assertThat(year(finished = (1..9).map { finished("2025-12-0$it") }).earned).isEmpty()
    }

    @Test
    fun `hours are those of this year, read and heard`() {
        val awards = year(
            listOf(day("2025-12-31", 20), day("2026-02-01", 20), day("2026-02-03", 20), day("2026-02-05", 20))
        )
        assertThat(awards.on(AwardFor.Hours, 50)).isEqualTo("2026-02-05")
    }

    @Test
    fun `days in a row may have begun last year, and give nothing when the reader doesn't count them`() {
        val days = listOf("2025-12-30", "2025-12-31") + (1..5).map { "2026-01-0$it" }
        assertThat(year(days.map { day(it) }).on(AwardFor.DaysInRow, 7)).isEqualTo("2026-01-05")
        assertThat(year(days.map { day(it) }, habit = null).earned).isEmpty()
    }

    @Test
    fun `languages count once, however a source writes them`() {
        val books = listOf(finished("2026-01-01", "en"), finished("2026-01-02", "eng"), finished("2026-01-03", "en-GB"))
        assertThat(year(finished = books + finished("2026-01-04", null)).earned).isEmpty()
        listOf("es" to "spa", "de" to "ger", "de" to "deu", "ro" to "rum", "fa" to "per", "en" to "und", "en" to "mul")
            .forEach { (one, other) ->
                val both = listOf(finished("2026-01-01", one), finished("2026-01-02", other))
                assertWithMessage("$one and $other").that(year(finished = both).earned).isEmpty()
            }
        val more = books + finished("2026-01-05", "ru")
        assertThat(year(finished = more).on(AwardFor.Languages, 2)).isEqualTo("2026-01-05")
    }

    @Test
    fun `a series is earned with its last book, whichever that was`() {
        val books = listOf("2025-06-01", "2026-04-01", "2026-05-01").map { finished(it, series = "S") }
        assertThat(year(finished = books, series = listOf(SeriesSize("S", "A", 3))).on(AwardFor.Series, 1))
            .isEqualTo("2026-05-01")
        val unfinished = year(finished = books, series = listOf(SeriesSize("S", "A", 4)))
        assertThat(unfinished.earned).isEmpty()
        assertThat(unfinished.series).isEqualTo(SeriesProgress("S", "A", 3, 4))
        // Two books aren't much of a series, and another author's is another one.
        assertThat(year(finished = books, series = listOf(SeriesSize("S", "B", 3))).series).isNull()
        assertThat(year(finished = books.take(1), series = listOf(SeriesSize("S", "A", 2))).series).isNull()
    }

    @Test
    fun `the highest of each kind comes first`() {
        val books = (10..28).map { finished("2026-03-$it") }
        val awards = year(finished = books, night = "2026-06-12")
        assertThat(awards.earned.map { it.what to it.number })
            .containsExactly(AwardFor.Books to 10, AwardFor.Night to 1, AwardFor.Books to 5).inOrder()
    }

    @Test
    fun `only an award that is new is news`() {
        val awards = year(finished = (1..5).map { finished("2026-03-0$it") }, night = "2026-01-01")
        assertThat(newsIn(awards, null)).isNull()
        assertThat(
            newsIn(awards, awards.earned.filter { it.what == AwardFor.Night }.toSet())?.what
        ).isEqualTo(AwardFor.Books)
        assertThat(newsIn(awards, awards.earned.toSet())).isNull()
        // Finished a day later than it said before, or a year.
        assertThat(newsIn(awards, awards.earned.map { it.copy(on = it.on.plusDays(1)) }.toSet())).isNull()
        assertThat(newsIn(awards, awards.earned.map { it.copy(on = it.on.minusYears(1)) }.toSet())).isNotNull()
    }

    private companion object {
        const val Hour = 3_600_000L
    }
}
