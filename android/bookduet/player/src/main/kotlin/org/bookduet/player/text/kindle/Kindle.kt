package org.bookduet.player.text.kindle

import java.io.File
import java.io.IOException
import java.util.Locale
import org.bookduet.file.CantOpen
import org.bookduet.player.text.BookText
import org.bookduet.player.text.ChapterMaker
import org.bookduet.player.text.ChapterStart
import org.bookduet.player.text.hear
import org.bookduet.player.text.localeOf
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/** One of the documents that the page makes of a book, with the chapters that start in it. */
private class Part(
    val text: String,
    /** A list of the chapters, or nothing at all: it counts as a document, but isn't read. */
    val isSkipped: Boolean,
    val starts: List<ChapterStart>,
    /** Of a chapter that starts where the document does. */
    val title: String? = null
)

/**
 * Reads all of a book, or its first [most] sentences. Throws [CantOpen] for a book that is locked, and [IOException]
 * for one that is damaged.
 */
internal fun readKindle(file: File, language: Locale?, most: Int = Int.MAX_VALUE): BookText = try {
    KindleFile.of(file).use { textOf(it, language, ChapterMaker(most)) }
} catch (@Suppress("TooGenericExceptionCaught") problem: RuntimeException) {
    // A number in a damaged file leads anywhere.
    throw IOException("Damaged", problem)
}

private fun textOf(book: KindleFile, language: Locale?, chapters: ChapterMaker): BookText {
    val spoken = language ?: book.language?.let(::localeOf)
    val parts = if (book.isNew) newParts(book) else oldParts(book)
    parts.takeWhile { !chapters.isFull }.forEachIndexed { index, part ->
        if (part.isSkipped) return@forEachIndexed
        part.title?.let(chapters::start)
        chapters.hear(part.text, "/6/${(index + 1) * 2}", spoken ?: Locale.ROOT, part.starts, isXhtml = book.isNew)
    }
    return BookText(spoken, chapters.all())
}

private const val LongestHeading = 100

/** A list of chapters is for the eye, but it may be in one document with the whole book. */
private fun isOfLinks(text: String): Boolean {
    val document = Jsoup.parse(text)
    val links = document.select("a").sumOf { it.text().length }
    return document.text().length - links < maxOf(links, LongestHeading)
}

// ---- The old kind: one long HTML text, whose links are numbers of bytes in it.

private val PageBreak = Regex("""<\s*(?:mbp:)?pagebreak[^>]*>""", RegexOption.IGNORE_CASE)
private val Tag = Regex("<[^<>]+>")
private val Place = Regex("""filepos=['"]?(\d+)""", RegexOption.IGNORE_CASE)
private val Guide = Regex("""<reference\b[^>]*>""", RegexOption.IGNORE_CASE)
private val GuideType = Regex("""\btype=['"]?([^'">]*)""", RegexOption.IGNORE_CASE)

/** Where [tag] leads, as it is written. */
private fun placeIn(tag: String) = Place.findAll(tag).lastOrNull()?.groupValues?.get(1)

/** Behind it there may be much that begins like a tag. Each search for the end of one would go through all of it. */
private fun endOfTags(text: String) = text.lastIndexOf('>') + 1

private fun withoutBreaks(text: String) = endOfTags(text).let { end ->
    text.substring(0, end).replace(PageBreak, "") + text.substring(end)
}

/** The page cuts the text at its page breaks, and puts an element where a link leads. */
private fun oldParts(book: KindleFile): Sequence<Part> {
    val bytes = book.text()
    // A letter for each byte, so that places in both are the same.
    val latin = String(bytes, Charsets.ISO_8859_1)
    val tags = latin.substring(0, endOfTags(latin))
    val cuts = listOf(0) + PageBreak.findAll(tags).map { it.range.first } + bytes.size
    val links = Tag.findAll(tags).mapNotNull { placeIn(it.value) }.distinct()
        .mapNotNull { name -> name.toIntOrNull()?.let { it to name } }.sortedBy { it.first }.toList()
    var next = 0
    val texts = cuts.zipWithNext { from, to ->
        buildString {
            var at = from
            while (next < links.size && links[next].first < to) {
                val (place, name) = links[next++]
                append(String(bytes, at, place - at, book.letters))
                append("""<a id="filepos$name"></a>""")
                at = place
            }
            append(String(bytes, at, to - at, book.letters))
        }.let(::withoutBreaks)
    }
    val ends = cuts.drop(1)
    // The first that ends behind the place, or -1.
    fun partAt(place: Int) = ends.binarySearch { if (it > place) 1 else -1 }.inv().takeIf { it < ends.size } ?: -1
    val contents = Guide.findAll(tags).map { it.value }
        .filter { "toc" in GuideType.find(it)?.groupValues?.get(1).orEmpty().lowercase() }
        .firstNotNullOfOrNull { placeIn(it)?.toIntOrNull() }?.let(::partAt)?.takeIf { it >= 0 }
    val starts = contents?.let { texts[it] }?.let { Jsoup.parse(it).select("a[filepos]") }.orEmpty()
        .filter { it.text().isNotBlank() && it.attr("filepos").toIntOrNull() != null }
        .groupBy({ partAt(it.attr("filepos").toInt()) }) {
            ChapterStart("id", "filepos" + it.attr("filepos"), it.text().trim())
        }
    return texts.asSequence().mapIndexed { index, text ->
        Part(text, index == contents && isOfLinks(text), starts[index].orEmpty())
    }
}

