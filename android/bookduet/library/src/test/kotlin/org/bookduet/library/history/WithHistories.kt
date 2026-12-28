package org.bookduet.library.history

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Past
import org.junit.After

/** Histories on a database in memory. It is Thursday 24 December 2026, 21:05 in London. */
abstract class WithHistories {

    protected val context = ApplicationProvider.getApplicationContext<Context>()
    protected val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    protected val zone = ZoneId.of("Europe/London")
    protected val clock = Clock.fixed(LocalDateTime.of(2026, 12, 24, 21, 5).atZone(zone).toInstant(), zone)
    protected val books = database.pastBooks()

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
            ?.let { TableLook(it.columns, it.rows.count(), emptyList(), Columns(0), emptyMap(), emptySet()) }
        override fun read(file: HistoryFile, columns: Columns) =
            file.open().sheet()!!.rows.map { FoundPast(it[columns.title!!], "") }.toList()
    }

    protected val histories =
        Histories(setOf(Lines, Any), database.imports(), books, database.copying(), context, clock)

    @After
    fun close() = database.close()

    protected fun file(text: String, name: String = "a") = HistoryFile(name) { text.byteInputStream() }

    protected suspend fun own(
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

    protected suspend fun work(title: String) = database.books().search(title).first().id

    protected suspend fun reading(title: String) = database.readings().of(work(title)).first()

    protected suspend fun row(import: Long, title: String): Past = books.all(import).first { it.title == title }

    protected val read = FoundPast("Чайка", "Антон Чехов", stars = 4.5, finishedOn = LocalDate.of(2025, 5, 3))
    protected val opened = FoundPast("Emma", "Jane Austen", opened = true)
    protected val bought = FoundPast("Persuasion", "Jane Austen")
    protected val childrens = FoundPast("The Gruffalo", "Julia Donaldson", finished = true)

    protected suspend fun bring(vararg found: FoundPast) = histories.bring("lines", "Lines", found.toList())
}
