package org.bookduet.player.text

import java.text.BreakIterator
import java.util.Locale

/**
 * Hears a document element by element and says its sentences, each with its place as an EPUB CFI: the way through the
 * elements and how many letters into the text, counted just as the reader's page does (foliate's epubcfi.js).
 */
internal class Telling(
    /** The way to the document in the book, as in "/6/4". Null when places in it can't be told. */
    private val document: String?,
    private val language: Locale,
    private val say: (Sentence) -> Unit
) {
    private class Element(val step: Int, val silent: Boolean, val block: Boolean) {
        var elements = 0

        /** Letters since the last element in it. */
        var letters = 0
    }

    /** A stretch of text without elements in it, that starts [from] in what is heard. */
    private class Stretch(val from: Int, val steps: List<Int>, val letters: Int)

    private val open = ArrayDeque(listOf(Element(0, silent = false, block = true)))
    private val heard = StringBuilder()
    private val stretches = mutableListOf<Stretch>()

    fun open(silent: Boolean = false, block: Boolean = true) {
        if (block) flush()
        val inside = open.last()
        inside.elements++
        inside.letters = 0
        open += Element(inside.elements * 2, silent || inside.silent, block)
    }

    fun close() {
        if (open.last().block) flush()
        open.removeLast()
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
        sentencesIn(text).forEach { (from, to) ->
            say(
                Sentence(
                    text.substring(from, to).replace(Spaces, " ").replace(SoftHyphen, ""),
                    at(from),
                    range(from, to)
                )
            )
        }
        heard.clear()
        stretches.clear()
    }

    private fun sentencesIn(text: String): List<Pair<Int, Int>> {
        if (text.none(Char::isLetterOrDigit)) return emptyList()
        val breaks = BreakIterator.getSentenceInstance(language).apply { setText(text) }
        return generateSequence(breaks.next().takeIf { it > 0 }) { breaks.next().takeIf { it != BreakIterator.DONE } }
            .toList().let { listOf(0) + it }.zipWithNext()
            .flatMap { (from, to) -> shorter(text, from, to) }
            .map { (from, to) ->
                val end = text.substring(from, to).trimEnd().length + from
                (from until end).firstOrNull { text[it] != ' ' } to end
            }
            .mapNotNull { (from, to) -> from?.let { it to to } }
            .filter { (from, to) -> text.substring(from, to).any(Char::isLetterOrDigit) }
    }

    /** A voice takes only so much at once, and starts sooner with less. */
    private fun shorter(text: String, from: Int, to: Int): List<Pair<Int, Int>> {
        if (to - from <= Longest) return listOf(from to to)
        val most = text.substring(from, from + Longest)
        val pause = most.lastIndexOfAny(charArrayOf(',', ';', ':')).takeIf { it > Longest / 2 } ?: most.lastIndexOf(' ')
        val end = from + (if (pause > 0) pause + 1 else Longest)
        return listOf(from to end) + shorter(text, end, to)
    }

    private fun at(index: Int) = document?.let { "epubcfi($it!${stepsAt(index).toPath()})" }

    private fun range(from: Int, to: Int): String? {
        val start = stepsAt(from)
        val end = stepsAt(to - 1, after = 1)
        return document?.let { "epubcfi($it!/${start.first.first()},${start.toPath(1)},${end.toPath(1)})" }
    }

    private fun stepsAt(index: Int, after: Int = 0): Pair<List<Int>, Int> {
        val stretch = stretches.last { it.from <= index }
        return stretch.steps to stretch.letters + index - stretch.from + after
    }

    private fun Pair<List<Int>, Int>.toPath(from: Int = 0) = first.drop(from).joinToString("") { "/$it" } + ":$second"

    private companion object {
        const val Longest = 400
        const val SoftHyphen = "\u00AD"
        val Spaces = Regex(" +")
    }
}
