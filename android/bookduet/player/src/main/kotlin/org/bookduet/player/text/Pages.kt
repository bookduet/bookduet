package org.bookduet.player.text

import java.util.Locale
import org.bookduet.file.PicturePages
import org.bookduet.file.isChapterTitle
import org.bookduet.library.WhySilent

/** A few pages are enough to know whether a book says what is on them. */
private const val Sample = 12
private const val ManyLetters = 40

/** A picture book has as many on a page. Those of a stamp are the same on all. */
private const val SomeLetters = 10
private const val WithWords = 0.2

/**
 * How often a line has to be at the edge of a page, within how many of them, to belong to them all. Further apart it
 * is a short line of the text.
 */
private const val Often = 3
private const val Near = 10

/** A page with more names of chapters on it is a list of them. */
private const val NamesOnPage = 2
private const val LinesAtEdge = 2

/** There is only one of these chapters, so a number behind the name is that of the page. */
private val OnlyOne = Regex("((?:пролог|эпилог|prologue|epilogue)[^\\p{L}\\d]*)\\d{1,5}", RegexOption.IGNORE_CASE)

/** A line that ends much earlier than the others ends its paragraph. */
private const val Short = 0.7
private const val MostAreShorter = 0.9

/** What a word cut at the end of a line has there. Android's reader of PDFs writes one of its own. */
private const val Hyphens = "-\u2010\u00AD\u0002\uFFFE"
private val LineEnd = Regex("\r\n|[\r\n\u000B\u000C]")
private val Digits = Regex("\\d+")
private val LastNumber = Regex("(\\S+\\s.*\\S)\\s+\\d{1,5}")
private val PageNumber = Regex("[\\W_]*\\d{1,5}[\\W_]*")

/** Why a voice can't read the pages. Photographs of pages say nothing, but for one or two that were added. */
internal fun PicturePages.whySilent(): WhySilent? {
    val looked = (0 until pageCount step (pageCount / Sample).coerceAtLeast(1)).map(::wordsOn)
    val letters = looked.map { words -> words.orEmpty().filter(Char::isLetter) }
    val (many, few) = letters.filter { it.length >= SomeLetters }.partition { it.length >= ManyLetters }
    val told = many.size + few.groupingBy { it }.eachCount().count { it.value == 1 }
    return when {
        looked.all { it == null } -> WhySilent.Pictures
        told == 0 || told < looked.size * WithWords -> WhySilent.Scan
        else -> null
    }
}

/** Reads a book whose pages only say which lines are on them. */
internal fun readPages(book: PicturePages, language: Locale?): BookText {
    val pages = List(book.pageCount) { page ->
        book.wordsOn(page).orEmpty().split(LineEnd).map(String::trim).filter { it.isNotEmpty() }
    }
    val chapters = ChapterMaker()
    paragraphsIn(withoutEdges(pages)).forEach { paragraph ->
        val isTitle = isChapterTitle(paragraph.text)
        if (isTitle) chapters.headingStarts()
        paragraph.sentences(language ?: Locale.getDefault()).forEach(chapters::say)
        if (isTitle) chapters.headingEnds()
    }
    return BookText(language, chapters.all())
}

private class PageLine(val page: Int, val number: Int, val text: String)

/** Without the numbers of the pages and what is written above or below each of them. */
private fun withoutEdges(pages: List<List<String>>): List<PageLine> {
    val at = mutableMapOf<String, MutableList<Int>>()
    pages.forEachIndexed { page, lines ->
        if (lines.count(::isChapterTitle) > NamesOnPage) return@forEachIndexed
        (lines.take(LinesAtEdge) + lines.takeLast(LinesAtEdge)).map(::kindOf).distinct()
            .forEach { at.getOrPut(it) { mutableListOf() } += page }
    }
    val often = at.mapValues { (_, all) -> all.windowed(Often).filter { it.last() - it.first() < Near } }
    fun isEdge(line: String, page: Int): Boolean {
        val kind = kindOf(line)
        return when {
            PageNumber.matches(line) -> true
            often[kind].orEmpty().none { page in it.first()..it.last() } -> false
            // The name of a chapter may be above each of its pages. The first time it is the chapter's own.
            else -> !isChapterTitle(line) || at.getValue(kind).any { it in page - Near until page }
        }
    }
    return pages.flatMapIndexed { page, lines ->
        val from = lines.take(LinesAtEdge).takeWhile { isEdge(it, page) }.size
        val to = lines.size - lines.drop(from).takeLast(LinesAtEdge).takeLastWhile { isEdge(it, page) }.size
        (from until to).map { PageLine(page, it, lines[it]) }
    }
}

/** What two lines have in common that differ only in the number of the page. */
private fun kindOf(line: String): String {
    if (!isChapterTitle(line)) return line.replace(Digits, "").lowercase()
    OnlyOne.find(line)?.takeIf { it.range.last == line.lastIndex }
        ?.let { return line.substring(0, it.range.first) + it.groupValues[1] }
    val name = line.replace(LastNumber, "$1")
    // In "Part One. Chapter 2" it is the number of the chapter.
    return if (isChapterTitle(name.substringAfterLast(' '))) line else name
}

private fun paragraphsIn(lines: List<PageLine>): List<PrintedParagraph> {
    val lengths = lines.map { it.text.length }.sorted()
    val full = lengths.getOrElse((lengths.size * MostAreShorter).toInt()) { 0 }
    val all = mutableListOf(PrintedParagraph())
    var ends = false
    lines.forEach { line ->
        // What goes on with a small letter goes on.
        if (isChapterTitle(line.text) || ends && !line.text.first().isLowerCase()) all += PrintedParagraph()
        all.last().add(line)
        ends = line.text.length < full * Short || isChapterTitle(line.text)
    }
    return all.filterNot { it.isEmpty }
}

private class PrintedParagraph {
    private val joined = StringBuilder()
    private val lines = mutableListOf<Pair<Int, PageLine>>()
    val text: String get() = joined.toString()
    val isEmpty get() = joined.isEmpty()

    fun add(line: PageLine) {
        val isCut = joined.length > 1 && joined.last() in Hyphens && joined[joined.length - 2].isLetter() &&
            line.text.first().isLowerCase()
        if (isCut) joined.setLength(joined.length - 1) else if (!isEmpty) joined.append(' ')
        lines += joined.length to line
        joined.append(line.text)
    }

    /** The place of each is its page, and the line there: the page shows no more than a picture. */
    fun sentences(language: Locale): List<Sentence> {
        val text = text
        val all = sentencesIn(text, language)
        return all.mapIndexed { index, (from, to) ->
            val (start, line) = lines.last { it.first <= from }
            val at = "epubcfi(/6/${(line.page + 1) * 2}!/4/2:${line.number * MostLetters + from - start})"
            val said = spoken(text.substring(from, to)).filterNot { it in "\u0002\uFFFE" }
            Sentence(said, at, null, index == all.lastIndex)
        }
    }

    private companion object {
        /** More than there are in a line. */
        const val MostLetters = 10_000
    }
}
