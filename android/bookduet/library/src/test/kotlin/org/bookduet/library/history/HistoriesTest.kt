package org.bookduet.library.history

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Match
import org.bookduet.store.Past
import org.bookduet.store.PastGroup
import org.bookduet.store.Reading
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HistoriesTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val zone = ZoneId.of("Europe/London")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 21, 5).atZone(zone).toInstant(), zone)
    private val books = database.pastBooks()

    /** Each line of its files is a title and an author, with stars and a day when there are any. */
    private object Lines : HistoryFormat {
        override val id = "lines"
        override val name = android.R.string.copy
        override fun read(file: HistoryFile) = file.open().reader().readLines().takeIf { it.first() == "lines" }
            ?.drop(1)?.map { line ->
                val cells = line.split('|') + listOf("", "")
                FoundPast(cells[0], cells[1], stars = starsOf(cells[2]), finishedOn = dayOf(cells[3]))
            }
    }

    /** Takes the first column as titles. */
    private object Any : HistoryFormat, AnyTable {
        override val id = "any"
        override val name = android.R.string.copy
        override val table = this
        override fun look(file: HistoryFile) = file.open().sheet()
            ?.let { TableLook(it.columns, 1, emptyList(), Columns(0), emptyMap(), emptySet()) }
        override fun read(file: HistoryFile, columns: Columns) =
            file.open().sheet()!!.rows.map { FoundPast(it[columns.title!!], "") }.toList()
    }

    private val histories = Histories(setOf(Lines, Any), database.imports(), books, context, clock)

    @After
    fun close() = database.close()

    private fun file(text: String, name: String = "a") = HistoryFile(name) { text.byteInputStream() }

    private suspend fun own(
        vararg names: Pair<String, String>,
        genres: List<String> = emptyList(),
        isbn: String? = null
    ) = database.books().add(
        "s",
        names.map { (title, author) ->
            FoundBook(title, title, author, listOf(FoundFile("epub")), genres = genres, isbn = isbn)
        },
        1
    )

    private suspend fun work(title: String) = database.books().search(title).first().id

    private suspend fun reading(title: String) = database.readings().of(work(title)).first()

    private suspend fun row(import: Long, title: String): Past = books.all(import).first { it.title == title }

    private val read = FoundPast("Чайка", "Антон Чехов", stars = 4.5, finishedOn = LocalDate.of(2025, 5, 3))
    private val opened = FoundPast("Emma", "Jane Austen", opened = true)
    private val bought = FoundPast("Persuasion", "Jane Austen")
    private val childrens = FoundPast("The Gruffalo", "Julia Donaldson", finished = true)

    private suspend fun bring(vararg found: FoundPast) = histories.bring("lines", "Lines", found.toList())

    @Test
    fun `at first it counts what was read or begun, except by children`() = runTest {
        val import = bring(read, opened, bought, childrens)
        val parts = books.parts(import).first().associate { it.part to it.counting }
        assertThat(parts).containsExactly(
            PastGroup.Read,
            1,
            PastGroup.Started,
            1,
            PastGroup.Children,
            0,
            PastGroup.Unopened,
            0
        )
        assertThat(books.counting(import).first()).isEqualTo(2)
    }

    @Test
    fun `the genres of one's own copy tell a children's book`() = runTest {
        own("Чайка" to "Антон Чехов", genres = listOf("Детектив"))
        own("Emma" to "Jane Austen", genres = listOf("Детская литература"))
        val import = bring(read, opened)
        assertThat(row(import, "Чайка").forChildren).isFalse()
        assertThat(row(import, "Emma").let { it.forChildren to it.counts }).isEqualTo(true to false)
    }

    @Test
    fun `bringing it again adds only what is new, and keeps what the reader chose`() = runTest {
        val import = bring(read, opened, bought)
        books.count(listOf(row(import, "Emma").id), false)
        histories.use(import)
        val again = bring(read.copy(stars = 5.0), opened, bought.copy(opened = true), childrens)
        assertThat(again).isEqualTo(import)
        assertThat(books.all(import)).hasSize(4)
        assertThat(row(import, "Чайка").stars).isEqualTo(5.0)
        assertThat(row(import, "Emma").counts).isFalse()
        assertThat(row(import, "Persuasion").counts).isTrue()
        assertThat(books.brought(import).first()!!.done).isTrue()
    }

    @Test
    fun `two readers' histories stay apart, and one with a book twice has it once`() = runTest {
        val one = bring(read, read.copy(author = "Чехов, Антон", stars = null), opened)
        val other = bring(bought, childrens)
        assertThat(other).isNotEqualTo(one)
        assertThat(books.all(one)).hasSize(2)
    }

    @Test
    fun `one's own books are found, and asked about when unsure`() = runTest {
        own("Чайка" to "Чехов Антон", "Emma" to "Austen", "Dracula" to "Bram Stoker", "Жизнь Пи" to "Янн Мартел")
        own("Persuasion (annotated)" to "J. Austen", isbn = "978-0-14-143968-6")
        val import = bring(
            read,
            opened,
            bought.copy(isbn = "9780141439686"),
            FoundPast("Dracula: A Mystery", "Stoker, Bram"),
            FoundPast("Жизнь Пи", "Yann Martel"),
            FoundPast("Dracula", "Somebody Else")
        )
        val matches = books.all(import).associate { "${it.title} ${it.author}" to it.match }
        assertThat(matches).containsExactly(
            "Чайка Антон Чехов", Match.Found, "Emma Jane Austen", Match.Found, "Persuasion Jane Austen", Match.Found,
            "Dracula: A Mystery Stoker, Bram", Match.Unsure, "Жизнь Пи Yann Martel", Match.Unsure,
            "Dracula Somebody Else", Match.None
        )
        assertThat(row(import, "Dracula: A Mystery").work).isEqualTo(work("Dracula"))
    }

    @Test
    fun `one's own books learn when they were finished, only where nothing is there`() = runTest {
        own("Чайка" to "Антон Чехов", "Emma" to "Jane Austen", "Dracula" to "Bram Stoker")
        database.readings().put(Reading(work("Emma"), 0.3, 5, 6, stars = 2))
        database.readings().put(Reading(work("Dracula"), stars = 5))
        val day = LocalDate.of(2025, 5, 3)
        val dracula = FoundPast("Dracula", "Bram Stoker", stars = 5.0, finishedOn = day)
        val import = bring(read, opened.copy(stars = 5.0, finishedOn = day), dracula)
        assertThat(reading("Чайка")).isNull()
        histories.use(import)
        val noon = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        assertThat(reading("Чайка")).isEqualTo(Reading(work("Чайка"), 1.0, finishedAt = noon, stars = 5))
        assertThat(reading("Emma")).isEqualTo(Reading(work("Emma"), 0.3, 5, 6, stars = 2))
        assertThat(reading("Dracula")!!.finishedAt).isEqualTo(noon)

        histories.remove(import)
        assertThat(reading("Чайка")).isNull()
        assertThat(reading("Emma")).isEqualTo(Reading(work("Emma"), 0.3, 5, 6, stars = 2))
        assertThat(reading("Dracula")).isEqualTo(Reading(work("Dracula"), stars = 5))
        assertThat(database.imports().all().first()).isEmpty()
    }

    @Test
    fun `what the reader changed since, and what another history also knows, stays`() = runTest {
        own("Чайка" to "Антон Чехов", "Emma" to "Jane Austen")
        val one = bring(read, opened.copy(stars = 3.0))
        histories.use(one)
        val two = histories.bring("other", "Other", listOf(read.copy(stars = 2.0)))
        histories.use(two)
        database.readings().put(reading("Emma")!!.copy(stars = 1))
        histories.remove(one)
        assertThat(reading("Чайка")!!.stars).isEqualTo(2)
        assertThat(reading("Emma")!!.stars).isEqualTo(1)
    }

    @Test
    fun `notes come to one's own books, once, and go with the history`() = runTest {
        own("Emma" to "Jane Austen")
        val noted = opened.copy(notes = listOf(FoundNote("text", null, LocalDate.of(2020, 1, 2))))
        repeat(2) { bring(noted, bought.copy(notes = noted.notes)) }
        val mark = database.marks().all().first().single()
        assertThat(mark.text to mark.work).isEqualTo("text" to work("Emma"))
        histories.remove(database.imports().all().first().single().id)
        assertThat(database.marks().all().first()).isEmpty()
    }

    @Test
    fun `a day that is yet to come is no day`() = runTest {
        val import = bring(read.copy(finishedOn = LocalDate.of(2062, 1, 1)))
        assertThat(row(import, "Чайка").let { it.finishedAt to it.finished }).isEqualTo(null to true)
    }

    @Test
    fun `a file is given to who knows it, else its columns are asked`() = runTest {
        val came = histories.open(file("lines\nЧайка|Чехов|4|2025-05-03"))
        assertThat(books.all((came as Came.Books).imports.single()).single().stars).isEqualTo(4.0)

        val table = (histories.open(file("Name\nEmma", "books.csv")) as Came.Table).import
        val (name, look) = histories.table(table)!!
        assertThat(name to look.columns).isEqualTo("books.csv" to listOf("Name"))
        val import = histories.readTable(table, look.guess)
        assertThat(books.all(import).single().title).isEqualTo("Emma")
        assertThat(database.imports().all().first().map { it.from }).containsExactly("books.csv", "Copy")
        assertThat(histories.table(table)).isNull()
        assertThat(context.filesDir.resolve("history").list()).isEmpty()
    }

    @Test
    fun `an empty history, and what is none, are refused`() {
        assertThrows(HistoryProblem.Empty::class.java) { runTest { histories.open(file("lines")) } }
        assertThrows(HistoryProblem.NotAHistory::class.java) { runTest { histories.open(file("\n")) } }
    }

    @Test
    fun `what is kept out is one list, and comes back with an undo`() = runTest {
        own("Emma" to "Jane Austen", "Чайка" to "Антон Чехов")
        database.readings().put(Reading(work("Чайка"), 1.0, notMyTaste = true))
        val import = bring(read, bought, childrens, childrens.copy(title = "Zog"))
        assertThat(books.keptOutCount().first()).isEqualTo(1)
        histories.use(import)
        assertThat(books.keptOutCount().first()).isEqualTo(4)
        // Another history says it was read.
        histories.use(histories.bring("other", "Other", listOf(bought.copy(finished = true))))
        assertThat(books.keptOutCount().first()).isEqualTo(3)

        val back = KeptOutBooks(books)
        val undo = back.bringBackAuthor("Julia Donaldson")
        assertThat(books.keptOutCount().first()).isEqualTo(1)
        undo.undo()
        assertThat(books.keptOutCount().first()).isEqualTo(3)
        val undoChaika = back.bringBack(books.keptOutBy("Антон Чехов").first().single())
        assertThat(reading("Чайка")!!.notMyTaste).isFalse()
        undoChaika.undo()
        assertThat(reading("Чайка")!!.notMyTaste).isTrue()
    }

    @Test
    fun `ten thousand books stay quick`() = runTest {
        val many = List(10_000) {
            FoundPast(
                "Книга $it",
                "Author ${it % 1500}",
                stars = (it % 6).toDouble().takeIf { stars -> stars > 0 },
                finishedOn = LocalDate.of(2000 + it % 25, 5, 3)
            )
        }
        own(*many.take(5_000).map { it.title to it.author }.toTypedArray())
        var import = 0L
        fun took(most: Long, what: String, does: suspend () -> Unit) {
            val millis = measureTimeMillis { kotlinx.coroutines.runBlocking { does() } }
            println("$what: $millis ms")
            assertWithMessage("milliseconds: $what").that(millis).isLessThan(most)
        }
        took(6_000, "bring") { import = histories.bring("lines", "Lines", many) }
        took(6_000, "bring again") { histories.bring("lines", "Lines", many) }
        took(3_000, "use") { histories.use(import) }
        took(200, "groups") { books.parts(import).first() }
        took(200, "count a group") { books.countPart(import, PastGroup.Read, false) }
        took(200, "kept out") { books.keptOutCount().first() }
        took(3_000, "remove") { histories.remove(import) }
    }
}
