package org.bookduet.store

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.system.measureNanoTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StatsTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val stats = database.stats()
    private var made = 0

    @After
    fun close() = database.close()

    private suspend fun add(vararg books: FoundBook) = database.books().add("s", books.toList(), 1)

    private fun book(title: String, author: String = "A", genres: List<String> = emptyList(), series: String? = null) =
        FoundBook(title, title, author, listOf(FoundFile("epub")), genres = genres, series = series)

    /** [start] and [end] are on the reader's own clock, which is [hours] ahead of UTC. */
    @Suppress("LongParameterList")
    private suspend fun sat(
        start: String,
        end: String,
        minutes: Int,
        work: Long = 1,
        kind: PlaceKind = PlaceKind.Text,
        hours: Int = 0,
        pages: Int = 0,
        id: String = "${made++}"
    ) {
        val offset = ZoneOffset.ofHours(hours)
        fun at(time: String) = LocalDateTime.parse(time).toInstant(offset).toEpochMilli()
        database.sittings().put(
            Sitting(
                id,
                work,
                kind,
                at(start),
                at(end),
                minutes * Minute,
                pages,
                utcOffset = offset.totalSeconds * 1_000
            )
        )
    }

    private fun day(date: String) = LocalDate.parse(date).toEpochDay()

    @Test
    fun `reading and listening are summed by day, apart`() = runTest {
        add(book("War"))
        sat("2026-12-24T20:00", "2026-12-24T20:30", 20)
        sat("2026-12-24T21:00", "2026-12-24T21:15", 15, kind = PlaceKind.Audio)
        sat("2026-12-23T09:00", "2026-12-23T09:10", 10)
        val days = stats.days().first()
        assertThat(days.map { Triple(it.day, it.read, it.heard) }).containsExactly(
            Triple(day("2026-12-23"), 10 * Minute, 0L),
            Triple(day("2026-12-24"), 20 * Minute, 15 * Minute)
        ).inOrder()
        assertThat(days.last().lastAt - days.last().firstAt).isEqualTo(75 * Minute)
        assertThat(stats.days(day("2026-12-24"), day("2026-12-24")).first()).hasSize(1)
    }

    @Test
    fun `a sitting past midnight counts for both days, to the last millisecond`() = runTest {
        add(book("War"))
        sat("2026-12-23T23:40", "2026-12-24T00:40", 30, hours = 3)
        val days = stats.days().first()
        assertThat(days.map { it.day to it.read })
            .containsExactly(day("2026-12-23") to 10 * Minute, day("2026-12-24") to 20 * Minute).inOrder()
        assertThat(days[0].lastAt).isEqualTo(days[1].firstAt)
        assertThat(stats.days(day("2026-12-24"), day("2026-12-24")).first().single().read).isEqualTo(20 * Minute)
    }

    @Test
    fun `a day is the one the reader had there, wherever they are now`() = runTest {
        add(book("War"))
        // Half past eleven in the evening in Los Angeles is the next morning in London and the next evening in Tokyo.
        sat("2026-07-01T23:30", "2026-07-01T23:40", 10, hours = -7)
        sat("2026-07-02T00:10", "2026-07-02T00:20", 10, hours = 9)
        assertThat(stats.days().first().map { it.day }).containsExactly(day("2026-07-01"), day("2026-07-02")).inOrder()
    }

    @Test
    fun `time by book, genre and author`() = runTest {
        add(
            book("War", "Tolstoy", listOf("Classics", "War")),
            book("Emma", "Austen", listOf("classics")),
            book("Notes", "Tolstoy")
        )
        sat("2026-12-01T10:00", "2026-12-01T11:00", 60, work = 1)
        sat("2026-12-02T10:00", "2026-12-02T11:00", 30, work = 1, kind = PlaceKind.Audio)
        sat("2026-12-03T10:00", "2026-12-03T11:00", 40, work = 2)
        sat("2026-12-04T10:00", "2026-12-04T11:00", 5, work = 3)
        val december = day("2026-12-01") to day("2026-12-31")
        assertThat(stats.books(december.first, december.second).first().map { it.title to it.millis }).containsExactly(
            "Notes" to 5 * Minute,
            "Emma" to 40 * Minute,
            "War" to 90 * Minute
        ).inOrder()
        val genres = stats.genres(december.first, december.second).first()
        assertThat(genres.map { it.genre?.lowercase() to it.millis })
            .containsExactly("classics" to 130 * Minute, null to 5 * Minute).inOrder()
        assertThat(stats.authors(1).first()).containsExactly(AuthorTime("Tolstoy", 2, 95 * Minute))
        assertThat(stats.ofBook(1).first()).isEqualTo(TimeSpent(60 * Minute, 30 * Minute))
        assertThat(stats.ofBook(1, day("2026-12-02")).first()).isEqualTo(TimeSpent(0, 30 * Minute))
        assertThat(stats.ofBook(4).first()).isEqualTo(TimeSpent(0, 0))
    }

    @Test
    fun `pages and the first night`() = runTest {
        add(book("War"))
        sat("2026-12-01T21:10", "2026-12-01T21:40", 30, pages = 21, hours = 5)
        sat("2026-12-02T21:50", "2026-12-02T22:20", 30, pages = 21)
        sat("2026-12-03T08:00", "2026-12-03T08:50", 50, kind = PlaceKind.Audio)
        val all = day("2026-12-01") to day("2026-12-31")
        assertThat(stats.pages(all.first, all.second).first()).isEqualTo(PagesRead(42, 60 * Minute))
        assertThat(stats.pages(0, 1).first()).isEqualTo(PagesRead(0, 0))
        assertThat(stats.firstNight(all.first, all.second, 240 * Minute, 5 * Minute).first()).isNull()
        sat("2026-12-05T23:30", "2026-12-06T00:30", 60)
        assertThat(stats.firstNight(all.first, all.second, 240 * Minute, 5 * Minute).first())
            .isEqualTo(day("2026-12-06"))
    }

    @Test
    fun `what a history brought counts as time, but says nothing of pages or of a book that is open here`() = runTest {
        add(book("War"), book("Old"))
        sat("2026-12-01T21:00", "2026-12-01T21:30", 30, pages = 20)
        sat("2026-12-02T23:00", "2026-12-03T01:00", 120, id = "past:Text:1:war")
        sat("2026-12-03T10:00", "2026-12-03T11:00", 60, work = 2, id = "past:Text:2:old")
        assertThat(stats.days().first().sumOf { it.read }).isEqualTo(210 * Minute)
        assertThat(stats.pages(0, 1_000_000).first()).isEqualTo(PagesRead(20, 30 * Minute))
        assertThat(stats.ofBook(1).first().read).isEqualTo(150 * Minute)
        assertThat(stats.hereInBook(1).first().read).isEqualTo(30 * Minute)
        assertThat(stats.lastRead().first()).isEqualTo(1)
    }

    @Test
    fun `finished books come with their time, and a series with how far it is`() = runTest {
        add(book("One", series = "S"), book("Two", series = "S"), book("Three", series = "T"))
        sat("2026-12-01T10:00", "2026-12-01T11:00", 60, work = 1)
        database.readings().put(Reading(1, finishedAt = 50, stars = 5, openedAt = 40, finishedOffset = 0))
        database.readings().put(Reading(2, stars = 3, openedAt = 30))
        val finished = stats.finished().first().single()
        assertThat(finished.title to finished.millis).isEqualTo("One" to 60 * Minute)
        assertThat(stats.finishedCount(0, 0).first()).isEqualTo(1)
        assertThat(stats.finishedCount(1, 9).first()).isEqualTo(0)
        assertThat(stats.seriesFinishedIn().first()).containsExactly(SeriesSize("S", "A", 2))
        assertThat(stats.bestRated(0, 100, 4, 9).first().map { it.title }).containsExactly("One")
    }

    @Test
    fun `a series keeps the books that were read and then removed`() = runTest {
        add(*Array(6) { book("Book $it", series = "S") })
        (1L..3L).forEach { database.readings().put(Reading(it, finishedAt = it)) }
        database.books().add("s", (3..5).map { book("Book $it", series = "S") }, 2)
        database.books().dropUnseen("s", 2, false)
        assertThat(database.books().search("Book").size).isEqualTo(3)
        assertThat(stats.seriesFinishedIn().first()).containsExactly(SeriesSize("S", "A", 6))
    }

    @Test
    fun `a series that is only in a history has no size`() = runTest {
        val names = listOf("One", "Two", "Three").map { Named(it, "A", series = "S") }
        val works = database.copying().worksOf(names, 1)
        works.forEach { database.readings().put(Reading(it, finishedAt = 1)) }
        val import = database.imports().start(Import(0, "kindle", "Kindle", 7, true))
        database.imports().put(works.map { Past(0, import, "$it", "A", finished = true, gaveTo = it) })
        assertThat(stats.seriesFinishedIn().first()).isEmpty()
        add(book("Four", series = "S"))
        assertThat(stats.seriesFinishedIn().first()).containsExactly(SeriesSize("S", "A", 4))
    }

    @Test
    fun `the book read last is one that isn't finished, when there is one`() = runTest {
        assertThat(stats.lastRead().first()).isNull()
        add(book("One"), book("Two"))
        sat("2026-12-01T10:00", "2026-12-01T11:00", 60, work = 1)
        sat("2026-12-02T10:00", "2026-12-02T11:00", 60, work = 2)
        database.readings().put(Reading(2, finishedAt = 50))
        assertThat(stats.lastRead().first()).isEqualTo(1)
        database.readings().put(Reading(1, finishedAt = 60))
        assertThat(stats.lastRead().first()).isEqualTo(2)
    }

    @Test
    fun `notes come by book, the one marked last first`() = runTest {
        add(book("Old"), book("New"))
        fun mark(id: String, work: Long, fraction: Double, at: Long) =
            Mark(id, work, MarkKind.Highlight, at = "x", fraction = fraction, madeAt = at)
        listOf(
            mark("a", 1, 0.5, 1),
            mark("b", 2, 0.9, 2),
            mark("c", 2, 0.1, 3),
            mark("d", 1, 0.2, 9).copy(deleted = true)
        )
            .forEach { database.marks().put(it) }
        assertThat(stats.marks().first().map { it.mark.id }).containsExactly("c", "b", "a").inOrder()
        assertThat(stats.markCount().first()).isEqualTo(3)
    }

    @Test
    fun `twenty years of sittings are summed at once`() = runTest {
        add(*Array(300) { book("Book $it", "Author ${it % 90}", listOf("Genre ${it % 12}")) })
        val start = LocalDate.parse("2006-12-25").atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        database.openHelper.writableDatabase.run {
            beginTransaction()
            repeat(Sittings) {
                val at = start + it * 525L * Minute
                execSQL(
                    "INSERT INTO sittings (id, work, kind, startedAt, endedAt, millis, pages, sent, utcOffset) " +
                        "VALUES ('$it', ${1 + it % 300}, '${if (it % 2 == 0) "Text" else "Audio"}', $at, " +
                        "${at + 40 * Minute}, ${30 * Minute}, 20, 0, 0)"
                )
            }
            setTransactionSuccessful()
            endTransaction()
        }
        val all = stats.days().first()
        assertThat(all.sumOf { it.millis }).isEqualTo(Sittings * 30 * Minute)
        listOf(
            "days" to suspend { stats.days().first() },
            "a year's genres" to suspend { stats.genres(day("2026-01-01"), day("2026-12-31")).first() },
            "authors" to suspend { stats.authors(3).first() },
            "a month's books" to suspend { stats.books(day("2026-12-01"), day("2026-12-31")).first() },
            "finished" to suspend { stats.finished().first() }
        ).forEach { (what, ask) ->
            val taken = List(3) { measureNanoTime { ask() } / 1_000_000 }.min()
            println("$what: $taken ms")
            assertWithMessage("milliseconds for $what").that(taken).isLessThan(200)
        }
    }

    private companion object {
        const val Minute = 60_000L
        const val Sittings = 20_000
    }
}
