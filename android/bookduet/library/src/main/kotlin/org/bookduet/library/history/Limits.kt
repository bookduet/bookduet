package org.bookduet.library.history

import java.io.FilterInputStream
import java.io.InputStream

/**
 * How much a file may hold. A file comes from anywhere: a small one can unpack to more than the phone has room for.
 * Real ones are far below: Amazon's file of thirteen years of reading has 60,000 sessions and 40 MB.
 */
internal object Limits {
    const val Bytes = 2L shl 30
    const val Files = 100_000
    const val Rows = 1_000_000
    const val Books = 50_000
    const val Columns = 500
    const val Letters = 20_000

    /** A zip in a zip in a zip has nothing for us. */
    const val Depth = 2
}

/** Counts what is taken out of the file, over all its parts, and stops when it is too much. */
internal class Budget(private var bytes: Long = Limits.Bytes, private var files: Int = Limits.Files) {
    fun file() {
        if (--files < 0) throw HistoryProblem.TooLarge()
    }

    fun over(input: InputStream): InputStream = object : FilterInputStream(input) {
        override fun read(): Int = super.read().also { if (it >= 0) took(1) }

        override fun read(into: ByteArray, from: Int, most: Int): Int =
            super.read(into, from, most).also { if (it > 0) took(it.toLong()) }

        override fun skip(count: Long): Long = super.skip(count).also(::took)

        // What reads one part must not close the zip it is in.
        override fun close() = Unit

        private fun took(count: Long) {
            bytes -= count
            if (bytes < 0) throw HistoryProblem.TooLarge()
        }
    }
}
