package org.bookduet.screen.reader.words

import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/**
 * A dictionary in the StarDict format, in [folder]: `.ifo` says what it is, `.idx` where each word is explained, `.syn`
 * which other forms lead to it, and `.dict` or `.dict.dz` holds the explanations. Nothing of it is read into memory:
 * a large one has a million forms.
 */
internal class StarDict(folder: File) : Closeable {
    private val files = folder.listFiles().orEmpty()
    private val about: Map<String, String> = file(".ifo").readLines()
        .mapNotNull { line ->
            line.split(
                '=',
                limit = 2
            ).takeIf { it.size == 2 }?.let { (name, value) -> name to value }
        }
        .toMap()
    private val wide = about["idxoffsetbits"] == "64"
    private val index = mapped(file(".idx"))
    private val forms = files.find { it.name.endsWith(".syn") }?.let(::mapped)
    private val texts: Texts =
        files.find { it.name.endsWith(".dict.dz") }?.let { whole { Zipped(it) } } ?: Plain(file(".dict"))

    val name: String = about["bookname"].orEmpty()
    val description: String = about["description"].orEmpty()

    /** What it says about the first of [words] that it knows, as HTML or plain text. */
    fun find(words: List<String>): List<Explained> = whole { explained(words) }

    private fun explained(words: List<String>): List<Explained> {
        val wanted = words.map { it.toByteArray() }
        val places = mutableMapOf<Int, MutableList<Entry>>()
        scan(index, if (wide) WideEntry else NarrowEntry, wanted) { which, _, at -> places.add(which, entryAt(at)) }
        val byForm = mutableMapOf<Int, MutableList<Int>>()
        forms?.let { all -> scan(all, Int.SIZE_BYTES, wanted) { which, _, at -> byForm.add(which, all.getInt(at)) } }
        val numbers = byForm.values.flatten().toSet()
        val entries = if (numbers.isEmpty()) emptyMap() else entriesAt(numbers)
        val first = words.indices.firstOrNull { it in places || it in byForm } ?: return emptyList()
        return (places[first].orEmpty() + byForm[first].orEmpty().mapNotNull(entries::get)).distinct().take(Most)
            .map { Explained(it.word ?: words[first], textOf(it)) }
    }

    private fun <T> MutableMap<Int, MutableList<T>>.add(key: Int, value: T) {
        getOrPut(key) { mutableListOf() } += value
    }

    private data class Entry(val at: Long, val length: Int, val word: String? = null)

    private fun entryAt(at: Int) = if (wide) {
        Entry(index.getLong(at), index.getInt(at + Long.SIZE_BYTES))
    } else {
        Entry(index.getInt(at).toUInt().toLong(), index.getInt(at + Int.SIZE_BYTES))
    }

    private fun entriesAt(numbers: Set<Int>): Map<Int, Entry> = buildMap {
        var number = 0
        var at = 0
        val tail = if (wide) WideEntry else NarrowEntry
        val end = index.limit()
        while (at < end && size < numbers.size) {
            val start = at
            while (at < end && index.get(at) != Zero) at++
            if (number in numbers) {
                val word = ByteArray(
                    at - start
                ).also { index.duplicate().apply { position(start) }.get(it) }.decodeToString()
                put(number, entryAt(at + 1).copy(word = word))
            }
            at += 1 + tail
            number++
        }
    }

    /** `sametypesequence` says what an explanation is made of; without it each part begins with a letter that does. */
    private fun textOf(entry: Entry): String {
        val bytes = texts.read(entry.at, entry.length)
        val types = about["sametypesequence"]
        if (types != null && types.length == 1) return Part(types.single(), bytes.decodeToString()).shown()
        return buildString {
            var at = 0
            var turn = 0
            while (at < bytes.size) {
                val type = types?.getOrNull(turn++) ?: Char(bytes[at++].toInt())
                val last = types != null && turn == types.length
                val end = when {
                    type.isUpperCase() -> return@buildString
                    last -> bytes.size
                    else -> (at until bytes.size).firstOrNull { bytes[it] == Zero } ?: bytes.size
                }
                append(Part(type, bytes.decodeToString(at, end)).shown())
                at = end + 1
            }
        }
    }

    private class Part(val type: Char, val text: String) {
        /** `h` is HTML, `g` and `x` are marked up; the rest is plain text, or a sound and the like. */
        fun shown() = when (type) {
            'h', 'g', 'x' -> text
            'm', 'l', 't', 'y', 'k', 'w' -> escaped(text).replace("\n", "<br>")
            else -> ""
        }

        private fun escaped(text: String) = org.bookduet.screen.reader.file.escaped(text)
    }

    override fun close() = texts.close()

    private fun file(ending: String) =
        files.find { it.name.endsWith(ending) } ?: throw IOException("A dictionary without $ending")

    private fun mapped(file: File): ByteBuffer = RandomAccessFile(file, "r").use {
        it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())
    }

    private companion object {
        const val WideEntry = 12
        const val NarrowEntry = 8
        const val Most = 4
    }
}

