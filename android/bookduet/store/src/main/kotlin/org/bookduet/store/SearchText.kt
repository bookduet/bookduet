package org.bookduet.store

import java.text.Normalizer

private val Accents = Regex("\\p{Mn}+")
private val NotWords = Regex("(?:[^\\p{L}\\p{N}]|ʼ)+")

// The last one, U+02BC, is a letter to Unicode. Ukrainian texts use it as an apostrophe.
private val Apostrophes = Regex("(?<=\\p{L})['‘’ʼ](?=\\p{L})")
private val OneLetterWords = Regex("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]")

/** More words than this are a pasted page, which SQLite refuses. */
private const val MostWords = 20

/**
 * Text as it is stored for sorting and compared in a search: small letters, no accents, no punctuation.
 *
 * "Ёлка" and "елка", "Brontë" and "bronte" become the same. So do "й" and "и", which are the same letter with and
 * without a mark; as both the books and the search go through here, "Толстой" is still found by its own name.
 *
 * The database keeps the result of this and of [wordsOf]. A change here needs a migration that writes `sortTitle`,
 * `sortAuthor`, `same` and `words` anew, which Room doesn't ask for: no table changes.
 */
fun plainText(text: String): String = Normalizer.normalize(text.replace(Apostrophes, " "), Normalizer.Form.NFD)
    .replace(Accents, "").lowercase().replace(NotWords, " ").trim()

/**
 * The words a book is found by. "O'Brien" is found as "brien" and as "obrien". Chinese and Japanese don't separate
 * words, so there each letter counts as one.
 */
internal fun wordsOf(text: String): String {
    val joined = text.split(' ').filter { Apostrophes.containsMatchIn(it) }.map { it.replace(Apostrophes, "") }
    return separated((listOf(text) + joined).joinToString(" "))
}

/**
 * What two copies of the same book have in common: "Лев Толстой" and "Толстой, Лев" are one author. Null when there is
 * no author, because titles alone, such as "Poems", are shared by many books.
 */
fun samenessOf(title: String, author: String): String? {
    val names = plainText(author).split(' ').filter { it.isNotEmpty() }.sorted()
    return if (names.isEmpty()) null else "${plainText(title)}|${names.joinToString(" ")}"
}

/**
 * Who wrote it. Empty when a source has something else there: the name of a file, as programs that read a PDF put it, a
 * word for "unknown", or no letter at all.
 */
internal fun authorIn(author: String): String = author.takeUnless { name ->
    name.none { it.isLetter() } || FileName.containsMatchIn(name) || plainText(name) in Unknown
}.orEmpty()

private val FileName =
    Regex("\\.(?:pdf|djvu?|docx?|txt|rtf|x?html?|epub|fb2|mobi|azw3?|chm|lit|prc|zip|rar)$", RegexOption.IGNORE_CASE)
private val Unknown =
    setOf("unknown", "unknown author", "author unknown", "неизвестен", "автор неизвестен", "неизвестный автор")
        .map(::plainText).toSet()

/** What the ten and the thirteen digits of one ISBN have in common. Null when [isbn] is neither. */
internal fun isbnKey(isbn: String?): String? {
    val digits = isbn.orEmpty().filter { it.isDigit() || it == 'X' || it == 'x' }
    return when {
        digits.length == ShortIsbn -> digits.dropLast(1)
        digits.length != LongIsbn -> null
        digits.startsWith(Books978) -> digits.drop(Books978.length).dropLast(1)
        else -> digits
    }
}

/** Volumes of one book may share an ISBN. The numbers in their titles, "2" or "II", tell them apart. */
fun differInNumber(title: String, other: String): Boolean = numbersIn(title) != numbersIn(other)

private fun numbersIn(title: String) = plainText(title).split(' ')
    .mapNotNull { word -> word.toIntOrNull() ?: Roman.indexOf(word).takeIf { it >= 0 }?.plus(1) }

private val Roman = "i ii iii iv v vi vii viii ix x xi xii".split(' ')

private const val Books978 = "978"
private const val ShortIsbn = 10
private const val LongIsbn = 13

/** What SQLite looks for: books with a word starting with each word of [text]. Null when it has no words. */
internal fun matchOf(text: String): String? =
    separated(text).split(' ').filter { it.isNotEmpty() }.take(MostWords).joinToString(" ") { "\"$it*\"" }
        .ifEmpty { null }

/** Whether every word of [search] is in [text], whatever its capitals and accents. */
fun hasWords(text: String, search: String): Boolean {
    val plain = plainText(text)
    return plainText(search).split(' ').all { it in plain }
}

private fun separated(text: String) = plainText(text).replace(OneLetterWords, " $0 ").replace(NotWords, " ").trim()
