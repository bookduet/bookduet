package org.bookduet.library.history

import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Shows every file in this one, with its path: those in a zip, also in a zip inside it, or the file itself when it
 * isn't one. Nothing is unpacked to the phone. [visit] reads what it wants of the stream, and doesn't keep it.
 */
fun HistoryFile.eachFile(visit: (path: String, content: InputStream) -> Unit) = readSafely {
    val budget = Budget()
    open().use { show(name, budget.over(it), budget, 0, visit) }
}

private fun show(path: String, content: InputStream, budget: Budget, depth: Int, visit: (String, InputStream) -> Unit) {
    val input = BufferedInputStream(content)
    if (!input.startsWith(ZipStart)) return visit(path, input)
    if (depth == Limits.Depth) return
    val zip = ZipInputStream(input)
    generateSequence { zip.nextEntry }.filterNot { it.isDirectory }.forEach { entry ->
        budget.file()
        show("$path/${entry.name}", budget.over(zip), budget, depth + 1, visit)
    }
}

/** Anything a file can do wrong becomes a [HistoryProblem]. */
internal fun <T> readSafely(read: () -> T): T = try {
    read()
} catch (problem: IOException) {
    throw HistoryProblem.Damaged(problem)
} catch (problem: IllegalArgumentException) {
    // ZipInputStream throws it for a file name in an encoding it can't read.
    throw HistoryProblem.Damaged(problem)
}

internal fun InputStream.startsWith(bytes: ByteArray): Boolean {
    mark(bytes.size)
    return bytes.all { read() == it.toInt() and LowByte }.also { reset() }
}

private const val LowByte = 0xFF
private val ZipStart = byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4)
