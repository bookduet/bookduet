package org.bookduet.file

import java.io.BufferedReader
import java.io.File
import java.io.Writer

/** A chapter that names itself, in the languages most plain texts are in. */
private val ChapterWords = setOf(
    "глава", "часть", "пролог", "эпилог", "chapter", "part", "prologue", "epilogue", "kapitel", "teil", "chapitre",
    "partie", "capítulo", "capitulo", "capitolo"
)

/** Numbers of two words start with one of these. */
private val Tens = setOf(
    "двадцать", "тридцать", "сорок", "пятьдесят", "шестьдесят", "семьдесят", "восемьдесят", "девяносто", "сто",
    "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety", "hundred",
    "vingt", "trente", "quarante", "cinquante", "soixante", "veinte", "treinta", "cuarenta", "cincuenta"
)
private const val LongestTitle = 80

/**
 * Whether [line] of a text that has no other sign of it starts a chapter: "Part 2", "Part Two. The Road", "Prologue",
 * but not "Part of the town was dark".
 */
fun isChapterTitle(line: String): Boolean {
    val words = line.split(' ', '\u00A0').filter { it.isNotEmpty() }
    val name = words.firstOrNull()?.takeWhile(Char::isLetter).orEmpty()
    if (line.length > LongestTitle || name.lowercase() !in ChapterWords || !name.first().isUpperCase()) return false
    val number = words.getOrNull(1) ?: return true
    return words.size == 2 || words[0] != name || !number.first().isLowerCase() || !number.last().isLetter() ||
        number.substringBefore('-') in Tens
}

/**
 * Whether a section starts at [line]. Not only at a title: places in the text are counted by section, and those that
 * readers have saved count this way.
 */
private fun startsSection(line: String) =
    line.length <= LongestTitle && line.takeWhile(Char::isLetter).lowercase() in ChapterWords

/** The page draws a section whole: a text without chapters is cut into pieces of about this many characters. */
private const val Piece = 60_000

/** A line can't be longer than this in a text whose lines were broken by hand. */
private const val LongestBrokenLine = 90
private const val LinesToJudge = 400
private const val HeadToJudge = 64 * 1024

/** Writes the plain text in [from] as a FictionBook to [to]: the page then draws it like any other book. */
internal fun fictionBookOf(from: File, title: String, to: File) {
    val encoding = encodingOf(from.inputStream().use { it.readNBytes(HeadToJudge) })
    val broken = from.bufferedReader(encoding).useLines { isBrokenByHand(it.take(LinesToJudge).toList()) }
    from.bufferedReader(encoding).use { text ->
        to.bufferedWriter().use { Fb2Writer(it).write(title, paragraphs(text, broken)) }
    }
}

/** Whether the lines end where the page of a typewriter would, so that an empty line parts the paragraphs. */
internal fun isBrokenByHand(lines: List<String>): Boolean {
    val written = lines.filter { it.isNotBlank() }
    return written.size > 2 && lines.any { it.isBlank() } && written.all { it.length <= LongestBrokenLine } &&
        written.count { it.length > LongestBrokenLine / 2 } > written.size / 2
}

private fun paragraphs(text: BufferedReader, broken: Boolean): Sequence<String> = sequence {
    val joined = StringBuilder()
    for (line in text.lineSequence()) {
        val words = line.trim('\uFEFF', ' ', '\t', '\r', '\u00A0')
        when {
            !broken -> if (words.isNotEmpty()) yield(words)
            words.isEmpty() -> {
                if (joined.isNotEmpty()) yield(joined.toString())
                joined.clear()
            }
            else -> joined.append(if (joined.isEmpty()) "" else " ").append(words)
        }
    }
    if (joined.isNotEmpty()) yield(joined.toString())
}

private class Fb2Writer(private val to: Writer) {
    private var written = 0
    private var open = false

    fun write(title: String, paragraphs: Sequence<String>) {
        to.write("""<?xml version="1.0" encoding="utf-8"?>""")
        to.write("""<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info>""")
        to.write("<book-title>${escaped(title)}</book-title></title-info></description><body>")
        for (one in paragraphs) {
            if (startsSection(one) || !open || written > Piece) section()
            to.write(if (isChapterTitle(one)) "<title><p>${escaped(one)}</p></title>" else "<p>${escaped(one)}</p>")
            written += one.length
        }
        if (!open) section()
        to.write("</section></body></FictionBook>")
    }

    private fun section() {
        if (open) to.write("</section>")
        to.write("<section>")
        open = true
        written = 0
    }
}

/** For the text of an XML file, without the characters XML can't hold. */
fun escaped(text: String): String = buildString(text.length) {
    text.forEach {
        when {
            it == '<' -> append("&lt;")
            it == '>' -> append("&gt;")
            it == '&' -> append("&amp;")
            it == '"' -> append("&quot;")
            it < ' ' && it != '\t' && it != '\n' || it == '\uFFFE' || it == '\uFFFF' -> Unit
            else -> append(it)
        }
    }
}
