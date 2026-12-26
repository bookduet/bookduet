package org.bookduet.file

import java.io.File
import java.io.InputStream

/** A book the page reads in one piece: a Kindle book or a FictionBook. */
class WholeFile internal constructor(val file: File, override val format: BookFiles.Format) : BookFiles {
    override val entries = null

    override fun open(entry: String): InputStream? = if (entry == BookFiles.Whole) file.inputStream() else null

    override fun close() = Unit
}
