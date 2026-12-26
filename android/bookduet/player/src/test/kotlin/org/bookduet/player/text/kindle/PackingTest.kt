@file:Suppress("MagicNumber") // The bytes of the formats.

package org.bookduet.player.text.kindle

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import org.junit.Assert.assertThrows
import org.junit.Test

class PackingTest {
    private fun bytes(vararg numbers: Int) = ByteArray(numbers.size) { numbers[it].toByte() }

    private fun Packing.said(packed: ByteArray) = unpack(packed).decodeToString()

    @Test
    fun `PalmDOC repeats what it has said`() {
        val packing = Packing.of(2) { emptyList() }
        // "abc" three times: a pair says how far back, and how much. "\u00E1" is a space and an "a".
        val pair = 0x8000 or (3 shl 3) or 3
        assertThat(packing.said("abc".toByteArray() + bytes(pair shr 8, pair and 0xFF))).isEqualTo("abcabcabc")
        assertThat(packing.said(bytes(0xE1, 0x02, 0x41, 0x42))).isEqualTo(" aAB")
        assertThrows(IOException::class.java) { packing.unpack(bytes(0x80, 0x40)) }
    }

    /**
     * What Huffman needs. Each code has [bits] bits, and 0 is that of the last of all words there could be, so that
     * all ones are the first. A word is packed in the same way, or plain.
     */
    private fun codes(bits: Int, vararg words: Pair<ByteArray, Boolean>): List<ByteArray> {
        val table = ByteArrayOutputStream()
        DataOutputStream(table).run {
            writeBytes("HUFF")
            writeInt(24)
            writeInt(24)
            writeInt(24 + 1024)
            writeLong(0)
            repeat(256) { writeInt(((1 shl bits) - 1 shl 8) or 0x80 or bits) }
            repeat(64) { writeInt(0) }
        }
        val all = ByteArrayOutputStream()
        DataOutputStream(all).run {
            writeBytes("CDIC")
            writeInt(16)
            writeInt(words.size)
            writeInt(8)
            words.fold(words.size * 2) { at, (word, _) ->
                writeShort(at)
                at + 2 + word.size
            }
            words.forEach { (word, isPlain) ->
                writeShort(word.size or if (isPlain) 0x8000 else 0)
                write(word)
            }
        }
        return listOf(table.toByteArray(), all.toByteArray())
    }

    private fun plain(word: String) = word.toByteArray() to true

    private fun packed(vararg codes: Int) = bytes(*codes) to false

    private fun unpack(codes: List<ByteArray>, vararg packed: Int) = Packing.of(17480) { codes }.unpack(bytes(*packed))

    @Test
    fun `a word of a dictionary may be made of others`() {
        // Eight bits are always eight words.
        assertThat(unpack(codes(1, plain("ab"), packed(0xFF)), 0xFE).decodeToString()).isEqualTo("ab".repeat(7 + 8))
    }

    @Test
    fun `a word made of itself is an error and no endless one`() {
        assertThrows(IOException::class.java) { unpack(codes(1, plain("ab"), packed(0x00)), 0) }
    }

    @Test
    fun `words made of words can fill neither the memory nor the stack`() {
        val eightTimes = List(12) { word -> packed(*IntArray(8) { 255 - word }) }
        assertThrows(IOException::class.java) { unpack(codes(8, plain("ab"), *eightTimes.toTypedArray()), 255 - 12) }
        val chain = List(200) { word -> packed(255 - word) }
        assertThrows(IOException::class.java) { unpack(codes(8, plain("ab"), *chain.toTypedArray()), 255 - 200) }
    }

    @Test
    fun `a few bytes can't fill the memory`() {
        val packing = Packing.of(2) { emptyList() }
        // A pair can say no more than ten letters.
        val long = "a".toByteArray() + ByteArray(400_000) { bytes(0x80, 0x0F)[it % 2] }
        assertThrows(IOException::class.java) { packing.unpack(long) }
    }
}
