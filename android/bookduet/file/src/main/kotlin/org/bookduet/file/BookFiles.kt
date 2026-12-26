package org.bookduet.file

import java.io.Closeable
import java.io.InputStream

/** An opened book, as the page and the voice read it. */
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

/** A book whose pages are pictures: a comic or a PDF. */
interface PicturePages : BookFiles {
    val pageCount: Int

    /** The words on a page in the order they are read. Null when nobody can tell. Asked from several threads. */
    fun wordsOn(page: Int): String?
}

/** Whether [path] is a plain way down, that leads nowhere else. */
fun isPlain(path: String): Boolean = path.isNotEmpty() && '\\' !in path && '\u0000' !in path &&
    path.split('/').none { it.isEmpty() || it == "." || it == ".." }
