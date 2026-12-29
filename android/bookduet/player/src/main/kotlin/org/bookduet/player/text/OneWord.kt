package org.bookduet.player.text

import java.text.Normalizer

/** Finds a [word], or a few in a row, where the server finds it too: alone, and however the book writes its letters. */
internal class OneWord(word: String) {
    private val pattern = plain(word).split(Spaces).joinToString("\\s+", "(?<!$Letter)", End) { Regex.escape(it) }
        .toRegex(RegexOption.IGNORE_CASE)

    operator fun contains(sentence: Sentence): Boolean = pattern.containsMatchIn(plain(sentence.text))

    private companion object {
        const val Letter = "[\\p{L}\\p{N}\\p{M}_]"
        // "Don't" isn't "Don", but "Don's" is Don's.
        const val End = "(?!$Letter|'(?!s(?!$Letter))$Letter)"
        val Apostrophes = Regex("[’ʼ]")
        val Spaces = Regex("\\s+")

        fun plain(text: String): String =
            Normalizer.normalize(text.trim(), Normalizer.Form.NFC).replace(Apostrophes, "'")
    }
}
