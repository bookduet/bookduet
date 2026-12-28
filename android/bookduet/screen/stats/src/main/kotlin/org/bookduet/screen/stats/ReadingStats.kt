package org.bookduet.screen.stats

import dev.zacsweers.metro.Inject
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.bookduet.library.Goals
import org.bookduet.library.ReadingTime
import org.bookduet.library.Settings
import org.bookduet.library.Streak
import org.bookduet.store.AuthorTime
import org.bookduet.store.BookTime
import org.bookduet.store.Books
import org.bookduet.store.DayTime
import org.bookduet.store.GenreTime
import org.bookduet.store.RatedBook
import org.bookduet.store.Reading
import org.bookduet.store.Readings
import org.bookduet.store.Sittings
import org.bookduet.store.Spent
import org.bookduet.store.Stats
import org.bookduet.store.TimeSpent
import org.bookduet.store.Work

/** The time of one day or one year, [on] its first day. */
data class Stretch(val on: LocalDate, override val read: Long = 0, override val heard: Long = 0) : Spent

data class WeekStats(
    /** The last seven days, today last. */
    val days: List<Stretch>,
    /** The time of the seven days before them. */
    val before: Long,
    /** Null when the reader doesn't count days in a row. */
    val streak: Streak?,
    val finished: Int,
    /** Books a year, 0 without a goal. */
    val goal: Int,
    /** Minutes a day, 0 without a goal. */
    val dailyGoal: Int,
    val pagesAnHour: Int?,
    val usualHour: Int?
)

data class MonthStats(val today: LocalDate, val days: Map<Int, Spent>) {
    val month: YearMonth get() = YearMonth.from(today)
}

data class YearStats(
    val finished: Int,
    val goal: Int,
    val spent: TimeSpent,
    /** The genres with the most time, then all the others together under null. */
    val genres: List<GenreTime>,
    val best: List<RatedBook>,
    val awards: Int
)

data class AllStats(
    val finished: Int,
    val since: Int?,
    val spent: TimeSpent,
    val years: List<Stretch>,
    val authors: List<AuthorTime>
)

data class BookStats(
    val work: Work,
    val reading: Reading?,
    val spent: TimeSpent,
    val today: LocalDate,
    val began: LocalDate?,
    val left: Long?,
    val until: LocalDate?,
    val finishedOn: LocalDate?
)