/** A file that isn't what it says fails in many ways, and all of them mean that it can't be read. */
@Suppress("TooGenericExceptionCaught") // It is what reading past the end of the file throws.
private fun <T> whole(read: () -> T): T = try {
    read()
} catch (problem: IndexOutOfBoundsException) {
    throw IOException("Broken", problem)
} catch (problem: ArithmeticException) {
    throw IOException("Broken", problem)
} catch (problem: DataFormatException) {
    throw IOException("Broken", problem)
}

internal data class Explained(val word: String, val html: String)

private const val Zero: Byte = 0

/** Calls [found] with the number in [wanted], the number of the entry, and where what follows the word begins. */
private inline fun scan(all: ByteBuffer, tail: Int, wanted: List<ByteArray>, found: (Int, Int, Int) -> Unit) {
    val firsts = BooleanArray(1 shl Byte.SIZE_BITS).also { set ->
        wanted.forEach { word -> word.firstOrNull()?.let { set[it.toUByte().toInt()] = true } }
    }
    val end = all.limit()
    var number = 0
    var at = 0
    while (at < end) {
        val start = at
        val maybe = firsts[all.get(at).toUByte().toInt()]
        while (at < end && all.get(at) != Zero) at++
        if (maybe) {
            wanted.forEachIndexed { which, word ->
                if (word.size == at - start && word.indices.all { all.get(start + it) == word[it] }) {
                    found(which, number, at + 1)
                }
            }
        }
        at += 1 + tail
        number++
    }
}

private interface Texts : Closeable {
    fun read(at: Long, length: Int): ByteArray
}

/** More than any explanation has: a broken file must not ask for all the memory. */
private const val LongestText = 1 shl 20

private class Plain(file: File) : Texts {
    private val from = RandomAccessFile(file, "r")

    @Synchronized
    override fun read(at: Long, length: Int): ByteArray {
        if (length !in 0..LongestText) throw IOException("Too long")
        from.seek(at)
        return ByteArray(length).also(from::readFully)
    }

    override fun close() = from.close()
}

/** `dictzip`: a gzip in pieces that can each be unpacked alone. */
private class Zipped(file: File) : Texts {
    private val from = RandomAccessFile(file, "r")
    private val piece: Int
    private val starts: LongArray

    init {
        from.seek(FlagsAt)
        val flags = from.readUnsignedByte()
        if (flags and HasMore == 0) throw IOException("Not in pieces")
        from.seek(MoreAt)
        val more = ByteArray(little16()).also(from::readFully)
        var at = 0
        while (more[at] != 'R'.code.toByte() || more[at + 1] != 'A'.code.toByte()) at += Name + little16(more, at + 2)
        piece = little16(more, at + PieceAt)
        val count = little16(more, at + CountAt)
        if (flags and HasName != 0) skipText()
        if (flags and HasComment != 0) skipText()
        if (flags and HasSum != 0) from.skipBytes(2)
        starts = LongArray(count + 1)
        starts[0] = from.filePointer
        repeat(count) { starts[it + 1] = starts[it] + little16(more, at + SizesAt + 2 * it) }
    }

    @Synchronized
    override fun read(at: Long, length: Int): ByteArray {
        if (length !in 0..LongestText) throw IOException("Too long")
        val first = (at / piece).toInt()
        val skip = (at % piece).toInt()
        val all = ByteArray(((skip + length + piece - 1) / piece) * piece)
        var filled = 0
        var next = first
        while (filled < skip + length) filled += unpack(next++, all, filled)
        return all.copyOfRange(skip, skip + length)
    }

    private fun unpack(number: Int, to: ByteArray, at: Int): Int {
        if (number !in 0 until starts.lastIndex) throw EOFException()
        val packed = ByteArray((starts[number + 1] - starts[number]).toInt())
        from.seek(starts[number])
        from.readFully(packed)
        val inflater = Inflater(true)
        try {
            inflater.setInput(packed)
            var done = 0
            while (done < piece && !inflater.needsInput()) {
                val got = inflater.inflate(to, at + done, minOf(piece - done, to.size - at - done))
                if (got == 0) break
                done += got
            }
            if (done == 0) throw EOFException()
            return done
        } finally {
            inflater.end()
        }
    }

    private fun skipText() {
        do {
            val letter = from.readUnsignedByte()
        } while (letter != 0)
    }

    private fun little16() = from.readUnsignedByte() or (from.readUnsignedByte() shl Byte.SIZE_BITS)

    private fun little16(bytes: ByteArray, at: Int) =
        bytes[at].toUByte().toInt() or (bytes[at + 1].toUByte().toInt() shl Byte.SIZE_BITS)

    override fun close() = from.close()

    private companion object {
        const val FlagsAt = 3L
        const val MoreAt = 10L
        const val HasSum = 2
        const val HasMore = 4
        const val HasName = 8
        const val HasComment = 16

        // Inside the part named "RA": its size, a version, the size of a piece, how many there are, and their sizes.
        const val Name = 4
        const val PieceAt = 6
        const val CountAt = 8
        const val SizesAt = 10
    }
}
