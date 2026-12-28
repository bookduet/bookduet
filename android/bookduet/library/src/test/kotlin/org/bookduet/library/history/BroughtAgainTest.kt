package org.bookduet.library.history

import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.store.Mark
import org.bookduet.store.Match
import org.bookduet.store.Reading
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The same history once more, two of them with the same books, and what the reader changed in between. */
@RunWith(RobolectricTestRunner::class)
class BroughtAgainTest : WithHistories() {

    private val emma = FoundPast("Emma", "Jane Austen", stars = 5.0, finishedOn = LocalDate.of(2025, 5, 3))
    private val newer = emma.copy(stars = 3.0, finishedOn = LocalDate.of(2026, 5, 3))

    private fun noon(day: LocalDate?) = day!!.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private suspend fun use(vararg found: FoundPast) = bring(*found).also { histories.use(it) }

    private suspend fun useOther(vararg found: FoundPast) =
        histories.bring("other", "Other", found.toList()).also { histories.use(it) }

    private suspend fun change(how: (Reading) -> Reading) = database.readings().put(how(reading("Emma")!!))

    private suspend fun said() = reading("Emma")?.let { it.finishedAt to it.stars }

    // What it gives

    @Test
    fun `a newer file brings the date and the stars up to date, and undo takes them back`() = runTest {
        own("Emma" to "Jane Austen")
        use(emma)
        val import = use(newer)
        assertThat(said()).isEqualTo(noon(newer.finishedOn) to 3)
        histories.remove(import)
        assertThat(reading("Emma")).isNull()
    }

    @Test
    fun `the same file in another time zone can be undone`() = runTest {
        own("Emma" to "Jane Austen")
        use(emma)
        val far = ZoneId.of("America/Los_Angeles")
        val there = Clock.fixed(LocalDateTime.of(2026, 12, 24, 21, 5).atZone(far).toInstant(), far)
        val travelled = Histories(emptySet(), database.imports(), books, database.copying(), context, there)
        val import = travelled.bring("lines", "Lines", listOf(emma))
        travelled.use(import)
        travelled.remove(import)
        assertThat(reading("Emma")).isNull()
    }

    @Test
    fun `stars the reader gave stay theirs when a newer file says the same`() = runTest {
        own("Emma" to "Jane Austen")
        use(emma.copy(stars = 3.0))
        change { it.copy(stars = 4) }
        val import = use(emma.copy(stars = 4.0))
        histories.remove(import)
        assertThat(said()).isEqualTo(null to 4)
    }

    @Test
    fun `what the reader cleared stays cleared`() = runTest {
        own("Emma" to "Jane Austen")
        val one = use(emma)
        val two = useOther(emma)
        change { it.copy(finishedAt = null, fraction = 0.0, stars = null) }
        use(emma)
        assertThat(said()).isEqualTo(null to null)
        use(newer)
        assertThat(said()).isEqualTo(null to null)
        histories.use(two)
        assertThat(said()).isEqualTo(null to null)
        histories.remove(one)
        assertThat(said()).isEqualTo(null to null)
    }

    @Test
    fun `what no longer counts is taken back`() = runTest {
        own("Emma" to "Jane Austen")
        val import = use(emma)
        books.count(listOf(row(import, "Emma").id), false)
        histories.use(import)
        assertThat(reading("Emma")).isNull()
        books.count(listOf(row(import, "Emma").id), true)
        histories.use(import)
        assertThat(said()).isEqualTo(noon(emma.finishedOn) to 5)
    }

    @Test
    fun `two histories that each gave something leave nothing behind`() = runTest {
        own("Emma" to "Jane Austen")
        val stars = use(emma.copy(finishedOn = null))
        val date = useOther(emma)
        assertThat(said()).isEqualTo(noon(emma.finishedOn) to 5)
        histories.remove(stars)
        assertThat(said()).isEqualTo(noon(emma.finishedOn) to 5)
        histories.remove(date)
        assertThat(reading("Emma")).isNull()
    }

