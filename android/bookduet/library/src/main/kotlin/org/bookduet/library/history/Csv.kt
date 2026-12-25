package org.bookduet.library.history

import java.io.EOFException
import java.io.InputStream
import java.io.Reader

/** A row of a [Sheet], by the names of its columns or by their numbers. */
class Row internal constructor(private val numbers: Map<String, Int>, private val cells: List<String>) {

    /** Empty when there is no such column, or nothing in it. */
    operator fun get(column: String): String = numbers[column.lowercase()]?.let(::get).orEmpty()

    operator fun get(column: Int): String = cells.getOrNull(column)?.let(::cleaned).orEmpty()

    /** The first of [columns] with something in it: names change from one year to the next. */
    fun any(vararg columns: String): String = columns.firstNotNullOfOrNull { this[it].ifEmpty { null } }.orEmpty()
}

/** A table: the first row names the columns. [rows] can be gone through once. */
class Sheet internal constructor(val columns: List<String>, private val cells: Sequence<List<String>>) {
    private val numbers = columns.withIndex().reversed().associate { (number, name) -> name.lowercase() to number }

    val rows: Sequence<Row> get() = cells.map { Row(numbers, it) }

    fun has(vararg names: String) = names.all { it.lowercase() in numbers }
}

/**
 * Reads a table saved as text, whatever separates its cells, as it comes: a large file doesn't have to fit in memory.
 * Null when it has no columns.
 */
fun InputStream.sheet(): Sheet? {
    val lines = Lines(text().buffered())
    val start = lines.start()
    if (start.any { it == '\u0000' }) return null
    val said = Regex("^sep=(.)\\s*$", RegexOption.IGNORE_CASE).find(start.lineSequence().first())
    val separator = said?.groupValues?.get(1)?.first() ?: separatorOf(start)
    val table = CsvRows(lines, separator)
    val rows = table.iterator()
    if (said != null) { val _ = rows.next() }
    val first = rows.asSequence().take(RowsBeforeHeader).toList()
    // A title or a date may stand above the table.
    val fullest = first.maxOfOrNull { filled(it) } ?: return null
    val header = first.indexOfFirst { filled(it) * 2 > fullest }
    val columns = first[header].map { cleaned(it) }.dropLastWhile { it.isEmpty() }
    return Sheet(columns, first.drop(header + 1).asSequence() + rows.asSequence() + table.end())
}

private const val RowsBeforeHeader = 10
private const val Separators = ",;\t|"

/** Between two that are in every line alike, the one that makes more columns; more than this say nothing. */
private const val EnoughColumns = 4

private fun filled(row: List<String>) = row.count { it.isNotBlank() }

/** The one that most of the first lines have, the same number of times in each. */
private fun separatorOf(start: String): Char {
    val lines = start.replace(Regex("\"[^\"]*\""), "").lines().dropLast(1).ifEmpty { listOf(start) }
        .filter { it.isNotBlank() }.take(RowsBeforeHeader)
    return Separators.maxBy { separator ->
        val counts = lines.map { line -> line.count { it == separator } }.filter { it > 0 }
        counts.groupingBy { it }.eachCount().maxOfOrNull { (times, lines) ->
            lines * EnoughColumns +
                minOf(times, EnoughColumns - 1)
        }
            ?: 0
    }
}

/** What a spreadsheet leaves around and in place of a value. */
internal fun cleaned(cell: String): String {
    val text = cell.replace('\u00A0', ' ').trim { it.isWhitespace() || it == '\uFEFF' }
    val value = Formula.matchEntire(text)?.groupValues?.get(1) ?: text
    return if (value.uppercase() in Nothings) "" else value
}

private val Formula = Regex("=\"(.*)\"", RegexOption.DOT_MATCHES_ALL)
private val Nothings =
    setOf("#N/A", "#REF!", "#VALUE!", "#NAME?", "NULL", "N/A", "NOT AVAILABLE", "NOT APPLICABLE", "UNKNOWN")

/** Letters one by one, and a look at the first of them. */
private class Lines(private val reader: Reader) {
    private var next = NotRead

    fun start(): String {
        reader.mark(Start)
        val letters = CharArray(Start)
        var length = 0
        while (length < Start) {
            val got = reader.read(letters, length, Start - length)
            if (got < 0) break
            length += got
        }
        reader.reset()
        return String(letters, 0, length)
    }

    fun peek(): Int {
        if (next == NotRead) next = reader.read()
        return next
    }

    fun take(): Int = peek().also { next = NotRead }

    private companion object {
        const val NotRead = -2
        const val Start = 8 * 1024
    }
}

/**
 * The rows, as forgiving as a spreadsheet: a quote that doesn't start a cell is a letter, and a row may be shorter or
 * longer than the others. Rows with nothing in them are left out.
 */
private class CsvRows(private val lines: Lines, private val separator: Char) : Sequence<List<String>> {
    private var count = 0
    private var unclosed = false

    /** No more rows. Only here does a table say that it is damaged: many are looked at that nobody wants. */
    fun end() = sequence<List<String>> { if (unclosed) throw HistoryProblem.Damaged(EOFException()) }

    override fun iterator(): Iterator<List<String>> =
        generateSequence { if (lines.peek() < 0) null else row() }.filter { row -> row.any { it.isNotBlank() } }
            .iterator()

    private fun row(): List<String> {
        if (++count > Limits.Rows) throw HistoryProblem.TooLarge()
        val cells = mutableListOf<String>()
        do {
            val cell = if (lines.peek() == '"'.code) quoted() else StringBuilder()
            plain(cell)
            if (cells.size < Limits.Columns) cells += cell.toString()
        } while (lines.take() == separator.code)
        return cells
    }

    /** Up to the end of the cell, which it leaves to be read. */
    private fun plain(cell: StringBuilder) {
        while (lines.peek() >= 0 && lines.peek() != separator.code && lines.peek() != '\n'.code) add(cell, lines.take())
        if (cell.endsWith('\r')) cell.setLength(cell.length - 1)
    }

    private fun quoted(): StringBuilder {
        val cell = StringBuilder()
        lines.take()
        var length = 0
        var closed = false
        while (!closed && !unclosed) {
            val letter = lines.take()
            when {
                letter < 0 || ++length > Limits.Cell -> unclosed = true
                letter != '"'.code -> add(cell, letter)
                lines.peek() == '"'.code -> add(cell, lines.take())
                endsCell(lines.peek()) -> closed = true
                // Somebody wrote a quote by hand: "The "Good" Soldier".
                else -> add(cell, letter)
            }
        }
        return cell
    }

    private fun endsCell(next: Int) = next < 0 || next == separator.code || next == '\n'.code || next == '\r'.code

    private fun add(cell: StringBuilder, letter: Int) {
        if (cell.length < Limits.Letters) cell.append(letter.toChar())
    }
}

/** The books in a file that is one table with [columns]. Null when it isn't, or has others. */
fun HistoryFile.readTable(vararg columns: String, book: (Row) -> FoundPast): List<FoundPast>? = readSafely {
    open().use { content ->
        content.sheet()?.takeIf { it.has(*columns) }?.rows?.map(book)?.books()
    }
}
