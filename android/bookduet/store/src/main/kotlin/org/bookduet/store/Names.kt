@file:Suppress("TooManyFunctions") // One for each rule.

package org.bookduet.store

import java.text.Normalizer

// How two ways of writing a title or a name are told to be the same, in Latin and Cyrillic letters alike. Our server
// has the same rules in works/names.ts, and docs/bookduet/rules/names.json has what both must answer. A change needs a
// migration that empties `works.called`, which is then filled anew.

/** The name without what a shop adds to it: "The Academy" for "The Academy (The Survivors Book Ten)". For searching. */
fun bareTitle(title: String): String = Title.of(title, ::mayDescribe).bare

/** One author finds more than several. "Arkady and Boris Strugatsky" stay together: the first alone has no surname. */
fun searchedAuthor(author: String): String {
    val together = author.split(TwoNames, limit = 2).first()
    val first = firstAuthor(together)
    return if (plainWords(first).size == 1) together else first
}

/** What the titles of one book have in common: "wool" for "Wool" and "Wool (Wool Trilogy Series)". */
internal fun calledOf(title: String): String = titleKey(Title.of(title).bare)

/**
 * Whether two names are surely those of one book. A volume isn't the whole, and neither is a book made from it. Where
 * this isn't sure, the books are two: "Outlander" and "Outlander: A Breath of Snow and Ashes".
 */
fun isSameBook(title: String, author: String, other: String, otherAuthor: String): Boolean =
    isSameAuthor(author, otherAuthor) && areOneTitle(Title.of(title), Title.of(other))

/** Whether the work is the book of this title and author, however either is written. */
fun Work.isNamed(title: String, author: String): Boolean = same != null && same == samenessOf(title, author) ||
    calledOf(this.title) == calledOf(title) && isSameBook(this.title, this.author, title, author)

private fun isSameAuthor(one: String, other: String): Boolean {
    val (few, many) = listOf(nameWords(one), nameWords(other)).sortedBy { it.size }
    return few.isNotEmpty() && many.containsAll(few) && (few.size > 1 || many.size == 1)
}

private fun areOneTitle(one: Title, other: Title): Boolean {
    val called = titleKey(one.bare)
    return when {
        one.isOther != other.isOther || differInVolume(one, other) -> false
        one.key == other.key -> one.key.isNotEmpty()
        called.isEmpty() || called != titleKey(other.bare) -> false
        // Two books of a series may differ only in how they are described.
        one.key != called && other.key != called -> false
        // "Queste: Septimus Heap Book 4" is Queste, but "The Dark Tower: Wizard and Glass Book 4" isn't The Dark Tower.
        else -> listOf(one, other).none { it.isNumbered } || listOf(one, other).all { numbersIn(it.inside) != "" }
    }
}

/** "Catch-22 (Catch-22, #1)" and "Catch-22" are one: the second only says less. */
private fun differInVolume(one: Title, other: Title): Boolean {
    fun bothSay(a: String, b: String) = a.isNotEmpty() && b.isNotEmpty()
    fun differ(a: String, b: String) = bothSay(a, b) && a != b
    val (nameA, addedA) = numbersIn(one.bare) to numbersIn(one.added)
    val (nameB, addedB) = numbersIn(other.bare) to numbersIn(other.added)
    return if (bothSay(nameA, nameB) || bothSay(addedA, addedB)) {
        differ(nameA, nameB) || differ(addedA, addedB)
    } else {
        differ(nameA.ifEmpty { addedA }, nameB.ifEmpty { addedB })
    }
}

/** A title as the book is called, and what a shop or a file adds to it: [behind] it, and [inside] brackets. */
private class Title(val whole: String, val bare: String, val behind: String, val inside: String) {
    val key = titleKey(whole)

    /** Beside the title, the year or the count of an edition says nothing of the volume. */
    val added = "$behind $inside".replace(Edition, " ")

    val isNumbered get() = numbersIn(behind.replace(Edition, " ")) != "" || NumberInWords.containsMatchIn(behind)

