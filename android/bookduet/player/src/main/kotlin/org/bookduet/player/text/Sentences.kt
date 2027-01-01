package org.bookduet.player.text

import java.text.BreakIterator
import java.util.Locale

/** A voice takes only so much at once, and starts sooner with less. */
private const val Longest = 400
private const val SoftHyphen = "\u00AD"
private val Spaces = Regex(" +")

/** A dot behind one of these ends no sentence when a name follows: "Mr. Holmes", "А. С. Пушкин", "ул. Садовая". */
private val ShortWord = Regex(
    "(?<![\\p{L}\\p{N}])(?:Mr|Mrs|Ms|Messrs|Dr|St|Prof|Capt|Col|Gen|Lt|Sgt|Maj|Rev|Hon|Mme|Mlle|[A-HJ-Z]|[А-ЮЁ]|" +
        "ул|св|проф|гр|тов|акад|доц|пер|просп|наб|(?<!\\d |\\d)г)\\.$"
)

/** More than the longest of them has. */
private const val ShortWordLength = 12

/** Where each sentence of [text], a paragraph without line breaks, starts and ends. */
internal fun sentencesIn(text: String, language: Locale): List<Pair<Int, Int>> {
    if (text.none(Char::isLetterOrDigit)) return emptyList()
    val breaks = BreakIterator.getSentenceInstance(language).apply { setText(text) }
    return generateSequence(breaks.next().takeIf { it > 0 }) { breaks.next().takeIf { it != BreakIterator.DONE } }
        .filter { end -> end == text.length || !goesOn(text, end) }
        .toList().let { listOf(0) + it }.zipWithNext()
        .flatMap { (from, to) -> shorter(text, from, to) }
        .map { (from, to) ->
            val end = text.substring(from, to).trimEnd().length + from
            (from until end).firstOrNull { text[it] != ' ' } to end
        }
        .mapNotNull { (from, to) -> from?.let { it to to } }
        .filter { (from, to) -> text.substring(from, to).any(Char::isLetterOrDigit) }
}

/** As a voice is to say it. */
internal fun spoken(text: String) = text.replace(Spaces, " ").replace(SoftHyphen, "")

/** Whether the sentence that seems to end at [end] goes on. */
private fun goesOn(text: String, end: Int): Boolean {
    var wordEnd = end
    while (wordEnd > 0 && text[wordEnd - 1] == ' ') wordEnd--
    return ShortWord.containsMatchIn(text.substring(maxOf(0, wordEnd - ShortWordLength), wordEnd))
}

/**
 * [said], a sentence, as it was taken apart before "Mr. Holmes" was known to go on: behind some of its short words.
 * Null unless each part [isThere].
 */
internal fun olderSentences(said: String, isThere: (String) -> Boolean): List<String>? {
    if (isThere(said)) return listOf(said)
    return said.indices.filter { said[it] == ' ' && goesOn(said, it) }.firstNotNullOfOrNull { end ->
        said.substring(0, end).takeIf(isThere)?.let { first ->
            olderSentences(said.substring(end + 1), isThere)?.let { listOf(first) + it }
        }
    }
}

private fun shorter(text: String, from: Int, to: Int): List<Pair<Int, Int>> = buildList {
    var start = from
    while (to - start > Longest) {
        val most = text.substring(start, start + Longest)
        val pause = most.lastIndexOfAny(charArrayOf(',', ';', ':')).takeIf { it > Longest / 2 } ?: most.lastIndexOf(' ')
        val end = start + (if (pause > 0) pause + 1 else Longest)
        add(start to end)
        start = end
    }
    add(start to to)
}