    @Test
    fun `books picked as liked get no stars from another import`() = runTest {
        own("Emma" to "Jane Austen")
        LikedBooks(database.imports(), books, clock).pick("Emma", "Jane Austen", work("Emma"), null)
        val table = (histories.open(HistoryFile("a.csv") { "Name\nDracula".byteInputStream() }) as Came.Table).import
        val import = histories.readTable(table, histories.table(table)!!.second.guess)
        assertThat(reading("Emma")).isNull()
        histories.remove(import)
        assertThat(reading("Emma")).isNull()
    }

    @Test
    fun `an undo that is cut short can be done again`() = runTest {
        own("Emma" to "Jane Austen")
        val import = use(emma)
        val sql = database.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER stop BEFORE DELETE ON readings BEGIN SELECT RAISE(ABORT, 'stopped'); END")
        val cut = runCatching { histories.remove(import) }
        assertThat(cut.isFailure).isTrue()
        sql.execSQL("DROP TRIGGER stop")
        histories.remove(import)
        assertThat(reading("Emma")).isNull()
    }

    // What was marked in it

    private val marked = FoundPast(
        "Emma",
        "Jane Austen",
        opened = true,
        notes = listOf("one", "two", "three").map { FoundNote(it, null, LocalDate.of(2020, 1, 2)) }
    )

    private suspend fun marks(): Map<String?, Mark> = database.marks().all().first().associateBy { it.text }

    @Test
    fun `what the reader did with a highlight outlives another import, and an undo`() = runTest {
        own("Emma" to "Jane Austen")
        val import = bring(marked)
        database.marks().put(marks().getValue("one").copy(note = "Ask her", colour = 2, changedAt = clock.millis()))
        database.marks().put(marks().getValue("two").copy(deleted = true, changedAt = clock.millis()))
        bring(marked)
        assertThat(marks().keys).containsExactly("one", "three")
        assertThat(marks().getValue("one").let { it.note to it.colour }).isEqualTo("Ask her" to 2)
        histories.remove(import)
        assertThat(marks().keys).containsExactly("one")
    }

    @Test
    fun `highlights wait until the reader says which book it is`() = runTest {
        own("Жизнь Пи" to "Янн Мартел")
        val import = bring(marked.copy("Жизнь Пи", "Yann Martel"))
        histories.use(import)
        assertThat(marks()).isEmpty()
        val past = row(import, "Жизнь Пи")
        assertThat(past.match).isEqualTo(Match.Unsure)
        books.change(listOf(past.copy(match = Match.Found)))
        repeat(2) { histories.use(import) }
        assertThat(marks().values.map { it.work }).containsExactly(past.work, past.work, past.work)
        histories.remove(import)
        assertThat(marks()).isEmpty()
    }

    @Test
    fun `a book that is there twice keeps the highlights of both`() = runTest {
        own("Emma" to "Jane Austen")
        bring(marked, marked.copy(author = "Austen, Jane", notes = listOf(FoundNote("four", null, null))))
        assertThat(marks().keys).containsExactly("one", "two", "three", "four")
    }

    @Test
    fun `highlights come to a book that left the library, and are there when it is back`() = runTest {
        own("Emma" to "Jane Austen")
        histories.use(bring(marked.copy(notes = emptyList())))
        database.books().removeSource("s", keepSaved = false)
        bring(marked)
        own("Emma" to "Jane Austen")
        assertThat(marks().values.map { it.work }.distinct()).containsExactly(work("Emma"))
    }

    // What isn't to be read

    @Test
    fun `a file that swallows its rows is damaged`() {
        assertThrows(HistoryProblem.Damaged::class.java) {
            runTest { histories.open(HistoryFile("a.csv") { SwallowsRows.byteInputStream() }) }
        }
    }

    private companion object {
        const val SwallowsRows = "Title,Author\n\"Good\" Soldier,Ford\nEmma,Austen\nDracula,Stoker\n"
    }
}
