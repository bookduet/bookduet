@file:Suppress("MagicNumber") // Where things are in the format, and its bits.

package org.bookduet.player.text.kindle

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** Every number that isn't there is all ones. */
internal const val Nothing = -1

internal fun ByteArray.byte(at: Int): Int = this[at].toInt() and 0xFF

internal fun ByteArray.short(at: Int): Int = (byte(at) shl 8) or byte(at + 1)

internal fun ByteArray.int(at: Int): Int = (short(at) shl 16) or short(at + 2)

internal fun ByteArray.latin(from: Int, length: Int) = String(this, from, length, Charsets.ISO_8859_1)

/** Throws [IOException] unless this record says at its start that it is a [kind]. */
internal fun ByteArray.mustBe(kind: String) {
    if (size < kind.length || latin(0, kind.length) != kind) throw IOException("Not a $kind")
}

/** The records of a Palm database, which every Kindle book but the newest kind is. */
internal class Records(file: File) : Closeable {
    private val file = RandomAccessFile(file, "r")

    /** How much more may be read. Of an honest file nothing is read many times. */
    private var left = file.length() * MostTimes
    private val starts: LongArray = try {
        val count = bytes(CountAt, 2).short(0)
        val list = bytes(ListAt, count * EntryLength)
        LongArray(count + 1) {
            if (it == count) this.file.length() else list.int(it * EntryLength).toLong() and 0xFFFFFFFFL
        }
    } catch (problem: IOException) {
        close()
        throw problem
    }

    operator fun get(index: Int): ByteArray {
        if (index !in 0 until starts.lastIndex) throw IOException("No record $index")
        val length = starts[index + 1] - starts[index]
        if (length !in 0..Longest) throw IOException("A record of $length bytes")
        return bytes(starts[index], length.toInt())
    }

    private fun bytes(from: Long, length: Int): ByteArray {
        left -= length
        if (left < 0) throw IOException("Read too often")
        return ByteArray(length).also {
            file.seek(from)
            file.readFully(it)
        }
    }

    override fun close() = file.close()

    private companion object {
        const val CountAt = 76L
        const val ListAt = 78L
        const val EntryLength = 8
        const val MostTimes = 8

        /** Pictures are the largest, and nobody asks for those. */
        const val Longest = 64L * 1024 * 1024
    }
}
