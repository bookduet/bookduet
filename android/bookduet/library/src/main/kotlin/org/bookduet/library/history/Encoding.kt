package org.bookduet.library.history

import java.io.BufferedInputStream
import java.io.InputStream
import java.io.Reader
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset

private const val Sample = 64 * 1024
private const val LowByte = 0xFF
private const val Ascii = 0x80
private const val CyrillicBlock = 4
private const val Most = 0.8

/** The letters Russian uses most. In a wrong encoding a text has other ones. */
private const val CommonRussian = "оеаинтсрвл"
private val Cyrillic = listOf("windows-1251", "KOI8-R", "IBM866").map(Charset::forName)
private val Western = Charset.forName("windows-1252")

/** The text of this, in whatever encoding it was saved: Excel in Russia still writes windows-1251. */
fun InputStream.text(): Reader {
    val input = BufferedInputStream(this, Sample)
    input.mark(Sample)
    val sample = input.readNBytes(Sample)
    input.reset()
    val (encoding, mark) = encodingOf(sample)
    repeat(mark) { input.read() }
    return input.reader(encoding)
}

/** The encoding, and how many bytes say so at the start. */
private fun encodingOf(sample: ByteArray): Pair<Charset, Int> {
    val marked = listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE).associateWith { "\uFEFF".toByteArray(it) }
        .entries.find { (_, mark) -> sample.take(mark.size) == mark.toList() }
    return when {
        marked != null -> marked.key to marked.value.size
        isWide(sample, 1) -> Charsets.UTF_16LE to 0
        isWide(sample, 0) -> Charsets.UTF_16BE to 0
        isUtf8(sample) -> Charsets.UTF_8 to 0
        else -> oldEncodingOf(sample) to 0
    }
}

/** Whether every second byte, from [first], says "Latin" or "Cyrillic", as in UTF-16. */
private fun isWide(sample: ByteArray, first: Int): Boolean {
    val alphabets = (first until sample.size step 2).map { sample[it].toInt() }
    return alphabets.isNotEmpty() && alphabets.count { it == 0 || it == CyrillicBlock } > alphabets.size * Most
}

private fun isUtf8(sample: ByteArray): Boolean {
    val decoder = Charsets.UTF_8.newDecoder()
    // The sample may end in the middle of a letter, which isn't an error here.
    return !decoder.decode(ByteBuffer.wrap(sample), CharBuffer.allocate(sample.size + 1), false).isError
}

private fun oldEncodingOf(sample: ByteArray): Charset {
    val high = sample.map { it.toInt() and LowByte >= Ascii }
    // A Russian word has nothing but such letters. In French one stands here and there.
    val together = high.zipWithNext().count { (one, next) -> one && next }
    if (together * 2 < high.count { it }) return Western
    return Cyrillic.maxBy { encoding -> String(sample, encoding).count { it in CommonRussian } }
}
