package org.bookduet.screen.stats

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.bookduet.library.Habit
import org.bookduet.store.DayTime
import org.bookduet.store.FinishedBook
import org.bookduet.store.SeriesSize

/** What awards are given for, in the order they are shown, with how much of it earns one. */
@Suppress("MagicNumber") // Named by the kind of award.
enum class AwardFor(val steps: List<Int>) {
    Books(listOf(5, 10, 25, 50, 100)),
    Hours(listOf(50, 100, 250, 500, 1_000)),
    DaysInRow(listOf(7, 31, 100, 365)),
    Languages(listOf(2, 3, 5)),
    Series(listOf(1)),
    Night(listOf(1))
}

data class Award(val what: AwardFor, val number: Int, val on: LocalDate)

/** The awards of one year, and what is closest to the next ones. */
data class Awards(
    val earned: List<Award>,
    val books: Int,
    /** How many books earn the next award; null after the last. */
    val nextBooks: Int?,
    /** The unfinished series that the reader has read the most of. */
    val series: SeriesProgress?
)

data class SeriesProgress(val name: String, val author: String, val read: Int, val of: Int)

/** What the awards of a year are worked out from. [days] and [finished] are those of all time. */
data class Year(
    val number: Int,
    val zone: ZoneId,
    val days: List<DayTime>,
    val finished: List<FinishedBook>,
    val series: List<SeriesSize>,
    /** The first day with reading after midnight. */
    val firstNight: Long?,
    /** Null when the reader doesn't count days in a row: then there is no award for it either. */
    val habit: Habit?
)

/** Only what was really read in the app counts: marking a shelf of old books as finished earns nothing. */
fun awardsOf(year: Year): Awards {
    val read = year.finished.filter { it.millis >= RealReading }.sortedBy { it.finishedAt }
    val books = read.filter { year.dayOf(it).year == year.number }
    val languages = books.filter { it.language != null }.distinctBy { it.language?.lowercase()?.take(2) }
    val whole = year.wholeSeries(read).filter { it.year == year.number }
    val reached = mapOf(
        AwardFor.Books to stepsOf(AwardFor.Books, books.map(year::dayOf)),
        AwardFor.Hours to year.hours(),
        AwardFor.DaysInRow to year.daysInRow(),
        AwardFor.Languages to stepsOf(AwardFor.Languages, languages.map(year::dayOf)),
        AwardFor.Series to stepsOf(AwardFor.Series, whole),
        AwardFor.Night to stepsOf(AwardFor.Night, listOfNotNull(year.firstNight?.let(LocalDate::ofEpochDay)))
    )
    // The highest of each kind first; the steps before it follow.
    val highest = reached.values.mapNotNull { it.lastOrNull() }
    return Awards(
        earned = highest + reached.values.flatMap { it.dropLast(1).asReversed() },
        books = books.size,
        nextBooks = AwardFor.Books.steps.firstOrNull { it > books.size },
        series = year.unfinishedSeries(read)
    )
}

/** When the first, second and further ones came earns each step of [what]. */
private fun stepsOf(what: AwardFor, came: List<LocalDate>): List<Award> =
    what.steps.mapNotNull { step -> came.getOrNull(step - 1)?.let { Award(what, step, it) } }

private fun Year.dayOf(book: FinishedBook): LocalDate = Instant.ofEpochMilli(book.finishedAt).atZone(zone).toLocalDate()

private fun Year.hours(): List<Award> {
    var sum = 0L
    val sums = days.filter { LocalDate.ofEpochDay(it.day).year == number }.map { day ->
        sum += day.millis
        day.day to sum
    }
    return AwardFor.Hours.steps.mapNotNull { step ->
        sums.firstOrNull { it.second >= step * Hour }?.let {
            Award(
                AwardFor.Hours,
                step,
                LocalDate.ofEpochDay(it.first)
            )
        }
    }
}

private fun Year.daysInRow(): List<Award> {
    val inRow = habit?.inRow(days).orEmpty().filter { LocalDate.ofEpochDay(it.day).year == number }
    return AwardFor.DaysInRow.steps.mapNotNull { step ->
        inRow.firstOrNull { it.number >= step }?.let { Award(AwardFor.DaysInRow, step, LocalDate.ofEpochDay(it.day)) }
    }
}

private fun Year.countIn(read: List<FinishedBook>) = series.filter { it.yours >= SmallestSeries }.associateWith { one ->
    read.filter { it.series == one.series && it.author == one.author }
}

/** When each series was read to its end. */
private fun Year.wholeSeries(read: List<FinishedBook>): List<LocalDate> =
    countIn(read).filter { (series, books) -> books.size >= series.yours }.map { dayOf(it.value.last()) }.sorted()

private fun Year.unfinishedSeries(read: List<FinishedBook>): SeriesProgress? =
    countIn(read).filter { (series, books) -> books.isNotEmpty() && books.size < series.yours }
        .maxByOrNull { it.value.size }
        ?.let { (series, books) -> SeriesProgress(series.series, series.author, books.size, series.yours) }

private const val Hour = 3_600_000L
private const val RealReading = 5 * 60_000L
private const val SmallestSeries = 3
