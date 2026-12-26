@file:Suppress("MagicNumber") // Where things are in the format, and its bits.

package org.bookduet.player.text.kindle

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.charset.Charset
import org.bookduet.file.CantOpen
import org.bookduet.file.Why

/** What the header of a Kindle book says, and the text of the book. A file may hold it twice, in the old way first. */
internal class KindleFile private constructor(private val records: Records) : Closeable {
    private var start = 0
    private var head = headAt(0)

    /** Whether it is of the newer kind (KF8), which is made of XHTML files as an EPUB is. */
    val isNew: Boolean
    val language: String?

    init {
        val newer = more(NewerAt)?.takeIf { it.size == 4 }?.int(0)?.takeIf { it != Nothing && version < NewVersion }
        if (newer != null) {
            try {
                head = headAt(newer)
                start = newer
            } catch (_: IOException) {
                // The old one is there too.
            }
        }
        isNew = version >= NewVersion
        language = more(LanguageAt)?.decodeToString()?.takeIf { it.isNotBlank() }
    }

    private val version get() = head.int(36)

    val letters: Charset = if (head.int(28) == 1252) Charset.forName("windows-1252") else Charsets.UTF_8

    fun number(at: Int): Int = if (at + 4 <= head.size) head.int(at) else Nothing

    fun record(index: Int): ByteArray = records[start + index]

    /** The table that a number of the header leads to. */
    fun index(at: Int): Index? = number(at).takeIf { it != Nothing }?.let { Index.of(::record, it, letters) }

    /** All of it, unpacked. */
    fun text(): ByteArray {
        val packing = Packing.of(head.short(0)) { (0 until number(116)).map { record(number(112) + it) } }
        // What is behind the text of each record: for the reader of the page, or a letter that goes over its end.
        val extra = if (number(20) >= LengthWithExtra) number(240) and 0xFFFF else 0
        val text = ByteArrayOutputStream()
        repeat(head.short(8)) {
            text.write(packing.unpack(record(it + 1).withoutExtra(extra)))
            if (text.size() > Longest) throw IOException("Too long")
        }
        return text.toByteArray()
    }

    private fun ByteArray.withoutExtra(flags: Int): ByteArray {
        var end = size
        repeat((flags ushr 1).countOneBits()) {
            var length = 0
            for (at in maxOf(0, end - 4) until end) {
                if (byte(at) and 0x80 != 0) length = 0
                length = (length shl 7) or (byte(at) and 0x7F)
            }
            end = (end - length).coerceAtLeast(0)
        }
        if (flags and 1 == 1 && end > 0) end = (end - (byte(end - 1) and 3) - 1).coerceAtLeast(0)
        return copyOf(end)
    }

    private fun headAt(record: Int): ByteArray {
        val head = records[record]
        if (head.size < ShortestHead || head.latin(16, 4) != "MOBI") throw IOException("Not a Kindle book")
        if (head.short(12) != 0) throw CantOpen(Why.Protected)
        return head
    }

    /** What the list behind the header says about [about]. */
    private fun more(about: Int): ByteArray? {
        if (number(128) == Nothing || number(128) and 0x40 == 0) return null
        val list = 16 + number(20)
        if (list < 0 || list + 12 > head.size || head.latin(list, 4) != "EXTH") return null
        fun end(at: Int): Int? = if (at + 8 > head.size) null else at + head.int(at + 4)
        return generateSequence(list + 12) { at -> end(at)?.takeIf { it >= at + 8 } }
            .take(head.int(list + 8).coerceAtLeast(0))
            .find { at -> end(at) != null && head.int(at) == about }
            ?.let { at -> head.copyOfRange(at + 8, checkNotNull(end(at))) }
    }

    override fun close() = records.close()

    companion object {
        private const val NewVersion = 8
        private const val NewerAt = 121
        private const val LanguageAt = 524
        private const val ShortestHead = 132
        private const val LengthWithExtra = 0xE4

        /** All novels of a series in one file may have fifty million letters. */
        private const val Longest = 64 * 1024 * 1024

        /** Throws [CantOpen] for a book that is locked, and [IOException] for one that is damaged. */
        fun of(file: File): KindleFile {
            val records = Records(file)
            try {
                return KindleFile(records)
            } catch (@Suppress("TooGenericExceptionCaught") problem: Exception) {
                records.close()
                throw problem
            }
        }
    }
}
