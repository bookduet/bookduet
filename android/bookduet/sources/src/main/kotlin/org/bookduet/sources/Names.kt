package org.bookduet.sources

/**
 * Titles and authors in the one way the app writes them. Libraries write them in many, and a book that is in several of
 * them is one book only when its names are the same.
 */
object Names {
    /** "Leo Tolstoy" from "Tolstoy, Leo, graf, 1828-1910", and "Лев Толстой" from "Лев Николаевич Толстой". */
    fun person(said: String): String {
        val parts = said.replace(Explained, "").removePrefix("Sir ").split(',').map { it.trim() }
            .filterIndexed { index, part -> index == 0 || !Younger.matches(part) }
        val name = if (parts.size == 1 || Years.containsMatchIn(parts[1])) parts[0] else "${parts[1]} ${parts[0]}"
        val words = name.split(Regex("\\s+"))
        return words.filterIndexed { index, word -> index !in 1..<words.lastIndex || !Patronymic.matches(word) }
            .joinToString(" ").trim()
    }

    /** "Лев Толстой" from "Leo Tolstoy" or "Толстой", for a book in Russian. [name] when it isn't known. */
    fun inRussian(name: String): String = RussianAuthors[name] ?: RussianAuthors[name.substringAfterLast(' ')]
        ?: RussianAuthors.values.find { it.substringAfterLast(' ') == name } ?: name

    /** "Moby Dick" from "Moby Dick; Or, The Whale", and "Emma" from "Emma, by Jane Austen (version 3)". */
    fun title(said: String): String =
        Extras.fold(said.lines().first()) { title, extra -> title.replace(extra, "") }.trim().ifEmpty { said.trim() }

    private val Explained = Regex("\\s*[(\\[][^)\\]]*[)\\]]")
    private val Years = Regex("\\d")

    /** After a comma it is no first name. */
    private val Younger = Regex("(jr|sr|junior|senior|p[èe]re|fils|esq|i{2,3}|iv|мл|ст)\\.?", RegexOption.IGNORE_CASE)
    private val Patronymic = Regex("\\p{IsCyrillic}+(вич|вна|ична|ьич)", RegexOption.IGNORE_CASE)
    private val Extras = listOf(
        Regex("[,:]?\\s*[(\\[]?\\bversion \\d+.*$", RegexOption.IGNORE_CASE),
        Regex(", by \\p{Lu}[^,;]*$"),
        Regex("[;,:] or\\b,? .*$", RegexOption.IGNORE_CASE),
        Regex(", complete$", RegexOption.IGNORE_CASE)
    )
}
