package org.bookduet.screen.reader.words

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.zip.Deflater
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StarDictTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val folder: File get() = temporary.root

    private val explained = mapOf(
        "snow" to "Falls in winter.",
        "star" to "A light\nin the <sky>.",
        "town" to "A place."
    )

    private fun write(ending: String, bytes: ByteArray) = folder.resolve("a$ending").writeBytes(bytes)

    private fun number(value: Int) = ByteBuffer.allocate(Int.SIZE_BYTES).putInt(value).array()

    /** [type] says what an explanation is: `m` for plain text, `h` for HTML. */
    private fun dictionary(type: String, texts: (ByteArray) -> Pair<String, ByteArray> = { ".dict" to it }) {
        val index = ByteArrayOutputStream()
        val all = ByteArrayOutputStream()
        explained.forEach { (word, text) ->
            index.write(word.toByteArray() + 0 + number(all.size()) + number(text.toByteArray().size))
            all.write(text.toByteArray())
        }
        write(
            ".ifo",
            "StarDict's dict ifo file\nbookname=Test\ndescription=Ours\nsametypesequence=$type\n".toByteArray()
        )
        write(".idx", index.toByteArray())
        texts(all.toByteArray()).let { (ending, bytes) -> write(ending, bytes) }
    }

    private fun find(vararg words: String) = StarDict(folder).use { it.find(words.toList()) }

    @Test
    fun `plain text is shown as it stands, and the first word known is the one`() {
        dictionary("m")
        assertThat(find("stars", "star", "town")).containsExactly(Explained("star", "A light<br>in the &lt;sky&gt;."))
        assertThat(find("moon")).isEmpty()
        assertThat(StarDict(folder).use { it.name to it.description }).isEqualTo("Test" to "Ours")
    }

    @Test
    fun `another form of a word leads to it`() {
        dictionary("h")
        write(".syn", "stars".toByteArray() + 0 + number(1))
        assertThat(find("stars").single().word).isEqualTo("star")
    }

    @Test
    fun `packed explanations are unpacked in pieces`() {
        dictionary("h") { ".dict.dz" to packed(it, piece = 10) }
        assertThat(find("snow", "").single().html).isEqualTo("Falls in winter.")
        assertThat(find("town").single().html).isEqualTo("A place.")
    }

    @Test
    fun `a broken file is a problem that can be told, not a crash`() {
        dictionary("h") { ".dict.dz" to packed(it, piece = 10).copyOf(24) }
        assertThrows(IOException::class.java) { find("town") }
        folder.resolve("a.dict.dz").delete()
        assertThrows(IOException::class.java) { find("town") }
        dictionary("h")
        write(".idx", "town".toByteArray() + 0 + 1)
        assertThrows(IOException::class.java) { find("town") }
    }

    /** As `dictzip` does: a gzip whose header says where each piece is. */
    private fun packed(bytes: ByteArray, piece: Int): ByteArray {
        val pieces = bytes.toList().chunked(piece).map { part ->
            val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true).apply { setInput(part.toByteArray()) }
            val to = ByteArray(200)
            to.copyOf(deflater.deflate(to, 0, to.size, Deflater.SYNC_FLUSH))
        }
        fun little(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte())
        val sizes = pieces.fold(byteArrayOf()) { all, one -> all + little(one.size) }
        val table =
            "RA".toByteArray() + little(6 + sizes.size) + little(1) + little(piece) + little(pieces.size) + sizes
        val head = byteArrayOf(0x1F, 0x8B.toByte(), 8, 4, 0, 0, 0, 0, 0, 3) + little(table.size) + table
        return pieces.fold(head) { all, one -> all + one }
    }
}
