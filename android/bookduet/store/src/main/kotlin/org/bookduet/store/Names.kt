@file:Suppress("TooManyFunctions") // One for each rule.

package org.bookduet.store

import java.text.Normalizer

// How two ways of writing a title or a name are told to be the same, in Latin and Cyrillic letters alike. Our server
// has the same rules in works/names.ts, and docs/bookduet/rules/names.json has what both must answer. A change needs a
// migration that empties `works.called`, which is then filled anew.

/** The name without what a shop adds to it: "The Academy" for "The Academy (The Survivors Book Ten)". For searching. */
fun bareTitle(title: String): String = Title.of(title, ::mayDescribe).bare

/**
 * The title without what a shop adds to it, as long as nobody could take it for another book then. A number is no
 * doubt when it comes with the name of the [series].
 */
fun plainTitle(title: String, series: String? = null): String {
    val name = series?.let { title.withoutPlaceIn(it) } ?: title
    val bare = bareTitle(name)
    return if (areOneTitle(Title.of(name), Title.of(bare))) bare else name
}

/** "Time of Silence" for "Time of Silence: Hunter 2" and "The Hunter". */
private fun String.withoutPlaceIn(series: String): String {
    val name = Regex.escape(series.replace(AroundSeries, "").ifEmpty { return this })
    val place = "(?:the\\s+)?$name,?\\s+(?:$Volume\\s+)?(?:$Number)"
    return replace(rule("(?<=\\S)(?:\\s*:|\\s+[-–—])\\s+$place(?=$|\\s+[-–—(])"), "")
}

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

/** The work that is the book of this title and author, however either is written. The very same goes first. */
fun List<Work>.named(title: String, author: String): Work? {
    val same = samenessOf(title, author)
    val called = calledOf(title)
    return find { same != null && it.same == same } ?: find {
        (it.called ?: calledOf(it.title)) == called && isSameBook(it.title, it.author, title, author)
    }
}

/** Whether two names are surely those of one person. "Bulgakov" may be any of them. */
fun isSameAuthor(one: String, other: String): Boolean {
    val (few, many) = listOf(nameWords(one), nameWords(other)).sortedBy { it.size }
    return few.isNotEmpty() && many.containsAll(few) && (few.size > 1 || many.size == 1)
}

