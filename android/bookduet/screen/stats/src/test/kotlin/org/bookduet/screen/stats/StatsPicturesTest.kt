package org.bookduet.screen.stats

import java.time.LocalDate
import org.bookduet.library.Streak
import org.bookduet.nav.Period
import org.bookduet.store.AuthorTime
import org.bookduet.store.BookTime
import org.bookduet.store.FinishedBook
import org.bookduet.store.GenreTime
import org.bookduet.store.Mark
import org.bookduet.store.MarkInBook
import org.bookduet.store.MarkKind
import org.bookduet.store.RatedBook
import org.bookduet.store.Reading
import org.bookduet.store.TimeSpent
import org.bookduet.store.Work
import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StatsPicturesTest {

    private val today = LocalDate.of(2026, 12, 24)

    private fun minutes(read: Int, heard: Int) = TimeSpent(read * Minute, heard * Minute)

    private val week = WeekStats(
        days = listOf(20 to 40, 30 to 0, 0 to 55, 25 to 35, 0 to 45, 40 to 20, 15 to 15).mapIndexed { index, day ->
            Stretch(today.minusDays(6L - index), day.first * Minute, day.second * Minute)
        },
        before = 290 * Minute,
        streak = Streak(12, 31),
        finished = 17,
        goal = 24,
        dailyGoal = 0,
        pagesAnHour = 42,
        usualHour = 21
    )

    private fun time(work: Long, title: String, read: Int, heard: Int, finished: Boolean = false) =
        BookTime(work, title, null, read * Minute, heard * Minute, 0, 0, if (finished) 1L else null)

    @Test
    fun week() = checkPictures("week") { StatsScreen(Period.Week, {}, {}) { WeekPart(week) {} } }

    @Test
    fun `week with a daily goal and no streak`() = checkPictures("week_goal") {
        StatsScreen(Period.Week, {}, {}) { WeekPart(week.copy(dailyGoal = 45, streak = null, goal = 0)) {} }
    }

    @Test
    fun month() {
        val days = listOf(0, 20, 45, 0, 20, 20, 45, 0, 0, 25, 40, 40, 20, 50, 90, 15, 20, 60, 30, 55, 60, 45, 60, 30)
        val month = MonthStats(today, days.mapIndexed { day, time -> day + 1 to minutes(time, 0) }.toMap())
        val books = listOf(time(1, "Белая гвардия", 15, 0), time(2, "Жизнь Пи", 0, 15))
        checkPictures("month") {
            StatsScreen(Period.Month, {}, {}) { MonthPart(month, today, books, {}, {}) }
        }
    }

    @Test
    fun year() {
        val genres = listOf("Fantasy" to 72, "Классика" to 49, "Проза" to 36, null to 39)
        val best = listOf("Жизнь Пи", "Белая гвардия", "The Guns of Avalon", "Ананасная вода")
        val year = YearStats(
            17,
            24,
            minutes(74 * 60, 122 * 60),
            genres.map { (name, hours) -> GenreTime(name, hours * 60 * Minute) },
            best.mapIndexed { index, title -> RatedBook(index.toLong(), title, null) },
            9
        )
        checkPictures("year") { StatsScreen(Period.Year, {}, {}) { YearPart(year) {} } }
    }

    @Test
    fun all() {
        val years = listOf(84 to 108, 130 to 184, 74 to 122).mapIndexed { index, (read, heard) ->
            Stretch(LocalDate.of(2024 + index, 1, 1), read * 60 * Minute, heard * 60 * Minute)
        }
        val authors = listOf(
            AuthorTime("Terry Pratchett", 12, 96 * 60 * Minute),
            AuthorTime("Roger Zelazny", 6, 41 * 60 * Minute),
            AuthorTime("Сергей Лукьяненко", 3, 30 * 60 * Minute)
        )
        val all = AllStats(61, 2024, minutes(288 * 60, 414 * 60), years, authors)
        checkPictures("all") { StatsScreen(Period.All, {}, {}) { AllPart(all) {} } }
    }

    @Test
    fun goals() = checkPictures("goals") { GoalsScreen(GoalsNow(), NoChanges, {}) }

    @Test
    fun notes() {
        fun mark(id: String, kind: MarkKind, text: String?, note: String? = null, audio: Boolean = false) = NoteOn(
            MarkInBook(
                Mark(
                    id, if (audio) 2 else 1, kind, audio, "18760000", 0.1, text, note,
                    chapter = if (audio) "Глава 31" else "Глава 1", madeAt = 1
                ),
                if (audio) "Жизнь Пи" else "Белая гвардия",
                ""
            ),
            today
        )
        val marks = listOf(
            mark("1", MarkKind.Highlight, "Но дни и в мирные и в кровавые годы летят как стрела…"),
            mark("2", MarkKind.Highlight, "звезда пастушеская — вечерняя Венера", "ask grandfather about this."),
            mark("3", MarkKind.Bookmark, null, audio = true)
        )
        checkPictures("notes") { NotesScreen(FoundNotes(38, marks), "", today, {}, {}, {}) }
        checkPictures("share_notes") { ShareNotesSheet(marks, null, { _, _ -> }, { _, _ -> }) }
    }

    @Test
    fun finished() {
        fun book(work: Long, title: String, on: LocalDate, stars: Int?, hours: Int) =
            FinishedOn(FinishedBook(work, title, "", null, null, null, 0, 0, stars, hours * 60 * Minute), on)
        val books = listOf(
            book(1, "Ананасная вода", today.withDayOfMonth(18), 4, 6),
            book(2, "Nine Princes in Amber", today.withDayOfMonth(14), 5, 5),
            book(3, "Emma", LocalDate.of(2026, 11, 20), null, 11)
        )
        checkPictures("finished") { FinishedScreen(books, today, {}, { _, _ -> }, {}, {}) }
    }

    @Test
    fun `time by book`() {
        val book = BookStats(
            Work(1, "Жизнь Пи", "Янн Мартел", addedAt = 0),
            Reading(1, 0.34),
            minutes(0, 235),
            today,
            today.minusDays(9),
            460 * Minute,
            LocalDate.of(2027, 1, 8),
            null
        )
        val others = listOf(
            time(2, "Белая гвардия", 15, 0),
            time(3, "Ананасная вода", 360, 0, finished = true),
            time(4, "Nine Princes in Amber", 300, 0, finished = true)
        )
        checkPictures("time_by_book") { BookTimeScreen(book, others, {}, {}) }
    }

    @Test
    fun awards() {
        fun on(month: Int) = LocalDate.of(2026, month, 1)
        val earned = listOf(
            Award(AwardFor.Books, 10, on(5)),
            Award(AwardFor.Hours, 100, on(7)),
            Award(AwardFor.DaysInRow, 31, on(8)),
            Award(AwardFor.Languages, 2, on(3)),
            Award(AwardFor.Series, 1, on(10)),
            Award(AwardFor.Night, 1, on(6)),
            Award(AwardFor.Books, 5, on(3)),
            Award(AwardFor.Hours, 50, on(4)),
            Award(AwardFor.DaysInRow, 7, on(8))
        )
        val awards = Awards(earned, 17, 25, SeriesProgress("Discworld", "Terry Pratchett", 12, 41))
        checkPictures("awards") { AwardsScreen(awards, false, {}, {}, {}) }
    }

    private object NoChanges : GoalChanges {
        override fun yearly(books: Int) = Unit
        override fun daily(minutes: Int) = Unit
        override fun streak(on: Boolean) = Unit
        override fun dayFrom(minutes: Int) = Unit
        override fun restDays(days: Int) = Unit
        override fun remind(on: Boolean) = Unit
        override fun remindAt(minutes: Int) = Unit
        override fun clear() = Unit
    }

    private companion object {
        const val Minute = 60_000L
    }
}
