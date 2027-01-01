package org.bookduet.player.text

import java.util.Locale

private val NoteMark = Regex("""\s*(?:[\[({]?\d{1,3}[])}]?|[*†‡]+)\s*""")

/** What a number behind it goes on with. */
private const val Opening = "({:/§-\u2010\u2011\u2012\u2013"

/**
 * Hears a document element by element and says its sentences, each with its place as an EPUB CFI: the way through the
 * elements and how many letters into the text, counted just as the reader's page does (foliate's epubcfi.js).
 */
internal class Telling(
    /** The way to the document in the book, as in "/6/4". */
    private val document: String,
    private val language: Locale,
    private val say: (Sentence) -> Unit
) {
    private class Element(val step: Int, val silent: Boolean, val block: Boolean, val link: Int? = null) {
        var elements = 0

        /** Letters since the last element in it. */
        var letters = 0
    }

    /** A stretch of text without elements in it, that starts [from] in what is heard. */
    private class Stretch(val from: Int, val steps: List<Int>, val letters: Int)

    private val open = ArrayDeque(listOf(Element(0, silent = false, block = true)))
    private val heard = StringBuilder()
    private val stretches = mutableListOf<Stretch>()

    fun open(silent: Boolean = false, block: Boolean = true, isLink: Boolean = false) {
        if (block) flush()
        val inside = open.last()
        inside.elements++
        inside.letters = 0
        open += Element(inside.elements * 2, silent || inside.silent, block, heard.length.takeIf { isLink })
    }

    fun close() {
        val closed = open.removeLast()
        if (closed.block) flush()
        closed.link?.let(::skipNoteMark)
    }

    /**
     * A number right behind a word, that leads elsewhere, is for the eye: few books say which links are notes. In
     * "(12)" or "3:16" it belongs to the text, and in "[12]" it is a note as well.
     */
    private fun skipNoteMark(from: Int) {
        val before = heard.getOrNull(from - 1) ?: return
        if (from > heard.length || before.isWhitespace() || before in Opening) return
        if (!NoteMark.matches(heard.substring(from))) return
        heard.setLength(from)
        stretches.removeAll { it.from >= from }
    }

    fun text(text: String) {
        val inside = open.last()
        if (!inside.silent) {
            stretches += Stretch(heard.length, open.drop(1).map { it.step } + (inside.elements * 2 + 1), inside.letters)
            heard.append(text)
        }
        inside.letters += text.length
    }

    /** What was heard is all of a paragraph. */
    fun flush() {
        // A line that ends in the file doesn't end the sentence.
        val text = heard.map { if (it.isWhitespace()) ' ' else it }.joinToString("")
        val all = sentencesIn(text, language)
        all.forEachIndexed { index, (from, to) ->
            say(Sentence(spoken(text.substring(from, to)), at(from), range(from, to), index == all.lastIndex))
        }
        heard.clear()
        stretches.clear()
    }

    private fun at(index: Int) = "epubcfi($document!${stepsAt(index).toPath()})"

    private fun range(from: Int, to: Int): String {
        val start = stepsAt(from)
        val end = stepsAt(to - 1, after = 1)
        return "epubcfi($document!/${start.first.first()},${start.toPath(1)},${end.toPath(1)})"
    }

    private fun stepsAt(index: Int, after: Int = 0): Pair<List<Int>, Int> {
        val stretch = stretches.last { it.from <= index }
        return stretch.steps to stretch.letters + index - stretch.from + after
    }

    private fun Pair<List<Int>, Int>.toPath(from: Int = 0) = first.drop(from).joinToString("") { "/$it" } + ":$second"
}
