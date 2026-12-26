@file:Suppress("MagicNumber") // Bits of the formats.

package org.bookduet.player.text.kindle

import java.io.ByteArrayOutputStream
import java.io.IOException

/** How the text of a Kindle book is packed. */
internal fun interface Packing {
    fun unpack(packed: ByteArray): ByteArray

    companion object {
        private const val None = 1
        private const val PalmDoc = 2
        private const val Huffman = 17480

        /** [codes] are the records that [Huffman] needs, its table first. */
        fun of(kind: Int, codes: () -> List<ByteArray>): Packing = when (kind) {
            None -> Packing { it }
            PalmDoc -> Packing(::unpackPalmDoc)
            Huffman -> codes().let { Dictionary(it.first(), it.drop(1)) }
            else -> throw IOException("Packed in an unknown way: $kind")
        }
    }
}

/** A record is about 4 KB of text. One that isn't honest is not to fill the memory. */
private const val LongestRecord = 1024 * 1024

private class Unpacked : ByteArrayOutputStream(UsualRecord) {
    override fun write(byte: Int) {
        if (count >= LongestRecord) throw IOException("Too long")
        super.write(byte)
    }

    override fun write(bytes: ByteArray, from: Int, length: Int) {
        if (length > LongestRecord - count) throw IOException("Too long")
        super.write(bytes, from, length)
    }

    /** What was written [distance] bytes ago, which may be written just now. */
    fun again(distance: Int, length: Int) {
        if (distance !in 1..count) throw IOException("Nothing so far back")
        repeat(length) { write(buf[count - distance].toInt()) }
    }
}

private const val UsualRecord = 4096

private fun unpackPalmDoc(packed: ByteArray): ByteArray {
    val to = Unpacked()
    var at = 0
    while (at < packed.size) {
        val one = packed.byte(at++)
        when {
            one == 0 || one in 0x09..0x7F -> to.write(one)
            one <= 0x08 -> {
                val length = minOf(one, packed.size - at)
                to.write(packed, at, length)
                at += length
            }
            one <= 0xBF -> {
                if (at == packed.size) return to.toByteArray()
                val pair = (one shl 8) or packed.byte(at++)
                to.again((pair and 0x3FFF) shr 3, (pair and 0x07) + 3)
            }
            else -> {
                to.write(' '.code)
                to.write(one xor 0x80)
            }
        }
    }
    return to.toByteArray()
}

/** Codes of different lengths, each for some words. The words may be packed in the same way. */
private class Dictionary(table: ByteArray, words: List<ByteArray>) : Packing {
    /** By the first eight bits of a code: its length, whether that is all of it, and the last word of that length. */
    private val quick: IntArray

    /** By length: the least code of that length, and its last word. */
    private val least = LongArray(MostBits + 1)
    private val last = LongArray(MostBits + 1)
    private val words: List<Word>

    private class Word(var text: ByteArray, var plain: Boolean)

    /** How many words are being unpacked, each for the one before it, and how long all words are together. */
    private var depth = 0
    private var unpacked = 0L

    init {
        table.mustBe("HUFF")
        val quickAt = table.int(8)
        val slowAt = table.int(12)
        quick = IntArray(256) { table.int(quickAt + it * 4) }
        for (length in 1..MostBits) {
            least[length] = table.int(slowAt + (length - 1) * 8).toLong() and AllBits
            last[length] = table.int(slowAt + (length - 1) * 8 + 4).toLong() and AllBits
        }
        this.words = buildList {
            words.forEach { record ->
                record.mustBe("CDIC")
                val start = record.int(4)
                val count = minOf(1 shl record.int(12), record.int(8) - size)
                repeat(count) {
                    val at = start + record.short(start + it * 2)
                    val length = record.short(at)
                    val from = at + 2
                    count(length and 0x7FFF)
                    add(Word(record.copyOfRange(from, from + (length and 0x7FFF)), length and 0x8000 != 0))
                }
            }
        }
    }

    override fun unpack(packed: ByteArray): ByteArray {
        val to = Unpacked()
        val end = packed.size * 8
        var at = 0
        while (at < end) {
            val bits = packed.bitsAt(at)
            val found = quick[(bits ushr 24).toInt()]
            var length = found and 0x1F
            var word = (found ushr 8).toLong()
            if (found and 0x80 == 0) {
                while (length in 1..MostBits && (bits ushr (MostBits - length)) < least[length]) length++
                if (length !in 1..MostBits) throw IOException("No such code")
                word = last[length]
            }
            if (length == 0) throw IOException("No such code")
            at += length
            if (at > end) break
            wordAt(word - (bits ushr (MostBits - length))).let { to.write(it, 0, it.size) }
        }
        return to.toByteArray()
    }

    private fun count(length: Int) {
        unpacked += length
        if (unpacked > LongestWords) throw IOException("Too many words")
    }

    private fun wordAt(index: Long): ByteArray {
        val word = words.getOrNull(index.toInt()) ?: throw IOException("No such word")
        if (!word.plain) {
            // In a damaged file a word may be made of itself.
            if (++depth > Deepest) throw IOException("A word without an end")
            word.text = unpack(word.text)
            word.plain = true
            depth--
            count(word.text.size)
        }
        return word.text
    }

    /** The 32 bits from bit [at] on, with zeros beyond the end. */
    private fun ByteArray.bitsAt(at: Int): Long {
        var bits = 0L
        for (index in at / 8..at / 8 + 4) bits = (bits shl 8) or (if (index < size) byte(index) else 0).toLong()
        return (bits ushr (8 - at % 8)) and AllBits
    }

    private companion object {
        const val MostBits = 32
        const val AllBits = 0xFFFFFFFFL
        const val Deepest = 32
        const val LongestWords = 16L * 1024 * 1024
    }
}
