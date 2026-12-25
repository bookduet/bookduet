package org.bookduet.screen.stats

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** One note as it is written to a file. [text] is the words of the book, or what a bookmark is called. */
data class NoteLine(
    val book: String,
    val author: String,
    val text: String,
    val quoted: Boolean,
    val note: String?,
    val where: String?,
    val page: Int?,
    val on: LocalDate,
    /** [on] as the reader's language writes it. */
    val day: String
)

/** What notes are shared as. */
enum class NotesFormat(val ending: String, val type: String) {
    Plain("txt", "text/plain") {
        override fun write(notes: List<NoteLine>) = notes.byBook { book, author, those ->
            (
                listOf(listOf(book, author).filter { it.isNotEmpty() }.joinToString("\n")) + those.map { note ->
                    val text = if (note.quoted) "“${note.text}”" else note.text
                    listOfNotNull(text, note.note, note.about()).joinToString("\n")
                }
                ).joinToString("\n\n")
        }
    },
    Markdown("md", "text/markdown") {
        override fun write(notes: List<NoteLine>) = notes.byBook { book, author, those ->
            (
                listOfNotNull("# ${plain(book)}", plain(author).ifEmpty { null }) + those.map { note ->
                    val text = plain(note.text)
                    val quote = if (note.quoted) text.lines().joinToString("\n") { "> $it" } else "**$text**"
                    listOfNotNull(quote, note.note?.let(::plain), "*${plain(note.about())}*").joinToString("\n\n")
                }
                ).joinToString("\n\n")
        }

        /** Without this a star in a book would make the rest of its line slanted. */
        private fun plain(text: String) = text.replace(Special, "\\\\$0").replace(LineStart, "$1\\\\$2")
    },

    /** The columns that Readwise asks for. */
    Csv("csv", "text/csv") {
        override fun write(notes: List<NoteLine>) = (
            listOf(listOf("Highlight", "Title", "Author", "Note", "Location", "Date")) + notes.map {
                listOf(it.text, it.book, it.author, it.note.orEmpty(), "${it.page ?: ""}", it.on.format(Iso))
            }
            ).joinToString("") { row -> row.joinToString(",", postfix = "\r\n", transform = ::cell) }

        private fun cell(text: String) = if (text.any { it in ",\"\r\n" }) "\"${text.replace("\"", "\"\"")}\"" else text
    };

    abstract fun write(notes: List<NoteLine>): String

    /** [title] when all notes are of one book. */
    fun fileName(title: String): String = title.replace(NotInNames, " ").trim().take(LongestName) + ".$ending"
}

private fun List<NoteLine>.byBook(write: (String, String, List<NoteLine>) -> String) =
    groupBy { it.book to it.author }.map { (book, those) -> write(book.first, book.second, those) }
        .joinToString("\n\n\n", postfix = "\n")

private fun NoteLine.about() = listOfNotNull(where, day).joinToString(", ")

private val Special = Regex("""[\\`*_\[\]<>]""")
private val LineStart = Regex("""(?m)^(\s*(?:\d+(?=[.)]))?)([#+\-.)])""")
private val NotInNames = Regex("""[\\/:*?"<>|\p{Cntrl}\s]+""")
private val Iso = DateTimeFormatter.ISO_LOCAL_DATE
private const val LongestName = 80
