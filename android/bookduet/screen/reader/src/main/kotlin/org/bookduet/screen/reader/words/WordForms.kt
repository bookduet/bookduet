package org.bookduet.screen.reader.words

/** What to look up for [text] from a book, the closest first: the words, without capitals, without endings. */
internal fun formsOf(text: String): List<String> {
    val words = text.trim { !it.isLetterOrDigit() }.replace(Regex("""[\s\u00AD]+"""), " ")
    if (words.isEmpty()) return emptyList()
    val small = words.lowercase()
    val capital = small.replaceFirstChar(Char::uppercase)
    val written = listOf(words, small, capital, small.replace('ё', 'е')).distinct()
    val stems = if (' ' in small) emptyList() else shorter(small)
    return (written + stems).distinct()
}

/** For a dictionary that doesn't list the forms of its words: the likely words that [word] is a form of. */
private fun shorter(word: String): List<String> = Endings.filter { (ending) ->
    word.endsWith(ending) && word.length - ending.length >= ShortestStem
}.flatMap { (ending, instead) -> instead.map { word.dropLast(ending.length) + it } }

private const val ShortestStem = 3

private val Endings: List<Pair<String, List<String>>> = listOf(
    "ies" to listOf("y"), "es" to listOf("", "e"), "s" to listOf(""), "ing" to listOf("", "e"),
    "ed" to listOf("", "e"), "'s" to listOf(""), "’s" to listOf(""),
    "ами" to listOf("а", ""), "ями" to listOf("я", "ь"), "ого" to listOf("ый", "ий", "ой"), "его" to listOf("ий"),
    "ому" to listOf("ый", "ой"), "ыми" to listOf("ый"), "ими" to listOf("ий"), "ых" to listOf("ый"),
    "их" to listOf("ий"), "ая" to listOf("ый", "ий", "ой"), "ую" to listOf("ый", "ий"), "ое" to listOf("ый", "ой"),
    "ые" to listOf("ый"), "ой" to listOf("а", "ый"), "ый" to listOf("ой"), "ов" to listOf(""), "ем" to listOf("ь", "е"),
    "ом" to listOf("", "о"), "ах" to listOf("а", ""), "ям" to listOf("я", "ь"), "ы" to listOf("а", ""),
    "и" to listOf("а", "ь", "я", ""), "у" to listOf("а", ""), "е" to listOf("а", "", "о"), "а" to listOf("", "о"),
    "ю" to listOf("я", "ь"), "я" to listOf("ь", "й")
)
