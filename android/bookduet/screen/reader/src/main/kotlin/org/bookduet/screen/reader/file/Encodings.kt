@file:Suppress("MagicNumber") // The marks at the start of a text.

package org.bookduet.screen.reader.file

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

private val Marks = listOf(
    byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) to Charsets.UTF_8,
    byteArrayOf(0xFF.toByte(), 0xFE.toByte()) to Charsets.UTF_16LE,
    byteArrayOf(0xFE.toByte(), 0xFF.toByte()) to Charsets.UTF_16BE,
    // UTF-16 without a mark, as it shows in the first "<?" of an XML file.
    byteArrayOf(0x3C, 0, 0x3F, 0) to Charsets.UTF_16LE,
    byteArrayOf(0, 0x3C, 0, 0x3F) to Charsets.UTF_16BE
)

/** The encoding that the first bytes of a text name. */
internal fun encodingByMark(head: ByteArray): Charset? =
    Marks.find { (mark) -> head.size >= mark.size && mark.indices.all { head[it] == mark[it] } }?.second

/** The encoding of a text that doesn't say, judged by its start. */
internal fun encodingOf(head: ByteArray): Charset = encodingByMark(head) ?: if (isUtf8(head)) {
    Charsets.UTF_8
} else {
    guessOf(head)
}

/** The letters that every other letter of a Russian, Ukrainian or Bulgarian text is one of. */
private const val Common = "оеаинтсрвл"
private val Cyrillic = listOf("windows-1251", "KOI8-R", "IBM866", "x-MacCyrillic")
private val Western = Charset.forName("windows-1252")

/** Old texts are in Cyrillic, where most letters are beyond ASCII, or in a western language, where few are. */
private fun guessOf(head: ByteArray): Charset {
    val beyond = head.count { it < 0 }
    val letters = beyond + head.count { Char(it.toInt() and 0xFF) in 'a'..'z' }
    if (beyond * 3 < letters) return Western
    return Cyrillic.filter(Charset::isSupported).map(Charset::forName)
        .maxByOrNull { charset -> head.toString(charset).count { it in Common } } ?: Western
}

/** The last character may be cut in the middle. */
private fun isUtf8(head: ByteArray): Boolean = (0..3).any { cut ->
    try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(head, 0, (head.size - cut).coerceAtLeast(0)))
        true
    } catch (_: CharacterCodingException) {
        false
    }
}
