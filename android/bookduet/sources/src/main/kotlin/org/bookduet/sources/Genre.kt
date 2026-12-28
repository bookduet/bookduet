package org.bookduet.sources

import org.bookduet.store.BroadGenres
import org.bookduet.store.plainText

/**
 * What free libraries can be asked for beside words. Readers, sites and libraries each have names of their own for it,
 * in English and in Russian: here is how those begin, those a library is asked with first.
 */
enum class Genre(
    val english: List<String>,
    russian: List<String>,
    val title: String = english.first().replaceFirstChar(Char::uppercase)
) {
    // The first that fits wins, so the narrower ones come first: science fiction is no science.
    Historical(
        listOf("historical fiction", "historical novel", "historical romance"),
        listOf("исторический роман", "историческая проза", "исторические романы")
    ),
    ScienceFiction(
        listOf("science fiction", "sci fi", "cyberpunk", "space opera", "dystopia"),
        listOf("фантасти", "киберпанк", "антиутопи")
    ),
    Fantasy(listOf("fantasy", "fantastic fiction"), listOf("фэнтези", "фентези")),
    Horror(listOf("horror", "ghost stories"), listOf("ужас", "хоррор", "мистик")),
    Crime(
        listOf("crime", "detective", "mystery", "thriller", "suspense", "spy stories"),
        listOf("детектив", "триллер", "криминал")
    ),
    Romance(listOf("romance", "love stories"), listOf("любовн")),
    Children(
        listOf("children", "young adult", "juvenile", "fairy tales"),
        listOf("детск", "для детей", "сказк", "для подростков"),
        "Children's books"
    ),
    Poetry(listOf("poetry", "poems"), listOf("поэзи", "стих")),
    Plays(listOf("plays", "drama"), listOf("пьес", "драматурги")),
    Humour(listOf("humor", "humour", "satire", "comedy"), listOf("юмор", "сатир"), "Humour"),
    Adventure(listOf("adventure", "sea stories", "western stories"), listOf("приключен")),
    Biography(listOf("biography", "biographies", "autobiography", "memoir"), listOf("биограф", "мемуар")),
    Philosophy(listOf("philosophy"), listOf("философи")),
    Psychology(listOf("psychology", "psychiatry"), listOf("психологи")),
    Religion(listOf("religion", "religious", "spirituality", "theology"), listOf("религи", "православ")),
    Business(listOf("business", "economics"), listOf("бизнес", "экономик")),
    Science(listOf("science", "physics", "biology", "mathematics"), listOf("наука", "физик", "биологи", "математик")),
    History(listOf("history"), listOf("истори")),
    Travel(listOf("travel"), listOf("путешеств")),
    Cooking(listOf("cooking", "cookery", "cookbook", "recipes"), listOf("кулинар", "рецепт"), "Cookery"),
    Art(listOf("art", "arts", "music"), listOf("искусств", "музык")),
    Classics(listOf("classics", "classic"), listOf("классик", "классическ")),
    Essays(listOf("essay"), listOf("эссе"), "Essays"),
    ShortStories(listOf("short stories"), listOf("рассказ"));

    /** A short one is a word of its own: Arthur is no art. */
    private val names = (english + russian).map(::plainText).map { if (it.length <= Short) " $it " else " $it" }

    companion object {
        /** Null for what no free library would know, such as "New York Times bestseller". */
        fun of(name: String): Genre? {
            val plain = " ${plainText(name)} "
            return entries.find { genre -> genre.names.any { it in plain } }
        }
    }
}

/** The genre that [name], one of a reader, a site or a file, is or is a part of. Itself when it isn't known. */
fun broadGenre(name: String): String =
    BroadGenres.find { it.equals(name, ignoreCase = true) } ?: Genre.of(name)?.title ?: name

private const val Short = 3
