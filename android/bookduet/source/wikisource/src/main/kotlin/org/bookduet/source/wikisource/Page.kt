package org.bookduet.source.wikisource

import kotlinx.serialization.Serializable
import org.bookduet.sources.Facts
import org.bookduet.sources.Names
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile

/** A Wikisource, and what its pages call things in the header that says what they are. */
internal enum class Site(
    val language: String,
    val header: String,
    val novels: String,
    val title: String,
    val author: String,
    val about: String,
    vararg val years: String
) {
    Russian(
        "ru",
        "Отексте",
        "hastemplate:Отексте incategory:Романы",
        "НАЗВАНИЕ",
        "АВТОР",
        "ПОДЗАГОЛОВОК",
        "ДАТАПУБЛИКАЦИИ",
        "ДАТАСОЗДАНИЯ"
    ),
    English("en", "header", "hastemplate:header incategory:Novels", "title", "author", "notes", "year")
}

@Serializable
internal class Page(
    val title: String,
    private val revisions: List<Revision> = emptyList(),
    private val thumbnail: Thumbnail? = null
) {
    /** Null for a page that is no book, such as a list of those with the same title. */
    fun asFound(site: Site): FoundBook? {
        val text = revisions.firstOrNull()?.slots?.main?.content ?: return null
        val said = headerOf(text, site.header)
        val byName = Named.matchEntire(title)
        val (name, author) = when {
            said != null -> plain(said[site.title]).ifEmpty { title } to authorOf(said[site.author].orEmpty())
            // A book with a page made by hand is still called "Title (Author)".
            byName != null -> byName.groupValues[1] to Names.inRussian(byName.groupValues[2])
            else -> return null
        }
        return FoundBook(
            "${site.language}:$title",
            Names.title(name),
            author,
            listOf(FoundFile("epub")),
            language = site.language,
            about = plain(said?.get(site.about)).ifEmpty { null },
            year = site.years.firstNotNullOfOrNull { Facts.year(plain(said?.get(it))) },
            cover = thumbnail?.source
        )
    }

    /** The page an author's name leads to has the whole of it. */
    private fun authorOf(said: String): String {
        val links = Link.findAll(said).map { it.groupValues[1].substringAfter(':') }.toList()
        val names = links.ifEmpty { plain(said).split(", ", " и ", " and ") }
        return names.joinToString(", ", transform = Names::person)
    }

    @Serializable
    class Thumbnail(val source: String)

    @Serializable
    class Revision(val slots: Slots)

    @Serializable
    class Slots(val main: Content)

    @Serializable
    class Content(val content: String)
}

private val Named = Regex("(.+) \\((\\p{IsCyrillic}+)\\)")

private val Link = Regex("\\[\\[([^\\[\\]|]*)(?:\\|([^\\[\\]]*))?]]")

/** The fields of the template [name] in the wiki text [page]: "{{header | title = White Fang | author = … }}". */
internal fun headerOf(page: String, name: String): Map<String, String>? {
    val start = Regex("\\{\\{\\s*$name\\s*(?=\\|)").find(page)?.range?.last?.plus(1) ?: return null
    val fields = mutableListOf(StringBuilder())
    var inside = 0
    var at = start
    while (at < page.length) {
        val two = page.substring(at, minOf(at + 2, page.length))
        when {
            two == "}}" && inside == 0 -> break
            two == "{{" || two == "[[" -> inside++
            two == "}}" || two == "]]" -> inside--
        }
        val step = if (two in Brackets) 2 else 1
        if (page[at] == '|' && inside == 0) fields += StringBuilder() else fields.last().append(page, at, at + step)
        at += step
    }
    return fields.filter { '=' in it }.associate { "$it".substringBefore('=').trim() to "$it".substringAfter('=') }
}

private val Brackets = setOf("{{", "}}", "[[", "]]")

/** Wiki text as it is read: without notes, templates and marks, and of a link only its words. */
internal fun plain(wiki: String?): String {
    val text = wiki.orEmpty().replace(Regex("(?s)<!--.*?-->|<ref[^>]*/>|<ref.*?</ref>"), "")
        .replace(Link) { it.groupValues[2].ifEmpty { it.groupValues[1] } }.replace("''", "")
    return Facts.plain(
        generateSequence(text) { it.replace(InnerTemplate, "") }.zipWithNext()
            .first { (before, after) -> before == after }.first
    ).orEmpty()
}

private val InnerTemplate = Regex("\\{\\{[^{}]*\\}\\}")