    /** Its brackets say that it is a part of the book, or made from it. */
    val isOther = listOf(OtherBook, PartInside).any { rule -> Brackets.findAll(whole).any { it.value.contains(rule) } }

    companion object {
        fun of(written: String, isAdded: (String) -> Boolean = ::describes): Title {
            val title = written.take(LongestTitle)
            val outside = title.replace(Brackets, " ").replace(Spaces, " ").trim()
            if (outside.isEmpty()) return Title(title, title, "", "")
            val names = generateSequence(outside to "") { (name, behind) ->
                Subtitle.matchEntire(name)?.destructured?.takeIf { (_, subtitle) -> isAdded(subtitle) }
                    ?.let { (shorter, subtitle) -> shorter to "$subtitle $behind" }
            }
            val (bare, behind) = names.last()
            return Title(title, bare, behind, Brackets.findAll(title).joinToString(" ") { it.value })
        }
    }
}

/** Whether a subtitle only says what kind of book it is, or its place in a series, and so is no part of its name. */
private fun describes(subtitle: String): Boolean = !isOfOther(subtitle) &&
    listOf(Praise, Explains, InSeries).any { it.containsMatchIn(subtitle) }

/** Long enough to be no name, most of the time. Not after a series: "Narnia: The Lion, the Witch and the Wardrobe". */
private fun mayDescribe(subtitle: String): Boolean {
    val words = subtitle.split(Spaces).size
    val isLong = words >= LongSubtitle && subtitle.none { it in '0'..'9' } ||
        words >= LongAfterArticle && Article.containsMatchIn(subtitle)
    return describes(subtitle) || isLong && !isOfOther(subtitle)
}

private fun isOfOther(subtitle: String) = OtherBook.containsMatchIn(subtitle) || PartOfIt.containsMatchIn(subtitle)

/** The same for every way to write a title: without case, accents, script, brackets or a leading article. */
private fun titleKey(title: String): String {
    val words = plainWords(title.replace(Brackets, " ").ifBlank { title })
    return (if (words.size > 1 && words[0] in Articles) words.drop(1) else words).joinToString(" ")
}

/** The first of several authors. "Bulgakov, Mikhail" is one. */
private fun firstAuthor(author: String): String {
    val all = author.split(Authors)
    val parts = all.first().split(Commas)
    return if (all.size == 1 && parts.size == 2 && plainWords(parts[0]).size == 1) all.first() else parts[0]
}

private fun nameWords(author: String): Set<String> {
    val words = plainWords(firstAuthor(author)).filterNot { word -> word.all { it in '0'..'9' } }
    return words.filter { it.length > 1 }.ifEmpty { words }.toSet()
}

private fun numbersIn(text: String) = Digits.findAll(text).joinToString(" ") { it.value }

/** The words of a text in plain Latin letters, spelt one way. */
private fun plainWords(text: String): List<String> =
    Normalizer.normalize(text, Normalizer.Form.NFKD).replace(OptionalMarks, "$1").lowercase()
        .replace(BetweenWords, " ").trim().map { Latin[it] ?: it.toString() }.joinToString("").split(' ')
        .map { word -> Spellings.fold(word) { spelt, (from, to) -> spelt.replace(from, to) } }
        .filter { it.isNotEmpty() }

private val Articles = setOf("the", "a", "an")

private val Latin: Map<Char, String> =
    (
        "а=a б=b в=v г=g д=d е=e ж=zh з=z и=i к=k л=l м=m н=n о=o п=p р=r с=s т=t у=u ф=f х=h ц=ts ч=ch ш=sh щ=sch " +
            "ъ= ы=i ь= э=e ю=iu я=ia і=i є=e ґ=g ў=u"
        ).split(' ').associate { it[0] to it.drop(2) }

