package org.bookduet.source.phone

import java.nio.charset.Charset

/** What a file or a folder is called says, when nothing in it does. */
internal data class Named(val title: String, val author: String?)

/**
 * "Author - Title", as most files are called, also with a number between the two. [folders] are those it is in: when
 * one has the name of what comes last, that is the author, as in calibre's "Author/Title/Title - Author".
 */
internal fun namedBy(name: String, folders: List<String> = emptyList()): Named {
    val parts = name.replace('_', ' ').split(" - ", " – ", " — ").map { it.trim() }.filter { it.isNotEmpty() }
    return when {
        parts.size < 2 -> Named(parts.firstOrNull() ?: name, null)
        folders.any { it.equals(parts.last(), ignoreCase = true) } ->
            Named(parts.dropLast(1).joinToString(" - "), parts.last())
        // "01 - The Raven": a place in a row, not an author.
        parts.first().none(Char::isLetter) -> namedBy(parts.drop(1).joinToString(" - "), folders)
        else -> Named(parts.last(), parts.first())
    }
}

/** "Carroll, Lewis" is Lewis Carroll. "Ann Lee, Bob Ray" are two people. */
internal fun personOf(name: String): String {
    val (last, first) = name.split(',').map { it.trim() }.takeIf { it.size == 2 } ?: return name.trim()
    return if (' ' in last || first.isEmpty() || last.isEmpty()) name.trim() else "$first $last"
}

/** Names with numbers in the order people count in: 2 before 10. */
internal val Naturally = Comparator<String> { one, other ->
    val a = Pieces.findAll(one).map { it.value }.toList()
    val b = Pieces.findAll(other).map { it.value }.toList()
    a.zip(b).firstNotNullOfOrNull { (x, y) -> compared(x, y).takeIf { it != 0 } } ?: a.size.compareTo(b.size)
}

private fun compared(one: String, other: String): Int {
    val numbers = one.toBigIntegerOrNull() to other.toBigIntegerOrNull()
    val (a, b) = numbers
    return if (a != null && b != null) a.compareTo(b) else one.compareTo(other, ignoreCase = true)
}

private val Pieces = Regex("\\d+|\\D+")

/** A text without marks of its form, with an empty line between paragraphs at most. */
internal fun plainOf(text: String): String? = text
    .replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</li>"), "\n").replace(Regex("<[^<>]*>"), "")
    .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
    .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    .lines().map { it.replace(Regex("\\s+"), " ").trim() }.joinToString("\n")
    .replace(Regex("\n{3,}"), "\n\n").trim().ifEmpty { null }

/** The year in a date however it is written. */
internal fun yearOf(date: String?): Int? =
    date?.let { Regex("(?<!\\d)(1\\d{3}|20\\d{2})(?!\\d)").find(it) }?.value?.toInt()?.takeIf { it != UnknownYear }

/** An ISBN in [text], without its hyphens. */
internal fun isbnOf(text: String?): String? = text?.substringAfterLast(':')?.filter { it.isLetterOrDigit() }
    ?.takeIf { Regex("97[89]\\d{10}|\\d{9}[\\dXx]").matches(it) }

/**
 * Russian tags of old programs, which say they are Western letters: "×åõîâ" is "Чехов". Text in a Western language has
 * more plain letters than accented ones, but for a word such as "Été".
 */
internal fun repaired(text: String): String {
    val letters = text.filter { it.isLetter() || it.code in HighLetters }
    val high = letters.count { it.code in HighLetters }
    val isWestern = text.all { it.code <= HighLetters.last }
    val isRussian = isWestern && high >= FewestHigh && high * 2 > letters.length
    return if (isRussian) String(text.toByteArray(Charsets.ISO_8859_1), Cyrillic) else text
}

/** How many printed pages [bytes] of text in [title]'s language are, about. */
internal fun pagesOf(bytes: Long, title: String, oneByte: Boolean = false): Int? {
    val each = if (!oneByte && title.any { it.isLetter() && it.code > LastLatin }) TwoByteLetter else 1.0
    return (bytes / each / LettersOnPage).toInt().coerceAtLeast(1).takeIf { bytes > 0 }
}

internal val Cyrillic: Charset = Charset.forName("windows-1251")

/** Calibre writes 0101-01-01 for a date it doesn't know, others 1000. */
private const val UnknownYear = 1000
private const val FewestHigh = 4
private const val LettersOnPage = 1_800
private const val TwoByteLetter = 1.8
private const val LastLatin = 0x24F
private val HighLetters = 0xC0..0xFF