/** What each screen of the stats shows, from the phone's database, as it changes. */
@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class ReadingStats(
    private val stats: Stats,
    private val time: ReadingTime,
    private val settings: Settings,
    private val books: Books,
    private val readings: Readings,
    private val sittings: Sittings,
    private val clock: Clock
) {
    val week: Flow<WeekStats> = time.today.flatMapLatest { today ->
        val day = today.toEpochDay()
        val goals = combine(settings.of(Goals.Yearly), settings.of(Goals.Daily), ::Pair)
        val monthAgo = today.minusDays(MonthBack).atStartOfDay(clock.zone).toInstant().toEpochMilli()
        val hour = sittings.between(monthAgo, Long.MAX_VALUE).map(::usualHour)
        val habits = combine(stats.pages(day - MonthBack, day), hour, ::Pair)
        combine(
            stats.days(day - 2 * Week + 1, day),
            time.streak,
            time.finishedThisYear,
            goals,
            habits
        ) { days, streak, finished, (goal, daily), (pages, hour) ->
            val (now, before) = days.partition { it.day > day - Week }
            val byDay = now.associateBy { it.day }
            WeekStats(
                days = (day - Week + 1..day).map { stretch(LocalDate.ofEpochDay(it), listOfNotNull(byDay[it])) },
                before = before.sumOf { it.millis },
                streak = streak,
                finished = finished,
                goal = goal,
                dailyGoal = daily,
                pagesAnHour = pages.takeIf { it.pages > 0 && it.millis > 0 }
                    ?.let { (it.pages * Hour.toDouble() / it.millis).roundToInt() },
                usualHour = hour
            )
        }
    }.flowOn(Dispatchers.Default)

    val month: Flow<MonthStats> = time.today.flatMapLatest { today ->
        val first = today.withDayOfMonth(1).toEpochDay()
        stats.days(first, first + today.lengthOfMonth() - 1).map { days ->
            MonthStats(today, days.associateBy { (it.day - first).toInt() + 1 })
        }
    }

    /** The books of [day], in the order they were read. */
    fun on(day: LocalDate): Flow<List<BookTime>> =
        stats.books(day.toEpochDay(), day.toEpochDay()).map { books -> books.sortedBy { it.firstAt } }

    val year: Flow<YearStats> = time.today.map { it.year }.distinctUntilChanged().flatMapLatest { year ->
        val from = LocalDate.ofYearDay(year, 1).toEpochDay()
        val to = LocalDate.ofYearDay(year + 1, 1).toEpochDay() - 1
        combine(
            combine(time.finishedThisYear, settings.of(Goals.Yearly), ::Pair),
            stats.days(from, to),
            stats.genres(from, to),
            stats.bestRated(time.startOf(year), time.startOf(year + 1), GoodStars, MostCovers),
            awards
        ) { (finished, goal), days, genres, best, awards ->
            YearStats(finished, goal, sumOf(days), withOther(genres), best, awards.earned.size)
        }
    }.flowOn(Dispatchers.Default)

    val all: Flow<AllStats> =
        combine(stats.days(), stats.finished(), stats.authors(MostAuthors)) { days, finished, authors ->
            val years = days.groupBy { LocalDate.ofEpochDay(it.day).year }
            val first = listOfNotNull(years.keys.minOrNull(), finished.lastOrNull()?.let { it.finishedOn.year })
            AllStats(
                finished = finished.size,
                since = first.minOrNull(),
                spent = sumOf(days),
                years = years.keys.minOrNull()?.let { from ->
                    (from..years.keys.max()).map { stretch(LocalDate.of(it, 1, 1), years[it].orEmpty()) }
                }.orEmpty(),
                authors = authors
            )
        }.flowOn(Dispatchers.Default)

    /** Comes whenever something was read or finished. */
    val changes: Flow<Unit> = stats.changes().map {}

    /** This year's. */
    val awards: Flow<Awards> = time.today.map { it.year }.distinctUntilChanged().flatMapLatest { year ->
        val from = LocalDate.ofYearDay(year, 1).toEpochDay()
        val to = LocalDate.ofYearDay(year + 1, 1).toEpochDay() - 1
        val habit = combine(time.habit, settings.of(Goals.Streak)) { habit, shown -> habit.takeIf { shown } }
        combine(
            stats.days(),
            stats.finished(),
            stats.seriesFinishedIn(),
            stats.firstNight(from, to, NightUntil, NightLeast),
            habit
        ) { days, finished, series, night, habit ->
            awardsOf(Year(year, days, finished, series, night, habit))
        }
    }.flowOn(Dispatchers.Default)

    /** The book to show first when none was asked for. */
    val lastRead: Flow<Long?> = stats.lastRead()

    fun book(work: Long): Flow<BookStats?> = time.today.flatMapLatest { today ->
        val weekAgo = today.toEpochDay() - Week + 1
        combine(
            books.work(work),
            readings.of(work),
            stats.ofBook(work),
            stats.hereInBook(work),
            stats.hereInBook(work, weekAgo)
        ) { found, reading, spent, here, lately ->
            val began = reading?.startedAt?.let(::dayOf)
            found?.let { BookStats(it, reading, spent, today, began, null, null, reading?.finishedOn) }
                ?.guessed(here, lately.millis)
        }
    }

    /** The books of this month, the one read last first. */
    val booksThisMonth: Flow<List<BookTime>> = time.today.flatMapLatest { today ->
        val first = today.withDayOfMonth(1)
        stats.books(first.toEpochDay(), first.plusMonths(1).toEpochDay() - 1)
    }

    private fun dayOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(clock.zone).toLocalDate()

    /** Goes by the time spent [here]: how far the reader came in it elsewhere isn't known. */
    private fun BookStats.guessed(here: TimeSpent, lately: Long): BookStats {
        if (finishedOn != null) return this
        val length = if (here.heard > here.read) work.minutes?.times(Minute) else work.pages?.times(SlowPage)
        val left = timeLeft(here.millis, reading?.fraction ?: 0.0, length)
        val days = began?.let { (today.toEpochDay() - it.toEpochDay() + 1).coerceIn(1, Week) } ?: Week
        return copy(left = left?.let(::roughly), until = left?.let { finishDay(it, lately, days.toInt(), today) })
    }

    private fun withOther(genres: List<GenreTime>): List<GenreTime> {
        val shown = genres.filter { it.genre != null }.take(MostGenres)
        val rest = genres.sumOf { it.millis } - shown.sumOf { it.millis }
        return if (rest > 0) shown + GenreTime(null, rest) else shown
    }

    private fun sumOf(days: List<DayTime>) = TimeSpent(days.sumOf { it.read }, days.sumOf { it.heard })

    private fun stretch(on: LocalDate, days: List<DayTime>) =
        Stretch(on, days.sumOf { it.read }, days.sumOf { it.heard })

    private companion object {
        const val Minute = 60_000L
        const val Hour = 60 * Minute
        const val Week = 7L

        /** Pace and the usual time go by the last 30 days, today included. */
        const val MonthBack = 29L
        const val GoodStars = 4
        const val MostCovers = 10
        const val MostGenres = 3
        const val MostAuthors = 3
        const val NightUntil = 4 * Hour
        const val NightLeast = 5 * Minute
        const val SlowPage = 90_000L
    }
}
