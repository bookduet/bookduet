package org.bookduet.screen.reader.file

import java.io.File
import java.io.InputStream
import org.bookduet.screen.reader.page.BookFiles

/** A book the page reads in one piece: a Kindle book or a FictionBook. */
internal class WholeFile(private val file: File, override val format: BookFiles.Format) : BookFiles {
    override val entries = null

    override fun open(entry: String): InputStream? = if (entry == BookFiles.Whole) file.inputStream() else null

    override fun close() = Unit
}
