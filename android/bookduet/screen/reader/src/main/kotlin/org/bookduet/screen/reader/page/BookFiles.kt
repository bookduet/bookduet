package org.bookduet.screen.reader.page

import java.io.Closeable
import java.io.InputStream

/** An opened book, as the page reads it. */
interface BookFiles : Closeable {
    /** How the page is to read it. */
    val format: Format

    /** The files of the book with their sizes, or null for a book that is one file, which [open] calls [Whole]. */
    val entries: Map<String, Long>?

    /** Null for what the book doesn't have. Asked from several threads. */
    fun open(entry: String): InputStream?

    enum class Format(val wire: String) { Epub("epub"), Kindle("mobi"), FictionBook("fb2") }

    companion object {
        const val Whole = "file"
    }
}
