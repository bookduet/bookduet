package org.bookduet.library

import android.content.Context
import androidx.paging.testing.asSnapshot
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.PlaceKind
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProgressTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private var minute = 0
    private var zone: ZoneOffset = ZoneOffset.UTC

    /** How much later it is each time one looks. */
    private var tick = 0
    private var ticks = 0L
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = this@ProgressTest.zone
        override fun withZone(zone: ZoneId) = this
        override fun instant(): Instant = Instant.ofEpochMilli(minute * 60_000L + 1 + ticks).also { ticks += tick }
    }
    private val books = database.books()
    private val readings = database.readings()
    private val progress = Progress(books, readings, database.places(), database.sittings(), clock)
    private val shelf = RoomShelf(books, readings)
    private val opinions = RoomOpinions(readings, database.places(), clock) {}

    @After
    fun close() = database.close()

    private suspend fun two() = books.add(
        "s",
        listOf("War" to "Tolstoy", "Emma" to "Austen").map { (title, author) ->
            FoundBook(title, title, author, listOf(FoundFile("epub")))
        },
        1
    )

    private suspend fun turn(fraction: Double, work: Long = 1, kind: PlaceKind = PlaceKind.Text) =
        progress.at(Here(work, kind, fraction, "at $fraction"))

    @Test
    fun `turning pages keeps the place and counts the time`() = runTest {
        two()
        turn(0.1)
        minute = 2
        turn(0.2)
        minute = 3
        turn(0.3)
        assertThat(database.places().of(1).first().single().at).isEqualTo("at 0.3")
        assertThat(shelf.book(1).first()!!.reading!!.fraction).isEqualTo(0.3)
        val sitting = database.sittings().of(1).first().single()
        assertThat(sitting.millis).isEqualTo(3 * 60_000)
        assertThat(sitting.pages).isEqualTo(2)
    }

    @Test
    fun `a page left open for an hour counts as five minutes`() = runTest {
        two()
        turn(0.1)
        minute = 60
        turn(0.2)
        assertThat(database.sittings().of(1).first().sumOf { it.millis }).isEqualTo(5 * 60_000)
    }

    @Test
    fun `one page after midnight isn't a day of reading`() = runTest {
        two()
        // From 22:30 to 23:00, a page each minute; the next one at 00:50.
        for (at in 22 * 60 + 30..23 * 60) {
            minute = at
            turn(at / 2_000.0)
        }
        minute = 24 * 60 + 50
        turn(0.8)
        val days = database.stats().days().first()
        assertThat(days.map { it.day to it.read / 60_000 }).containsExactly(0L to 35L)
        assertThat(database.sittings().of(1).first().sumOf { it.pages }).isEqualTo(31)
    }

    @Test
    fun `time that was cleared stays gone while the book goes on`() = runTest {
        two()
        turn(0.1, kind = PlaceKind.Audio)
        minute = 1
        turn(0.2, kind = PlaceKind.Audio)
        progress.clear()
        minute = 2
        turn(0.3, kind = PlaceKind.Audio)
        minute = 3
        turn(0.4, kind = PlaceKind.Audio)
        assertThat(database.sittings().of(1).first().single().millis).isEqualTo(60_000)
    }

    @Test
    fun `a book left open overnight is another sitting in the morning`() = runTest {
        two()
        turn(0.1)
        minute = 1
        turn(0.2)
        minute = 9 * 60
        turn(0.3)
        assertThat(database.sittings().of(1).first().map { it.millis }).containsExactly(60_000L, 0L).inOrder()
    }

    @Test
    fun `a sitting keeps how far the phone's clock was ahead`() = runTest {
        two()
        zone = ZoneOffset.ofHours(9)
        turn(0.1)
        assertThat(database.sittings().of(1).first().single().utcOffset).isEqualTo(9 * 60 * 60_000)
    }

    @Test
    fun `what follows a stop, another book or a voice is another sitting`() = runTest {
        two()
        turn(0.1)
        progress.stopped()
        minute = 100
        turn(0.1)
        turn(0.1, kind = PlaceKind.Audio)
        turn(0.1, work = 2)
        assertThat(database.sittings().of(1).first().map { it.millis }).containsExactly(0L, 0L, 0L)
        assertThat(database.sittings().of(2).first()).hasSize(1)
    }

    @Test
    fun `the book opened last comes first and is the one to go on with`() = runTest {
        two()
        turn(0.1, work = 1)
        minute = 1
        turn(0.4, work = 2)
        assertThat(shelf.lastOpened().first()!!.work.title).isEqualTo("Emma")
        assertThat(shelf.books(Shown()).asSnapshot().map { it.work.title }).containsExactly("Emma", "War").inOrder()
    }

    @Test
    fun `a finished book isn't one to go on with, until that is undone`() = runTest {
        two()
        turn(0.4)
        val undo = opinions.finish(listOf(1))
        assertThat(shelf.lastOpened().first()).isNull()
        assertThat(shelf.count(Shown(finished = true)).first()).isEqualTo(1)
        undo.undo()
        assertThat(shelf.lastOpened().first()!!.reading!!.fraction).isEqualTo(0.4)
        assertThat(shelf.count(Shown(finished = true)).first()).isEqualTo(0)
    }

    @Test
    fun `a book finished by mistake can be opened as new`() = runTest {
        two()
        opinions.finish(listOf(1))
        opinions.notFinished(listOf(1))
        assertThat(shelf.count(Shown(unread = true)).first()).isEqualTo(2)
    }

    @Test
    fun `finishing by mistake doesn't lose how far the reader was`() = runTest {
        two()
        turn(0.4)
        opinions.finish(listOf(1))
        opinions.notFinished(listOf(1))
        assertThat(shelf.lastOpened().first()!!.reading!!.fraction).isEqualTo(0.4)
    }

    @Test
    fun `the last page of a book is nothing to go on from`() = runTest {
        two()
        turn(0.4, kind = PlaceKind.Audio)
        minute = 1
        turn(1.0)
        opinions.finish(listOf(1))
        opinions.notFinished(listOf(1))
        assertThat(readings.of(1).first()!!.fraction).isEqualTo(0.0)
    }

    @Test
    fun `nobody says when a book read elsewhere was begun`() = runTest {
        two()
        opinions.finish(listOf(1))
        assertThat(readings.of(1).first()!!.startedAt).isNull()
    }

    @Test
    fun `book and narrator are rated apart, and a rating can be taken back`() = runTest {
        two()
        opinions.rate(1, 4)
        opinions.rate(1, 2, narrator = true)
        val undo = opinions.rate(1, null)
        assertThat(readings.of(1).first()!!.stars).isNull()
        assertThat(readings.of(1).first()!!.narratorStars).isEqualTo(2)
        undo.undo()
        assertThat(readings.of(1).first()!!.stars).isEqualTo(4)
    }

    @Test
    fun `a book that isn't to one's taste is on that list`() = runTest {
        two()
        opinions.notMyTaste(listOf(2))
        assertThat(shelf.books(Shown(notMyTaste = true)).asSnapshot().single().work.title).isEqualTo("Emma")
    }

    private suspend fun page() = database.places().of(1).first().find { it.kind == PlaceKind.Text }

    @Test
    fun `a voice that knows the text moves the page with it`() = runTest {
        two()
        progress.heard(Here(1, PlaceKind.Audio, 0.5, "1000", chapter = "Two"), "epubcfi(/6/4)", textOf = 3)

        assertThat(page()!!.at).isEqualTo("epubcfi(/6/4)")
        assertThat(page()!!.fraction).isEqualTo(0.5)
        assertThat(page()!!.chapter).isEqualTo("Two")
        assertThat(page()!!.copy).isEqualTo(3)
    }

    @Test
    fun `a narrator moves the page as far, but not off the page it is on`() = runTest {
        two()
        turn(0.5)
        progress.heard(Here(1, PlaceKind.Audio, 0.502, "1000"))
        assertThat(page()!!.at).isEqualTo("at 0.5")

        progress.heard(Here(1, PlaceKind.Audio, 0.51, "1100"))
        assertThat(page()!!.at).isEmpty()
        assertThat(page()!!.fraction).isEqualTo(0.51)
    }

    @Test
    fun `the page that follows a voice is never the later of the two`() = runTest {
        two()
        tick = 3
        progress.heard(Here(1, PlaceKind.Audio, 0.5, "1000"))
        val voice = database.places().of(1).first().first { it.kind == PlaceKind.Audio }
        assertThat(page()!!.seenAt).isEqualTo(voice.seenAt - Progress.Behind)
    }
}
