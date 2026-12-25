@file:Suppress("MagicNumber") // Those without a name here are the sizes of the fields next to them.

package org.bookduet.source.phone

import java.nio.ByteBuffer
import java.util.Locale
import org.bookduet.store.Refused.Why

// Where things are in a Palm database and in the MOBI header of its first record.
private const val Kind = 60
private const val RecordCount = 76
private const val RecordList = 78
private const val RecordEntry = 8
private const val TextLength = 4
private const val Lock = 12
private const val Mark = 16
private const val HeaderLength = 20
private const val Encoding = 28
private const val NameAt = 84
private const val NameLength = 88
private const val FirstPicture = 108
private const val Flags = 128
private const val HasMore = 0x40
private const val Utf8 = 65001
private const val MostHeader = 1024 * 1024
private const val MostPicture = 32 * 1024 * 1024
private const val None = 0xFFFFFFFFL

// What the records after the header are about.
private const val Author = 100
private const val About = 103
private const val Isbn = 104
private const val Subject = 105
private const val Published = 106
private const val Cover = 201
private const val Title = 503
private const val Language = 524

/** Amazon's newer kinds, which have no Palm database: "TPZ" and, when locked, "DRMION". */
private val AmazonOnly = listOf("TPZ", "\u00eaDRMION")

/** A Kindle book: MOBI, AZW or AZW3, which differ inside but start alike. */
internal fun readKindle(bytes: Bytes): Found {
    val start = String(bytes.read(0, minOf(bytes.size, RecordList.toLong()).toInt()), Charsets.ISO_8859_1)
    if (AmazonOnly.any(start::startsWith)) throw Unreadable(Why.ProtectedByAmazon)
    if (!start.startsWith("BOOKMOBI", Kind)) damaged()
    val records = recordsOf(bytes)
    val first = records.first()
    val head = ByteBuffer.wrap(bytes.read(first.first, minOf(first.second, MostHeader)))
    if (head.textAt(Mark, 4) != "MOBI") damaged()
    val more = moreIn(head)
    val charset = if (head.intAt(Encoding) == Utf8) Charsets.UTF_8 else Charsets.ISO_8859_1
    fun all(what: Int) =
        more.filter { it.first == what }.map { String(it.second, charset).trim() }.filter { it.isNotEmpty() }
    val title = all(Title).firstOrNull()
        ?: head.bytesAt(head.intAt(NameAt), head.intAt(NameLength)).toString(charset).trim().ifEmpty { null }
    val author = all(Author).joinToString { personOf(it) }.ifEmpty { null }
    if (head.shortAt(Lock) != 0) throw Unreadable(Why.ProtectedByAmazon, title, author)
    val picture = more.find { it.first == Cover }?.second?.takeIf { it.size == Int.SIZE_BYTES }
        ?.let { ByteBuffer.wrap(it).int.toUInt().toLong() }?.takeIf { it != None }
        ?.let { records.getOrNull((head.intAt(FirstPicture) + it).toInt()) }
    val info = Info(
        title = title,
        author = author,
        language = all(Language).firstOrNull()?.let { Locale.forLanguageTag(it).toLanguageTag() },
        about = all(About).firstOrNull()?.let(::plainOf),
        genres = all(Subject).flatMap { it.split(';') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
        pages = pagesOf(head.intAt(TextLength).toLong(), title.orEmpty()),
        year = yearOf(all(Published).firstOrNull()),
        isbn = all(Isbn).firstNotNullOfOrNull(::isbnOf)
    )
    return Found(info, picture?.takeIf { it.second <= MostPicture }?.let { bytes.read(it.first, it.second) })
}

/** Where each record starts and how long it is. A list that leads past the end means the file is cut short. */
private fun recordsOf(bytes: Bytes): List<Pair<Long, Int>> {
    val count = ByteBuffer.wrap(bytes.read(RecordCount.toLong(), 2)).short.toInt() and 0xFFFF
    if (count == 0) damaged()
    val list = ByteBuffer.wrap(bytes.read(RecordList.toLong(), count * RecordEntry))
    val starts = List(count) { list.getInt(it * RecordEntry).toUInt().toLong() } + bytes.size
    return starts.zipWithNext { start, end ->
        if (start >= end) damaged()
        start to (end - start).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}

/** The numbered records after the header ("EXTH"): authors, dates, the cover. */
private fun moreIn(head: ByteBuffer): List<Pair<Int, ByteArray>> {
    if (head.intAt(Flags) and HasMore == 0) return emptyList()
    val start = Mark + head.intAt(HeaderLength)
    if (head.textAt(start, 4) != "EXTH") return emptyList()
    var at = start + 12
    return List(head.intAt(start + 8).coerceIn(0, MostHeader / 8)) {
        val length = head.intAt(at + 4)
        if (length < 8) damaged()
        val one = head.intAt(at) to head.bytesAt(at + 8, length - 8)
        at += length
        one
    }
}

private fun ByteBuffer.bytesAt(at: Int, count: Int): ByteArray {
    if (at < 0 || count < 0 || at.toLong() + count > limit()) damaged()
    return array().copyOfRange(at, at + count)
}

private fun ByteBuffer.textAt(at: Int, count: Int) = String(bytesAt(at, count), Charsets.ISO_8859_1)

private fun ByteBuffer.intAt(at: Int) = ByteBuffer.wrap(bytesAt(at, Int.SIZE_BYTES)).int

private fun ByteBuffer.shortAt(at: Int) = ByteBuffer.wrap(bytesAt(at, Short.SIZE_BYTES)).short.toInt() and 0xFFFF