/** A Russian name has several Latin spellings, such as Dostoevsky, Dostoyevsky and Dostoevskii. These make them one. */
private val Spellings = listOf(
    "[yj]" to "i", "kh" to "h", "shch" to "sch", "ph" to "f", "ck" to "k", "w" to "v", "x" to "ks", "ie" to "e",
    "(.)\\1+" to "$1"
).map { (from, to) -> from.toRegex() to to }

private const val LongestTitle = 500
private const val LongSubtitle = 6
private const val LongAfterArticle = 4

private fun rule(text: String) = Regex(text, RegexOption.IGNORE_CASE)

private const val NoLetterBefore = "(?<!\\p{L})"
private const val NoLetterAfter = "(?!\\p{L})"
private const val Volume = "(?:book|vol\\.?|volume|part|книга|том|часть)"

private val OptionalMarks = Regex("([\\p{IsLatin}\\p{IsGreek}\\p{IsCyrillic}\\p{IsArabic}\\p{IsHebrew}])\\p{Mn}+")
private val BetweenWords = Regex("[^\\p{L}\\p{M}\\p{N}]+")
private val Spaces = Regex("\\s+")
private val Digits = Regex("[0-9]+")
private val Brackets = Regex("[(\\[][^)\\]]*[)\\]]")
private val Subtitle = Regex("(.*\\S)(?:\\s*:|\\s+[-–—])\\s+(\\S.*)")
private val TwoNames = Regex("\\s*[;/]")
private val Authors = Regex("\\s*[;&/]\\s*|\\s+(?:and|и)\\s+")
private val Commas = Regex("\\s*,\\s*")
private val Article = rule("^an?\\s")

/** Another book than the one it is made from, or several books in one. */
private val OtherBook = rule(
    "$NoLetterBefore(?:graphic|comics?|manga|companion|guide|summary|workbook|cookbook|journal|collection|box set|" +
        "omnibus|stories|novels|young\\s+(?:readers?['’]?s?|adult)\\s+edition|графическ\\p{L}*|комикс\\p{L}*|" +
        "повести|рассказы|сборник|собрание)$NoLetterAfter|[0-9]\\s*[-–]\\s*[0-9]"
)

/** Words that say what kind of book it is, or praise it. */
private val Praise = rule(
    "$NoLetterBefore(?:novel|novella|thriller|memoir|sequel|best-?sell\\p{L}*|gripping|edition|unabridged|netflix|" +
        "short story|роман|повесть|издание)$NoLetterAfter"
)

/** "A Mystery" says what kind of book it is, and "The Mystery at Lilac Inn" is one of a series. */
private val Explains = rule(
    "^an?\\s(?:.*\\s)?mystery(?=$|[.,(])|^(?:how(?!\\s+to\\s)|why)\\s|^(?:the|an?)\\s+(?:\\p{L}+\\s+){0,3}" +
        "(?:tale|story|history|biography|introduction|science|art|making)\\s+(?:of|to|behind)\\s"
)
private val InSeries = rule("\\S\\s+$Volume\\s+\\S+$|^(?:\\p{L}\\S*\\s+){1,4}[0-9]{1,2}$")

/** "Volume 2", "Роман. Том 2": a part of the book, not its place in a series. */
private val PartOfIt = rule("^(?:(?:an?\\s+)?(?:novel|роман)[.,]?\\s+)?$Volume\\s+\\S")

/** In brackets "Book 2" is mostly a place in a series, and "Volume 2" is not. */
private val PartInside = rule("[(\\[]\\s*(?:vol\\.?|volume|part|том|часть)\\s+\\S")

/** "Book Four", "Book IV", "Книга вторая" */
private val NumberInWords = rule(
    "$NoLetterBefore$Volume\\s+(?:[ivx]+$NoLetterAfter|one|two|three|four|five|six|seven|eight|nine|ten|" +
        "перв|втор|трет|четв|пят|шест|седьм|восьм|девят|десят)"
)
private val Edition = rule(
    "[0-9]{4,}|[0-9]+(?:st|nd|rd|th|-?\\p{L}{1,2})\\s+(?:\\p{L}+\\s+)?(?:edition|ed\\b|anniversary|издани)"
)
