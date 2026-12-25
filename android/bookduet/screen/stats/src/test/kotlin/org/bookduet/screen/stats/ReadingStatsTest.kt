package org.bookduet.screen.stats

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.bookduet.library.Goals
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReadingStatsTest {

    private val world = WithDatabase()
    private val readings = world.database.readings()

    @After
    fun close() = world.database.close()

    @Test
    fun `a new reader sees zeros and nothing that isn't known`() = runTest {
        val week = world.stats.week.first()
        assertThat(week.days.map { it.on }).isEqualTo((18..24).map { LocalDate.of(2026, 12, it) })
        assertThat(week.days.sumOf { it.millis } + week.before).isEqualTo(0)
        assertThat(week.streak?.now).isEqualTo(0)
        assertThat(week.pagesAnHour).isNull()
        assertThat(week.usualHour).isNull()
        assertThat(world.stats.year.first().genres).isEmpty()
        assertThat(world.stats.all.first().since).isNull()
        assertThat(world.stats.awards.first().earned).isEmpty()
        assertThat(world.stats.lastRead.first()).isNull()
    }

    @Test
    fun `a week is seven days, compared with the seven before`() = runTest {
        world.add("Emma")
        listOf("2026-12-10", "2026-12-11", "2026-12-17", "2026-12-18", "2026-12-24")
            .forEachIndexed { index, day -> world.sat("${day}T10:00", 10 shl index) }
        val week = world.stats.week.first()
        assertThat(week.before).isEqualTo((20 + 40) * Minute)
        assertThat(week.days.map { it.millis / Minute }).containsExactly(80L, 0L, 0L, 0L, 0L, 0L, 160L).inOrder()
    }

    @Test
    fun `without the streak nothing says how many days it is`() = runTest {
        world.add("Emma")
        (10..24).forEach { world.sat("2026-12-${it}T10:00", 30) }
        assertThat(world.stats.week.first().streak?.now).isEqualTo(15)
        assertThat(world.stats.awards.first().earned.map { it.what }).containsExactly(AwardFor.DaysInRow)
        world.settings.set(Goals.Streak, false)
        assertThat(world.stats.week.first().streak).isNull()
        assertThat(world.stats.awards.first().earned).isEmpty()
    }

    @Test
    fun `a streak outlives a flight and the change to summer time`() = runTest {
        world.settings.set(Goals.RestDays, 0)
        world.add("Emma")
        // On 28 March the night in London is an hour shorter.
        listOf("2026-03-27T23:30", "2026-03-28T23:50", "2026-03-29T00:20", "2026-03-30T08:00")
            .forEach { world.sat(it, 10) }
        world.zone = ZoneId.of("Asia/Tokyo")
        world.sat("2026-03-31T22:00", 10)
        world.now = LocalDateTime.parse("2026-03-31T23:00")
        assertThat(world.time.streak.first()?.now).isEqualTo(5)
        // Back over the date line it is still the 30th, but the 31st was already read in.
        world.zone = ZoneId.of("America/Los_Angeles")
        world.now = LocalDateTime.parse("2026-03-30T20:00")
        assertThat(world.time.streak.first()?.now).isEqualTo(5)
        assertThat(world.stats.week.first().days.last().on).isEqualTo(LocalDate.of(2026, 3, 31))
    }

    @Test
    fun `the calendar has the days of this month and their books`() = runTest {
        world.add("Emma", "War")
        world.sat("2026-11-30T23:50", 20)
        world.sat("2026-12-31T10:00", 5)
        world.sat("2026-12-24T19:00", 15, work = 2)
        world.sat("2026-12-24T20:00", 15, work = 1, kind = PlaceKind.Audio)
        val month = world.stats.month.first()
        assertThat(month.days.mapValues { it.value.millis / Minute }).containsExactly(1, 10L, 24, 30L, 31, 5L)
        assertThat(world.stats.on(month.today).first().map { it.title }).containsExactly("War", "Emma").inOrder()
    }

    @Test
    fun `a book begun this week goes by the days since then`() = runTest {
        world.add("Emma")
        world.sat("2026-12-23T10:00", 30)
        world.sat("2026-12-24T10:00", 30)
        readings.put(Reading(1, 0.1, startedAt = millis("2026-12-23T10:00")))
        val book = world.stats.book(1).first()!!
        // An hour for a tenth leaves nine, at half an hour a day.
        assertThat(book.left).isEqualTo(9 * 60 * Minute)
        assertThat(book.until).isEqualTo(LocalDate.of(2027, 1, 11))
        readings.put(Reading(1, 1.0, startedAt = 1, finishedAt = millis("2026-12-24T11:00")))
        val finished = world.stats.book(1).first()!!
        assertThat(finished.left).isNull()
        assertThat(finished.finishedOn).isEqualTo(LocalDate.of(2026, 12, 24))
    }

    @Test
    fun `a finished date can be changed, taken off and brought back`() = runTest {
        world.add("Emma")
        val at = millis("2026-12-18T21:30")
        readings.put(Reading(1, 1.0, finishedAt = at, stars = 4))
        world.database.places().put(Place(1, Place.ThisDevice, PlaceKind.Text, 0.7, "x", seenAt = 5))
        val moved = world.finished.move(1, LocalDate.of(2025, 7, 1))
        assertThat(world.finished.all.first().single().on).isEqualTo(LocalDate.of(2025, 7, 1))
        moved.undo()
        assertThat(readings.of(1).first()!!.finishedAt).isEqualTo(at)
        val gone = world.finished.forget(1)
        assertThat(world.finished.all.first()).isEmpty()
        assertThat(readings.of(1).first()).isEqualTo(Reading(1, 0.7, stars = 4))
        gone.undo()
        assertThat(readings.of(1).first()).isEqualTo(Reading(1, 1.0, finishedAt = at, stars = 4))
    }

    @Test
    fun `notes are found by any of their words, whatever their capitals`() = runTest {
        world.add("Emma", "Ёлка")
        fun mark(id: String, work: Long, text: String?, note: String? = null) =
            Mark(id, work, MarkKind.Highlight, at = "x", fraction = 0.1, text = text, note = note, madeAt = 1)
        listOf(
            mark("a", 1, "Handsome, clever and rich", "Ask her"),
            mark("b", 2, "Вечерняя Венера"),
            mark("c", 2, null)
        )
            .forEach { world.database.marks().put(it) }
        suspend fun found(words: String) = world.notes.found(flowOf(words)).first().marks.map { it.found.mark.id }
        assertThat(found("rich CLEVER")).containsExactly("a")
        assertThat(found("ask")).containsExactly("a")
        assertThat(found("венера")).containsExactly("b")
        assertThat(found("елка")).containsExactly("b", "c")
        assertThat(found("rich венера")).isEmpty()
        assertThat(found(" ")).hasSize(3)
    }

    private fun millis(time: String) = LocalDateTime.parse(time).atZone(world.zone).toInstant().toEpochMilli()

    private companion object {
        const val Minute = 60_000L
    }
}
