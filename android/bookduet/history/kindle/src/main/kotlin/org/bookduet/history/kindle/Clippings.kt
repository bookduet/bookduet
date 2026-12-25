package org.bookduet.history.kindle

import java.io.InputStream
import org.bookduet.library.history.FoundNote
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.authorOf
import org.bookduet.library.history.dayOf
import org.bookduet.library.history.text
import org.bookduet.library.history.titleAndSeries

private const val Between = "=========="
private const val LongestNote = 20_000
private const val LinesOfOne = 2_000

/** What says "note" and not "highlight" on a device in one of these languages. */
private val NoteWords = listOf("note", "заметка", "notiz", "nota", "нотатка", "notatka", "notitie")
private val BookmarkWords = listOf("bookmark", "закладк", "lesezeichen", "signet", "marcador", "segnalibro", "zakładka")
private val Name = Regex("^(.*)\\(([^()]*(?:\\([^()]*\\)[^()]*)?)\\)$")

/** The books in "My Clippings.txt" with what the reader marked in them. Empty for any other text. */
internal fun clippingsIn(content: InputStream): List<FoundPast> {
    val books = mutableMapOf<Pair<String, String>, MutableSet<FoundNote>>()
    val clip = mutableListOf<String>()
    var ends = 0
    content.text().buffered().lineSequence().forEach { line ->
        if (line.startsWith(Between)) {
            ends++
            read(clip, books)
            clip.clear()
        } else if (clip.size < LinesOfOne) {
            clip += line.trim { it.isWhitespace() || it == '\uFEFF' }
        }
    }
    if (ends == 0) return emptyList()
    return books.map { (name, notes) ->
        val (title, series) = titleAndSeries(name.first)
        FoundPast(
            title = title,
            author = name.second,
            series = series,
            startedOn = notes.mapNotNull { it.on }.minOrNull(),
            opened = true,
            notes = notes.filter { it.text != null || it.note != null }
        )
    }
}

/** A title with the author in brackets, what it is and when, an empty line, and the words. */
private fun read(clip: List<String>, books: MutableMap<Pair<String, String>, MutableSet<FoundNote>>) {
    val lines = clip.dropWhile { it.isEmpty() }
    if (lines.size < 2) return
    val name = Name.matchEntire(lines[0])?.destructured?.let { (title, author) -> title.trim() to authorOf(author) }
        ?: (lines[0] to "")
    val about = lines[1].lowercase()
    val on = dayOf(lines[1].substringAfterLast('|'))
    val words = lines.drop(2).joinToString("\n").trim().take(LongestNote).ifEmpty { null }
    val kind = about.substringBefore('|')
    books.getOrPut(name) { linkedSetOf() } += when {
        words == null || BookmarkWords.any { it in kind } -> FoundNote(null, null, on)
        NoteWords.any { it in kind } -> FoundNote(null, words, on)
        else -> FoundNote(words, null, on)
    }
}
