package org.bookduet.library.history

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.bookduet.store.Match
import org.bookduet.store.Past
import org.bookduet.store.PastGroup
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading
import org.bookduet.store.Sitting
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What a history adds to the finished books and the time read, also of books the reader doesn't have. */
@RunWith(RobolectricTestRunner::class)
class InStatisticsTest : WithHistories() {

    private val day = LocalDate.of(2026, 3, 1)

    private fun at(hour: Int, on: LocalDate = day) =
        LocalDateTime.of(on, LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()

    private fun sitting(hour: Int, on: LocalDate = day, heard: Boolean = false) =
        FoundSitting(at(hour, on), at(hour, on) + Half, Half, heard)

    private val salt = FoundPast(
        "Salt: Book One of the Harbour Series",
        "John Baker",
        finishedOn = day,
        opened = true,
        genres = listOf("Science Fiction"),
        sittings = listOf(sitting(9), sitting(20, heard = true))
    )

    private suspend fun use(vararg found: FoundPast) = bring(*found).also { histories.use(it) }

    private suspend fun sittings() = database.copying().run { sittings(touched(0, 100).map { it.id }) }

    private suspend fun waiting() = database.copying().touched(0, 100)

    private suspend fun finishedAt(title: String) =
        database.copying().run { touched(0, 100).find { it.title == title }?.let { readings(listOf(it.id)) } }
            ?.firstOrNull()?.finishedAt

    @Test
    fun `a book the reader doesn't have is finished on its day, and its time counts`() = runTest {
        val import = bring(salt)
        assertThat(waiting()).isEmpty()
        histories.use(import)
        val work = waiting().single()
        assertThat(work.title).isEqualTo("Salt")
        assertThat(work.gone).isTrue()
        assertThat(work.genres).contains("Science")
        assertThat(finishedAt("Salt")).isEqualTo(at(12))
        assertThat(sittings().map { Triple(it.kind, it.startedAt, it.millis) })
            .containsExactly(Triple(PlaceKind.Text, at(9), Half), Triple(PlaceKind.Audio, at(20), Half))
        assertThat(books.given(import).first().run { Triple(finished, millis, since) })
            .isEqualTo(Triple(1, 2 * Half, at(9)))
    }

    @Test
    fun `undo leaves nothing of it`() = runTest {
        histories.remove(use(salt))
        assertThat(waiting()).isEmpty()
        val left = "SELECT (SELECT count(*) FROM works) + (SELECT count(*) FROM past_sittings)"
        database.openHelper.readableDatabase.query(left).use {
            it.moveToFirst()
            assertThat(it.getInt(0)).isEqualTo(0)
        }
    }

    @Test
    fun `used twice it counts once`() = runTest {
        val import = use(salt)
        histories.use(import)
        assertThat(use(salt)).isEqualTo(import)
        assertThat(sittings()).hasSize(2)
        assertThat(waiting()).hasSize(1)
    }

    @Test
    fun `what doesn't count isn't in the statistics`() = runTest {
        val import = use(salt)
        books.count(listOf(row(import, "Salt").id), false)
        histories.use(import)
        assertThat(waiting()).isEmpty()
        assertThat(sittings()).isEmpty()
    }

    @Test
    fun `when it turns out which book it is, everything goes there`() = runTest {
        own("Жизнь Пи" to "Янн Мартел")
        val import = use(salt.copy(title = "Жизнь Пи", author = "Yann Martel"))
        val past = row(import, "Жизнь Пи")
        assertThat(past.match).isEqualTo(Match.Unsure)
        assertThat(waiting().single().id).isNotEqualTo(past.work)
        books.change(listOf(past.copy(match = Match.Found)))
        histories.use(import)
        assertThat(waiting().single().id).isEqualTo(past.work)
        assertThat(sittings().map { it.work }.distinct()).containsExactly(past.work)
    }

    @Test
    fun `a newer file is right about what was wrong`() = runTest {
        val other = FoundPast("Tide", "John Baker", finishedOn = day, sittings = listOf(sitting(11)))
        val import = use(salt, other, opened)
        books.count(listOf(row(import, "Emma").id), false)
        val same = bring(
            salt.copy(finishedOn = null, sittings = listOf(sitting(10))),
            other.copy(finishedOn = day.plusDays(1)),
            opened
        )
        assertThat(same).isEqualTo(import)
        assertThat(finishedAt("Salt")).isNull()
        assertThat(finishedAt("Tide")).isEqualTo(at(12, day.plusDays(1)))
        assertThat(sittings().map { it.startedAt }).containsExactly(at(10), at(11))
        assertThat(row(import, "Emma").counts).isFalse()
    }

    @Test
    fun `a file with only the latest books keeps the others`() = runTest {
        val tide = FoundPast("Tide", "John Baker", finishedOn = day, sittings = listOf(sitting(11)))
        val import = use(salt, tide, read)
        assertThat(use(tide)).isEqualTo(import)
        assertThat(finishedAt("Salt")).isEqualTo(at(12))
        assertThat(sittings()).hasSize(3)
    }

    @Test
    fun `an older version's two names for one book become one, with what the reader chose`() = runTest {
        val import = use(salt, opened)
        val row = row(import, "Salt")
        val old = Past(0, import, "Salt: Book One of the Harbour Series", "", counts = false, finished = true)
        books.change(listOf(old.copy(id = row.id)))
        books.keep(listOf(old.copy(author = "John Baker", same = "salt book 1|baker")))
        assertThat(use(salt, opened)).isEqualTo(import)
        assertThat(books.all(import).map { it.title }).containsExactly("Salt", "Emma")
        assertThat(row(import, "Salt").counts).isFalse()
    }

    @Test
    fun `a book only ticked off here gets its real day, and the tick back after an undo`() = runTest {
        own("Salt" to "John Baker", "Tide" to "John Baker")
        val tick = clock.millis()
        listOf("Salt", "Tide").forEach { database.readings().put(Reading(work(it), 1.0, finishedAt = tick)) }
        val here = Sitting("own", work("Tide"), PlaceKind.Text, tick - 4 * Half, tick, 2 * Half)
        database.copying().putSittings(listOf(here))
        val import = use(salt, salt.copy(title = "Tide", sittings = emptyList()))
        assertThat(reading("Salt")!!.finishedAt).isEqualTo(at(12))
        assertThat(reading("Tide")!!.finishedAt).isEqualTo(tick)
        histories.remove(import)
        assertThat(reading("Salt")!!.finishedAt).isEqualTo(tick)
        assertThat(reading("Salt")!!.fraction).isEqualTo(1.0)
    }

    @Test
    fun `two histories with the same reading count it once, also when one goes`() = runTest {
        val one = use(salt)
        val two = histories.bring("other", "Other", listOf(salt)).also { histories.use(it) }
        assertThat(sittings()).hasSize(2)
        histories.remove(one)
        assertThat(sittings()).hasSize(2)
        assertThat(finishedAt("Salt")).isEqualTo(at(12))
        histories.remove(two)
        assertThat(waiting()).isEmpty()
    }

    @Test
    fun `what was read here at the same time isn't counted again`() = runTest {
        own("Salt" to "John Baker")
        val here = Sitting("own", work("Salt"), PlaceKind.Text, at(9) + 1, at(10), Half)
        database.copying().putSittings(listOf(here))
        use(salt)
        assertThat(sittings().map { it.kind to it.startedAt })
            .containsExactly(PlaceKind.Text to at(9) + 1, PlaceKind.Audio to at(20))
    }

    @Test
    fun `it joins the book when a source brings it`() = runTest {
        use(salt)
        own("Salt" to "John Baker")
        assertThat(reading("Salt")!!.finishedAt).isEqualTo(at(12))
        assertThat(sittings().map { it.work }.distinct()).containsExactly(work("Salt"))
    }

    @Test
    fun `highlights of the device's own file keep the days and the time`() = runTest {
        val import = use(salt, read)
        val noted = FoundPast("Salt", "John Baker", opened = true, notes = listOf(FoundNote("text", null, day)))
        assertThat(use(noted, FoundPast("Чайка", "Антон Чехов", opened = true))).isEqualTo(import)
        assertThat(finishedAt("Salt")).isEqualTo(at(12))
        assertThat(sittings()).hasSize(2)
    }

    @Test
    fun `highlights and time go with a book that has a better name now`() = runTest {
        val noted = salt.copy(notes = listOf(FoundNote("text", null, day)))
        val import = use(noted, read)
        val old = row(import, "Salt")
        val before = "salt: book one|baker"
        books.change(listOf(old.copy(title = "Salt: Book One of the Harbour Series", same = before)))
        books.rename(import, old.same, before)
        assertThat(books.namesInUse(import)).containsExactly(before)
        // This one has neither.
        use(salt.copy(sittings = emptyList(), finishedOn = null), FoundPast("Чайка", "Антон Чехов", opened = true))
        assertThat(books.namesInUse(import)).containsExactly(old.same)
        assertThat(sittings()).hasSize(2)
    }

    @Test
    fun `a book that isn't in the newer file keeps its time and its highlights`() = runTest {
        val import = use(salt.copy(notes = listOf(FoundNote("text", null, day))), read, opened)
        // As an older version named it.
        val old = row(import, "Salt")
        books.change(listOf(old.copy(author = "")))
        use(read, opened)
        assertThat(books.namesInUse(import)).containsExactly(old.same)
        assertThat(sittings()).hasSize(2)
    }

    @Test
    fun `an author that is known by now is there`() = runTest {
        val import = use(salt.copy(author = ""), read)
        assertThat(use(salt, read)).isEqualTo(import)
        assertThat(row(import, "Salt").author).isEqualTo("John Baker")
    }

    @Test
    fun `one table of many only adds to what is known`() = runTest {
        val tide = FoundPast("Tide", "John Baker", finishedOn = day, sittings = listOf(sitting(11)))
        val reef = FoundPast("Reef", "John Baker", finishedOn = day)
        val import = use(salt, tide, reef)
        val newer = sitting(9, day.plusDays(1))
        // It knows when one was finished, of three.
        val table = listOf(salt.copy(sittings = listOf(sitting(9), newer))) +
            listOf(tide, reef).map { it.copy(finishedOn = null) }
        assertThat(use(*table.toTypedArray())).isEqualTo(import)
        assertThat(listOf("Salt", "Tide", "Reef").map { finishedAt(it) }).containsExactly(at(12), at(12), at(12))
        assertThat(sittings().map { it.startedAt }).containsExactly(at(9), newer.startedAt, at(11), at(20))
        assertThat(books.all(import)).hasSize(3)
    }

    @Test
    fun `what the reader said of a book moves with it when it turns out which one it is`() = runTest {
        own("Соль" to "Джон Бейкер")
        val import = use(salt)
        val waiting = waiting().single { it.title == "Salt" }.id
        val said = database.readings().of(waiting).first()!!.copy(stars = 4, finishedAt = at(15))
        database.readings().put(said)
        books.change(listOf(row(import, "Salt").copy(work = work("Соль"), match = Match.Found)))
        histories.use(import)
        assertThat(reading("Соль")!!.let { it.finishedAt to it.stars }).isEqualTo(at(15) to 4)
        assertThat(waiting().map { it.title }).containsExactly("Соль")
    }

    @Test
    fun `sittings that can't have been don't count`() = runTest {
        val good = sitting(9)
        use(
            salt.copy(
                sittings = listOf(
                    good,
                    good.copy(startedAt = 0, endedAt = Half),
                    sitting(9, LocalDate.of(2031, 1, 1)),
                    good.copy(startedAt = at(12), endedAt = at(11)),
                    good.copy(startedAt = at(13), endedAt = at(13, day.plusDays(2))),
                    good.copy(startedAt = at(15), endedAt = at(15) + 1),
                    good.copy(startedAt = at(16), endedAt = at(17), millis = -1)
                )
            )
        )
        assertThat(sittings().map { it.startedAt }).containsExactly(at(9))
    }

    @Test
    fun `an import that is gone isn't used`() = runTest {
        own("Salt" to "John Baker")
        val import = bring(salt)
        histories.remove(import)
        histories.use(import)
        assertThat(reading("Salt")).isNull()
        assertThat(database.imports().all().first()).isEmpty()
    }

    @Test
    fun `used and undone at once leaves nothing`() = runTest {
        repeat(5) {
            val import = use(salt, read, opened)
            withContext(Dispatchers.Default) {
                launch { histories.use(import) }
                launch { histories.remove(import) }
                launch { histories.countAgain() }
            }
            assertThat(waiting()).isEmpty()
        }
    }

    @Test
    fun `a book brought back from what was left out counts again`() = runTest {
        val import = use(salt)
        val row = row(import, "Salt")
        books.count(listOf(row.id), false)
        histories.use(import)
        val back = KeptOutBooks(books, histories)
        val undo = back.bringBack(books.keptOutIn(PastGroup.Read).single())
        assertThat(finishedAt("Salt")).isEqualTo(at(12))
        assertThat(sittings()).hasSize(2)
        undo.undo()
        assertThat(row(import, "Salt").counts).isFalse()
    }

    @Test
    fun `a day the reader cleared stays cleared when it turns out which book it is`() = runTest {
        own("Salt" to "John Baker", "Соль" to "Джон Бейкер")
        val import = use(salt)
        database.readings().put(reading("Salt")!!.copy(finishedAt = null, fraction = 0.0))
        books.change(listOf(row(import, "Salt").copy(work = work("Соль"), match = Match.Found)))
        histories.use(import)
        assertThat(reading("Соль")?.finishedAt).isNull()
        assertThat(sittings().map { it.work }.distinct()).containsExactly(work("Соль"))
    }

    private companion object {
        const val Half = 1_800_000L
    }
}
