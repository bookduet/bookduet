package org.bookduet.history.kindle

import java.io.InputStream
import java.io.Reader
import org.bookduet.library.history.FoundNote
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryProblem
import org.bookduet.library.history.authorOf
import org.bookduet.library.history.book
import org.bookduet.library.history.dayOf
import org.bookduet.library.history.text
import org.bookduet.library.history.titleAndSeries

private const val Between = "=========="
private const val LongestNote = 20_000

/** Of all books together: far more than anybody marks in a lifetime. */
private const val MostLetters = 20_000_000

/** What says "note" and not "highlight" on a device in one of these languages. */
private val NoteWords = listOf("note", "заметка", "notiz", "nota", "нотатка", "notatka", "notitie")
private val BookmarkWords = listOf("bookmark", "закладк", "lesezeichen", "signet", "marcador", "segnalibro", "zakładka")
private val Name = Regex("^(.*)\\(([^()]*(?:\\([^()]*\\)[^()]*)?)\\)$")

/** The books in "My Clippings.txt" with what the reader marked in them. None in any other text. */
internal class Clippings {
    /** By the line with the title and the author. */
    private val books = mutableMapOf<String, MutableSet<FoundNote>>()
    private var letters = 0

    fun read(content: InputStream) {
        val clip = mutableListOf<String>()
        var room = LongestNote
        content.text().buffered().shortLines().forEach { line ->
            if (line.startsWith(Between)) {
                read(clip)
                clip.clear()
                room = LongestNote
            } else if (room > 0) {
                clip += line.trim { it.isWhitespace() || it == '\uFEFF' }
                room -= line.length + 1
            }
        }
    }

    /** A title with the author in brackets, what it is and when, an empty line, and the words. */
    private fun read(clip: List<String>) {
        val lines = clip.dropWhile { it.isEmpty() }
        if (lines.size < 2) return
        letters += lines.sumOf { it.length }
        if (letters > MostLetters) throw HistoryProblem.TooLarge()
        val about = lines[1].lowercase()
        val on = dayOf(lines[1].substringAfterLast('|'))
        val words = lines.drop(2).joinToString("\n").trim().ifEmpty { null }
        val kind = about.substringBefore('|')
        books.book(lines[0], ::linkedSetOf) += when {
            words == null || BookmarkWords.any { it in kind } -> FoundNote(null, null, on)
            NoteWords.any { it in kind } -> FoundNote(null, words, on)
            else -> FoundNote(words, null, on)
        }
    }

    fun toFound(): List<FoundPast> = books.map { (line, notes) ->
        val (name, author) = Name.matchEntire(line)?.groupValues?.drop(1) ?: listOf(line, "")
        val (title, series) = titleAndSeries(name)
        FoundPast(
            title = title,
            author = authorOf(author),
            series = series,
            startedOn = notes.mapNotNull { it.on }.minOrNull(),
            opened = true,
            notes = notes.filter { it.text != null || it.note != null }
        )
    }
}

/** What is too long for a line of words is left out: a file without line ends must not fill the memory. */
private fun Reader.shortLines(): Sequence<String> = generateSequence {
    val line = StringBuilder()
    var letter = read()
    val more = letter >= 0
    while (letter >= 0 && letter != '\n'.code) {
        if (line.length < LongestNote) line.append(letter.toChar())
        letter = read()
    }
    if (more) line.toString() else null
}