private fun areOneTitle(one: Title, other: Title): Boolean {
    val called = titleKey(one.bare)
    return when {
        one.other != other.other || differInVolume(one, other) -> false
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
    val (nameA, addedA) = numbersOfName(one.bare) to numbersIn(one.added)
    val (nameB, addedB) = numbersOfName(other.bare) to numbersIn(other.added)
    return if (bothSay(nameA, nameB) || bothSay(addedA, addedB)) {
        differ(nameA, nameB) || differ(addedA, addedB)
    } else {
        differ(nameA.ifEmpty { addedA }, nameB.ifEmpty { addedB })
    }
}

/** A title as the book is called, and what a shop or a file adds to it: [behind] it, and [inside] brackets. */
private class Title(val whole: String, val bare: String, val behind: String, val inside: String) {
    val key = titleKey(whole)

    /** Beside the title, the year or the count of an edition, whom it is for and how it sells don't tell the volume. */
    val added = "$behind $inside".ofVolume()

    val isNumbered get() = !behind.contains(InPlace) && numbersIn(behind.ofVolume()) != ""

    /** What its brackets say that it is, instead of the book itself. Empty for the book itself. */
    val other: Set<Regex> = Brackets.findAll(whole).map { it.value.drop(1).dropLast(1).trim() }
        .filterNot { it.contains(PlaceInSeries) }.map { it.replace(OfPublisher, "") }
        .flatMap { said -> (OtherBooks + Several + AllOfIt + PartInside).filter { it.containsMatchIn(said) } }.toSet()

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
    listOf(InPlace, Praise, Explains, InSeries).any { it.containsMatchIn(subtitle) }

/** Long enough to be no name, most of the time. Not after a series: "Narnia: The Lion, the Witch and the Wardrobe". */
private fun mayDescribe(subtitle: String): Boolean {
    val words = subtitle.split(Spaces).size
    val isLong = words >= LongSubtitle && subtitle.none { it in '0'..'9' } ||
        words >= LongAfterArticle && Article.containsMatchIn(subtitle)
    return describes(subtitle) || isLong && !isOfOther(subtitle)
}

private fun isOfOther(subtitle: String): Boolean {
    val withoutAges = subtitle.replace(Ages, " ")
    return (OtherBooks + Several).any { it.containsMatchIn(withoutAges) } ||
        PartOfIt.containsMatchIn(subtitle) && !InPlace.containsMatchIn(subtitle)
}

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

/** The numbers in a text, one after the other: "2" for "Book 2", "Book II" and "Книга вторая". */
private fun numbersIn(text: String) = Numbered.findAll(text)
    .joinToString(" ") { found -> "${valueOf(found.groupValues[1].ifEmpty { found.value })}" }

/** Also "Rocky II". Behind a title it may say anything: "A Novel of World War II". */
private fun numbersOfName(name: String) = numbersIn(name.replace(Roman) { "${valueOf(it.value)}" })

private fun valueOf(number: String): Long {
    val small = number.lowercase()
    val word = maxOf(English.indexOf(small), Russian.indexOf(small))
    return small.toLongOrNull() ?: if (word >= 0) word + 1L else romanOf(small)
}

private fun romanOf(number: String): Long {
    val worth = number.map { RomanLetters[it] ?: 0 }
    return worth.zip(worth.drop(1) + 0).sumOf { (each, next) -> if (each < next) -each else each }
}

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
private val Brackets = Regex("[(\\[][^)\\]]*[)\\]]")
private val Subtitle = Regex("(.*\\S)(?:\\s*:(?![0-9])\\s*|\\s+[-–—]\\s+)(\\S.*)")
private val TwoNames = Regex("\\s*[;/]")
private val Authors = Regex("\\s*[;&/]\\s*|\\s+(?:and|и)\\s+")
private val Commas = Regex("\\s*,\\s*")
private val Article = rule("^an?\\s")

/** Another book than the one it is made from, or several books in one. Of two such books, each is another one again. */
private val OtherBooks = listOf(
    "graphic|comics?|manga|графическ\\p{L}*|комикс\\p{L}*",
    "companion|guide|summary|workbook|cookbook|journal",
    "collection|box(?:ed)?\\s+set|omnibus|stories|novels|повести|рассказы|сборник|собрание",
    "young\\s+(?:readers?['’]?s?|adult)\\s+edition"
).map { rule("$NoLetterBefore(?:$it)$NoLetterAfter") }
private val Several = Regex("[0-9]\\s*[-–]\\s*[0-9]")

/** "Ages 9-12" are no books. */
private val Ages = rule("${NoLetterBefore}age[sd]?\\s+[0-9]+(?:\\s*[-–]\\s*[0-9]+|\\+)?")

/** Words that say what kind of book it is, or praise it. */
private val Praise = rule(
    "$NoLetterBefore(?:novel|novella|thriller|memoir|sequel|best-?sell\\p{L}*|gripping|edition|" +
        "unabridged|short story|роман|повесть|издание|netflix|apple\\s+tv|motion\\s+picture|now\\s+an?|" +
        "award-winning|winner\\s+of|action-packed|" +
        "laugh-out-loud|hilarious|perfect\\s+for|" +
        "from\\s+the\\s+(?:\\S+\\s+){0,6}(?:authors?|creators?|writers?)\\s+of)$NoLetterAfter"
)

/** "A Mystery" says what kind of book it is, and "The Mystery at Lilac Inn" is one of a series. */
private val Explains = rule(
    "^an?\\s(?:.*\\s)?mystery(?=$|[.,(])|^(?:how(?!\\s+to\\s)|why)\\s|^(?:the|an?)\\s+(?:\\p{L}+\\s+){0,3}" +
        "(?:tale|story|history|biography|introduction|science|art|making)\\s+(?:of|to|behind)\\s"
)
private val InSeries = rule("\\S\\s+$Volume\\s+\\S+$|^(?:\\p{L}\\S*\\s+){1,4}[0-9]{1,2}$")

/** "Volume 2", "Роман. Том 2": a part of the book, not its place in a series. */
private val PartOfIt = rule("^(?:(?:an?\\s+)?(?:novel|роман)[.,]?\\s+)?$Volume\\s+\\S")

private val English = (
    "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen " +
        "eighteen nineteen twenty"
    ).split(' ')
private val Russian = (
    "перв втор трет четв пят шест седьм восьм девят десят одиннадцат двенадцат тринадцат четырнадцат пятнадцат " +
        "шестнадцат семнадцат восемнадцат девятнадцат двадцат"
    ).split(' ')

/** "2", "II", "two" and "вторая". */
private val Number = "[0-9]+|[ivx]+$NoLetterAfter|(?:${English.joinToString("|")})$NoLetterAfter|" +
    "(?:${Russian.joinToString("|")})(?!надцат)"

/** "Book 1 of Silo", "First in a space opera trilogy". "Book 1 of 4" is a part. */
private val InPlace = rule(
    "^(?:book|книга)\\s+(?:$Number)\\s+(?:of|in|из)\\s+(?!$Number)|" +
        "^(?:the\\s+)?(?:first|second|third|fourth|fifth)\\s(?:.*\\s)?(?:in|of)\\s.*" +
        "$NoLetterBefore(?:series|trilogy|saga)$NoLetterAfter"
)

private val AroundSeries = rule("^the\\s+|\\s+(?:series|saga|trilogy)$")

private fun String.ofVolume() = replace(Ages, " ").replace(Edition, " ")

/** "Book Four", "Book IV", "Книга вторая" */
private val Numbered = rule("$NoLetterBefore$Volume\\s+($Number)|[0-9]+")

private val RomanLetters = mapOf('i' to 1L, 'v' to 5L, 'x' to 10L)

/** One letter alone may be anything, as in "Malcolm X". */
private val Roman = Regex("(?<![\\p{L}\\p{N}])[IVX]{2,}(?![\\p{L}\\p{N}])")

/** In brackets "Book 2" is mostly a place in a series, and "Volume 2" is not. */
private val PartInside = rule("^(?:vol\\.?|volume|part|том|часть)\\s+(?:$Number|[a-z]$NoLetterAfter)")

/** "(Trilogy)" is all of it, and "(Wool Trilogy)" says where this one belongs. The same goes for a collection. */
private val AllOfIt = rule("^(?:(?:the|complete|whole|entire|full)\\s+)*(?:trilogy|series|трилогия)$")
private val OfPublisher = rule(
    "(?<!(?:^|\\s)(?:the|an?|complete|full|entire|whole|short|story|stories|books?|novels?|poetry|essays?|comics?|" +
        "graphic|[0-9]{1,3}))\\s+collection$"
)

/** "(Hitchhiker's Guide to the Galaxy, #1)" */
private val PlaceInSeries = Regex("#\\s*[0-9]")
private val Edition = rule(
    "[0-9]{4,}|[0-9]+(?:st|nd|rd|th|-?\\p{L}{1,2})\\s+(?:\\p{L}+\\s+)?(?:edition|ed\\b|anniversary|издани)|" +
        "\\bseasons?\\s+[0-9]+|" +
        "(?:#|\\bno\\.?|\\bnumber)\\s*[0-9]+\\s+(?=(?:\\S+\\s+){0,5}best-?sell)"
)
