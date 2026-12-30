package org.bookduet.library.history

import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.store.Import
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Match
import org.bookduet.store.Other
import org.bookduet.store.PastNote
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A history as the phone and our server hand it to each other. */
@RunWith(RobolectricTestRunner::class)
class KnownHistoryTest : WithHistories() {

    private val evening = LocalDateTime.of(2025, 5, 2, 21, 0).atZone(zone).toInstant().toEpochMilli()
    private val sitting = FoundSitting(evening, evening + 3_600_000, 3_000_000)
    private val whole = read.copy(
        isbn = "9785170800001",
        series = "Пьесы",
        startedOn = LocalDate.of(2025, 5, 1),
        opened = true,
        minutes = 50,
        genres = listOf("Classics"),
        sittings = listOf(
            sitting,
            sitting.copy(startedAt = evening + 7_200_000, endedAt = evening + 10_800_000, heard = true)
        )
    )
    private val said = SaidOfOthers(database.imports(), books, histories, clock)

    private suspend fun taken(vararg all: KnownPast, import: Long? = null) =
        histories.take(import, "lines", "Lines.zip", all.toList(), knownOf(import))!!.import

    private suspend fun knownOf(import: Long?) = import?.let { histories.known(it) }.orEmpty()

    @Test
    fun `comes out as it went in, on the reader's own books and in the statistics`() = runBlocking<Unit> {
        own("Чайка" to "Антон Чехов")
        val all = listOf(KnownPast(whole, key = "w7"), KnownPast(opened, counts = false, forChildren = true))
        val import = taken(*all.toTypedArray())
        assertThat(histories.known(import)).containsExactlyElementsIn(all)
        assertThat(reading("Чайка")!!.run { stars to finishedOn }).isEqualTo(5 to LocalDate.of(2025, 5, 3))
        assertThat(database.sittings().of(work("Чайка")).first().map { it.millis })
            .containsExactly(3_000_000L, 3_000_000L)
        val shown = books.imports().first().single()
        assertThat(shown.run { Triple(from.done, books, counting) }).isEqualTo(Triple(true, 2, 1))
    }

    @Test
    fun `is called as the phone calls such a file, and a table as the reader called it`() = runBlocking<Unit> {
        val file = books.brought(taken(KnownPast(read))).first()!!
        assertThat(file.from).isEqualTo(context.getString(android.R.string.copy))
        assertThat(histories.nameFor(file)).isEmpty()
        val table = books.brought(histories.take(null, "any", "mine.csv", listOf(KnownPast(read)))!!.import).first()!!
        assertThat(table.from to histories.nameFor(table)).isEqualTo("mine.csv" to "mine.csv")
        // A newer server may read what this app can't.
        val newer = books.brought(histories.take(null, "new", "New", listOf(KnownPast(read)))!!.import).first()!!
        assertThat(newer.from).isEqualTo("New")
    }

    @Test
    fun `takes the place of what was here, with what only the phone knows of it`() = runBlocking<Unit> {
        own("Чайка" to "Антон Чехов")
        val import = bring(whole, opened, bought)
        histories.use(import)
        val before = row(import, "Чайка")
        taken(KnownPast(whole.copy(stars = 2.0)), KnownPast(bought), import = import)
        val after = row(import, "Чайка")
        assertThat(after).isEqualTo(before.copy(stars = 2.0, gaveStars = 2))
        assertThat(reading("Чайка")!!.stars).isEqualTo(2)
        assertThat(books.all(import).map { it.title }).containsExactly("Чайка", "Persuasion")

        // The reader said on the website that it is another book.
        taken(KnownPast(whole, key = "w9"), import = import)
        assertThat(row(import, "Чайка").run { Triple(match, key, work) }).isEqualTo(Triple(Match.Found, "w9", null))
    }

    @Test
    fun `isn't touched when it is no longer what was merged`() = runBlocking<Unit> {
        val import = taken(KnownPast(read))
        val before = knownOf(import)
        bring(read, opened)
        assertThat(histories.take(import, "lines", "", listOf(KnownPast(bought)), before)).isNull()
        assertThat(books.all(import).map { it.title }).containsExactly(read.title, opened.title)

        histories.remove(import)
        assertThat(histories.take(import, "lines", "", listOf(KnownPast(bought)), before)).isNull()
        assertThat(database.imports().all().first()).isEmpty()

        said.refuse(Other(key = "w3", title = "Dull", author = "Nobody"))
        assertThat(histories.take(null, Import.Said, "", listOf(KnownPast(read)))).isNull()
        assertThat(database.imports().all().first()).hasSize(1)
    }