// ---- The newer kind: files as in an EPUB, each cut into a frame and what goes into it.

private class Piece(val into: Int, val number: Int, val from: Int, val length: Int)

private const val PiecesAt = 248
private const val FramesAt = 252
private const val ChaptersAt = 244
private const val GuideAt = 260

// What the numbers in the tables are about.
private const val Count = 1
private const val Label = 3
private const val Number = 4
private const val Position = 6

/** As the page looks for where a link leads: at the first name that follows. */
private val Named = Regex("""\s(id|name|aid)\s*=\s*['"]([^'"]*)['"]""", RegexOption.IGNORE_CASE)

private fun newParts(book: KindleFile): Sequence<Part> {
    val bytes = book.text()
    val frames = book.index(FramesAt)?.entries ?: throw IOException("No frames")
    val pieces = book.index(PiecesAt)?.entries.orEmpty().map {
        val (from, length) = it.all(Position)
        Piece(it.name.trim().toInt(), it.first(Number) ?: Nothing, from, length)
    }
    var next = 0
    val inFrames = frames.map { frame -> pieces.drop(next).take(frame.first(Count) ?: 0).also { next += it.size } }
    val starts = chapterStarts(book, bytes, frames, inFrames)
    val contents = book.index(GuideAt)?.entries.orEmpty().find { "toc" in it.name.lowercase().split(' ') }
        ?.let { it.first(Position) ?: it.first(Label) }
    // Together they are the text, and no part of it is in two of them.
    val length = pieces.sumOf { it.length.toLong() } + frames.sumOf { it.all(Position)[1].toLong() }
    if (length > bytes.size) throw IOException("Longer than the text")
    return frames.asSequence().zip(inFrames.asSequence()) { frame, inside ->
        val here = inside.flatMap { starts[it.number].orEmpty() }
        val text = textOf(book, bytes, frame, inside)
        Part(
            text,
            isSkipped = inside.isEmpty() || inside.any { it.number == contents } && isOfLinks(text),
            here.mapNotNull { it.start },
            here.find { it.start == null }?.title
        )
    }
}

private class Chapter(val title: String, val start: ChapterStart?)

/** How far from the start of a chapter there may be a name for it. */
private const val Far = 64 * 1024

/** By the number of the piece they start in. */
private fun chapterStarts(
    book: KindleFile,
    bytes: ByteArray,
    frames: List<Entry>,
    inFrames: List<List<Piece>>
): Map<Int, List<Chapter>> {
    val index = book.index(ChaptersAt) ?: return emptyMap()
    val from = frames.zip(inFrames).flatMap { (frame, inside) ->
        val (start, length) = frame.all(Position)
        inside.map { it.number to (start + length + it.from to it.length) }
    }.toMap()
    return index.entries.mapNotNull { one ->
        val (number, offset) = one.all(Position).takeIf { it.size >= 2 } ?: return@mapNotNull null
        val (start, length) = from[number] ?: return@mapNotNull null
        val title = Parser.unescapeEntities(index.label(one.first(Label)), false).trim().ifEmpty { null }
            ?: return@mapNotNull null
        val rest = if (offset < length) String(bytes, start + offset, minOf(length - offset, Far), book.letters) else ""
        val name = Named.find(rest)?.let { ChapterStart(it.groupValues[1].lowercase(), it.groupValues[2], title) }
        number to Chapter(title, name)
    }.groupBy({ it.first }) { it.second }
}

private fun textOf(book: KindleFile, bytes: ByteArray, frame: Entry, inside: List<Piece>): String {
    val (start, length) = frame.all(Position)
    val text = ByteArray(length + inside.sumOf { it.length })
    bytes.copyInto(text, 0, start, start + length)
    var end = length
    inside.forEach { piece ->
        val at = piece.into - start
        val from = start + length + piece.from
        text.copyInto(text, at + piece.length, at, end)
        bytes.copyInto(text, at, from, from + piece.length)
        end += piece.length
    }
    return String(text, book.letters)
}
