package org.bookduet.history.csv

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import org.bookduet.library.history.AnyTable
import org.bookduet.library.history.Columns
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFile
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.Row
import org.bookduet.library.history.TableLook
import org.bookduet.library.history.books
import org.bookduet.library.history.dayFirstIn
import org.bookduet.library.history.dayOf
import org.bookduet.library.history.isbnOf
import org.bookduet.library.history.sheet
import org.bookduet.library.history.starsOf
import org.bookduet.library.history.titleAndSeries

private val Titles = listOf(
    "title", "book title", "название", "книга", "name", "book",
    "titel", "titre", "título", "наименование"
)
private val Authors = listOf("author", "writer", "автор", "authors", "autor", "auteur", "by", "авторы")
private val Stars = listOf("my rating", "rating", "stars", "моя оценка", "оценка", "score", "mark", "grade", "note")
private val Finished = listOf(
    "date read", "finished", "read on", "date finished", "дата прочтения", "прочитано", "end date", "date",
    "дата", "read"
)
private val Isbns = listOf("isbn13", "isbn-13", "isbn", "isbn/uid")
private val Scales = listOf(5, 10, 100)

/** Any table with a book in each row. It guesses which column is what, and the reader has the last word. */
@ContributesIntoSet(AppScope::class, binding = binding<HistoryFormat>())
@Inject
class AnyCsv : HistoryFormat, AnyTable {
    override val id = "csv"
    override val name = R.string.csv
    override val table: AnyTable get() = this

    override fun look(file: HistoryFile): TableLook? = file.open().use { content ->
        val sheet = content.sheet() ?: return null
        val seen = sheet.columns.map { Seen() }
        var rows = 0
        var first: Row? = null
        sheet.rows.forEach { row ->
            rows++
            if (first == null) first = row
            seen.forEachIndexed { column, cells -> cells.saw(row[column]) }
        }
        first?.let {
            TableLook(
                sheet.columns,
                rows,
                sheet.columns.indices.map(it::get),
                guess(sheet.columns, seen),
                scales(seen),
                seen.indices.filter { column -> seen[column].eitherOrder }.toSet()
            )
        }
    }

    private fun guess(columns: List<String>, seen: List<Seen>): Columns {
        val names = columns.map { it.lowercase() }
        fun named(known: List<String>, fits: (Seen) -> Boolean = { true }) =
            (known.map(names::indexOf) + names.indices.filter { at -> known.any { names[at].startsWith("$it ") } })
                .find { it >= 0 && fits(seen[it]) }
        val stars = named(Stars) { it.onlyNumbers }
        val finished = named(Finished) { it.days > 0 }
        return Columns(
            title = named(Titles) ?: names.indices.find { !seen[it].onlyNumbers && seen[it].days == 0 },
            author = named(Authors),
            stars = stars,
            outOf = stars?.let { seen[it].scales().first() } ?: Scales.first(),
            finished = finished,
            dayFirst = finished?.let { seen[it].dayFirst } ?: true,
            isbn = named(Isbns)
        )
    }

    private fun scales(seen: List<Seen>) =
        seen.withIndex().filter { it.value.onlyNumbers }.associate { (column, cells) -> column to cells.scales() }

    override fun read(file: HistoryFile, columns: Columns): List<FoundPast> = file.open().use { content ->
        content.sheet()?.rows.orEmpty().map { it.book(columns) }.books()
    }

    private fun Row.book(columns: Columns): FoundPast {
        fun at(column: Int?) = column?.let(::get).orEmpty()
        val (title, series) = titleAndSeries(at(columns.title))
        val finishedOn = dayOf(at(columns.finished), columns.dayFirst)
        return FoundPast(
            title = title,
            author = at(columns.author),
            isbn = isbnOf(at(columns.isbn)),
            series = series,
            finishedOn = finishedOn,
            // Who writes a list of books by hand writes down what they read.
            finished = true,
            stars = starsOf(at(columns.stars), columns.outOf)
        )
    }

    /** What one column has in all of its rows. */
    private class Seen {
        var onlyNumbers = false
            private set
        var days = 0
            private set
        var dayFirst: Boolean? = null
            private set
        private var others = false
        private var best = 0.0

        /** Several days, all of which can be read in two orders. */
        val eitherOrder: Boolean get() = days > 0 && dayFirst == null && slashes
        private var slashes = false

        fun saw(cell: String) {
            if (cell.isEmpty()) return
            val number = Number.find(cell)?.groupValues?.get(1)?.replace(',', '.')?.toDouble()
            if (number == null) others = true else best = maxOf(best, number)
            onlyNumbers = !others && best <= Scales.last()
            if (dayOf(cell) != null) {
                days++
                dayFirst = dayFirst ?: dayFirstIn(sequenceOf(cell))
                slashes = slashes || TwoOrders.containsMatchIn(cell)
            }
        }

        fun scales(): List<Int> = Scales.filter { it >= best }
    }

    private companion object {
        /** 4, 4.5 and 4,5, and also 4/5. */
        val Number = Regex("^(\\d{1,3}(?:[.,]\\d+)?)(?:\\s*/\\s*\\d{1,3})?$")

        /** Only 3/5/2025 can be read in two orders: with dots the day is always first, with dashes the year. */
        val TwoOrders = Regex("^\\d{1,2}/\\d{1,2}/\\d{2,4}")
    }
}