    @Test
    fun `joined with the same one from a copy it has the notes and matches of that`() = runBlocking<Unit> {
        own("Чайка" to "Антон Чехов", "Renamed" to "Nobody")
        val import = taken(KnownPast(read), KnownPast(opened))
        val copied = taken(KnownPast(read), KnownPast(opened))
        books.change(listOf(row(copied, opened.title).copy(match = Match.Found, work = work("Renamed"))))
        books.change(listOf(row(import, opened.title).copy(match = Match.Unsure, work = work("Чайка"))))
        books.addNotes(listOf(PastNote(copied, "n1", row(copied, opened.title).same, "words", null, 3)))
        val mark = Mark("past:$copied:n2", work("Чайка"), MarkKind.Highlight, false, "", 0.0, madeAt = 3, changedAt = 3)
        database.marks().put(mark)
        histories.join(copied, into = import)
        assertThat(database.imports().all().first().map { it.id }).containsExactly(import)
        assertThat(row(import, opened.title).work).isEqualTo(work("Renamed"))
        assertThat(database.marks().of(work("Renamed")).first().map { it.text }).containsExactly("words")
        assertThat(database.marks().of(work("Чайка")).first()).containsExactly(mark)
        assertThat(reading("Чайка")!!.stars).isEqualTo(5)

        // The same file, brought here, has the same highlights.
        books.addNotes(listOf(PastNote(import, "n2", row(import, "Чайка").same, "words", null, 3)))
        histories.use(import)
        assertThat(database.marks().of(work("Чайка")).first()).containsExactly(mark)
        assertThat(books.notes(import)).isEmpty()
    }

    @Test
    fun `a match made by hand passes on also when the server knows the book`() = runBlocking<Unit> {
        own("Renamed" to "Nobody")
        val import = taken(KnownPast(read, key = "w7"))
        val copied = taken(KnownPast(read))
        assertThat(row(import, "Чайка").work).isNull()
        books.change(listOf(row(copied, "Чайка").copy(match = Match.Found, work = work("Renamed"))))
        histories.use(copied)
        histories.join(copied, into = import)
        assertThat(row(import, "Чайка").work).isEqualTo(work("Renamed"))
        assertThat(row(import, "Чайка").key).isEqualTo("w7")
        assertThat(reading("Renamed")!!.stars).isEqualTo(5)
    }

    @Test
    fun `a highlight of two histories is there once, until both are gone`() = runBlocking<Unit> {
        own("Чайка" to "Антон Чехов")
        val (one, two) = List(2) { taken(KnownPast(read)) }
        listOf(one, two).forEach {
            books.addNotes(listOf(PastNote(it, "n", row(it, "Чайка").same, "words", null, 3)))
            histories.use(it)
        }
        suspend fun words() = database.marks().of(work("Чайка")).first().map { it.text }
        assertThat(words()).containsExactly("words")
        histories.remove(one)
        assertThat(words()).containsExactly("words")
        histories.remove(two)
        assertThat(words()).isEmpty()
    }

    @Test
    fun `has the same days when the reader has gone to the other side of the world`() = runBlocking<Unit> {
        val import = taken(KnownPast(whole.copy(isbn = null)))
        val there = Clock.fixed(clock.instant(), ZoneId.of("America/Los_Angeles"))
        val travelled = Histories(emptySet(), database.imports(), books, database.copying(), context, there)
        assertThat(travelled.known(import).single().book.finishedOn).isEqualTo(whole.finishedOn)
        val before = books.all(import)
        val _ = travelled.take(import, "lines", "", travelled.known(import), travelled.known(import))!!
        assertThat(books.all(import)).isEqualTo(before)
        assertThat(books.sittings(import).map { it.utcOffset }.distinct()).containsExactly(3_600_000)
    }

    @Test
    fun `what was said on the website of single books is in the statistics when it has a day`() = runBlocking<Unit> {
        said.refuse(Other(key = "w3", title = "Dull", author = "Nobody"))
        val import = database.imports().all().first().single().id
        val dune = FoundPast("Dune", "Frank Herbert", finishedOn = LocalDate.of(2025, 5, 3), stars = 4.0)
        val emma = FoundPast("Emma", "Jane Austen", finished = true)
        val both = listOf(KnownPast(dune, key = "w1"), KnownPast(emma))
        assertThat(histories.take(import, Import.Said, "", both, knownOf(import))!!.all).isEqualTo(knownOf(import))
        // What isn't for the reader stays the phone's own to say.
        assertThat(books.all(import).map { it.title }).containsExactly("Dull", "Dune", "Emma")
        assertThat(database.readings().finished().first().map { it.stars }).containsExactly(4)

        // What the reader says next on the phone counts there too, and can be undone.
        val other = Other(key = "w1", title = "Dune", author = "Frank Herbert")
        val undo = said.rate(other, 2)
        assertThat(database.readings().finished().first().map { it.stars }).containsExactly(2)
        undo.undo()
        assertThat(database.readings().finished().first().map { it.stars }).containsExactly(4)
        said.refuse(other)
        assertThat(database.readings().finished().first()).isEmpty()
        said.bringBack(said.of(other).first()!!)
        assertThat(database.readings().finished().first().map { it.stars }).containsExactly(4)
        said.bringBack(row(import, "Dull"))
        assertThat(books.all(import).map { it.title }).containsExactly("Dune", "Emma")
    }
}
