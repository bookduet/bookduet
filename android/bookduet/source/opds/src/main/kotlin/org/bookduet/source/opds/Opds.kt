package org.bookduet.source.opds

import java.net.URLEncoder
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.bookduet.sources.Catalogue
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web
import org.bookduet.sources.root
import org.bookduet.store.AudioFormats
import org.bookduet.store.Connected
import org.bookduet.store.Connections
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook

/**
 * A catalogue of books, with lists that lead to other lists. A small one is read whole; one that turns out to have more
 * than [Most] is only searched, and remembered as such.
 */
class Opds internal constructor(
    private val web: Web,
    private val connected: Connected,
    private val connections: Connections
) : Source,
    Catalogue {
    @Volatile private var large = connected.options == Large
    override val login get() = web.login
    override val catalogue get() = takeIf { large }

    override fun books(): Flow<List<FoundBook>> = flow {
        if (large) return@flow
        val all = all()
        if (all != null) return@flow emit(all)
        large = true
        connections.setOptions(connected.id, Large)
    }

    /** Everything it has, or null when that is too much. */
    private suspend fun all(): List<FoundBook>? {
        val books = LinkedHashMap<String, FoundBook>()
        val start = feed(web.base)
        val waiting = ArrayDeque(listOf(start.best()?.address ?: web.base))
        val seen = waiting.toMutableSet()
        repeat(MostPages) {
            val feed = feed(waiting.removeFirstOrNull() ?: return books.values.toList())
            feed.books.associateByTo(books) { it.key }
            if (books.size > Most || (feed.inAll ?: 0) > Most) return null
            waiting += (listOfNotNull(feed.next) + feed.lists.map { it.address }).filter(seen::add)
        }
        return null
    }

    override suspend fun find(text: String, language: String?, audio: Boolean?, limit: Int): List<FoundBook> {
        val start = feed(web.base)
        var next: HttpUrl? = if (text.isBlank()) start.newest() else start.search?.let { search(it, text) }
        val found = mutableListOf<FoundBook>()
        repeat(PagesToFind) {
            val feed = feed(next?.takeIf { found.size < limit } ?: return found.take(limit))
            // Some catalogues answer with a list of lists, each of one book.
            found += feed.books.ifEmpty { behind(feed.lists.take(limit)) }.filter { it.suits(language, audio) }
            next = feed.next
        }
        return found.take(limit)
    }

    private suspend fun behind(lists: List<Feed.Step>): List<FoundBook> = coroutineScope {
        lists.chunked(AtOnce).flatMap { some -> some.map { async { feed(it.address).books } }.awaitAll().flatten() }
    }

    override suspend fun open(copy: Copy): Opened =
        Opened.There(Key.address(copy.key, copy.format)?.toHttpUrlOrNull() ?: throw SourceProblem.NotFound())

    internal suspend fun feed(at: HttpUrl): Feed {
        val text = web.text(at) { header("Accept", Accepted) }
        return if (text.trimStart().startsWith("{")) Publications.feed(text, at) else Atom.feed(text, at)
    }

    /** The list that has everything in it. */
    private fun Feed.best() = if (isList) null else {
        Whole.firstNotNullOfOrNull { names -> lists.find { names.containsMatchIn(it.title) } }
            ?: lists.find { it.rel == Rel.Newest }
    }

    private suspend fun Feed.newest(): HttpUrl {
        if (isList) return web.base
        val step =
            lists.find { it.rel == Rel.Newest } ?: lists.find { New.containsMatchIn(it.title) } ?: lists.firstOrNull()
        return step?.address ?: throw SourceProblem.NotFound()
    }

    private suspend fun search(search: Search, text: String): HttpUrl? {
        val template = if (search.template) search.address else {
            val page = search.address.toHttpUrl()
            Atom.template(web.text(page), page)
        }
        return template?.let { fill(it, text) }?.toHttpUrlOrNull()
    }

    private fun FoundBook.suits(language: String?, audio: Boolean?) =
        (language == null || this.language == null || this.language == language) &&
            (audio == null || files.any { (it.format in AudioFormats) == audio })

    internal companion object {
        private const val Large = "large"

        /** Calibre, which has both, says more in the older format. */
        private const val Accepted = "application/atom+xml, application/opds+json;q=0.9, */*;q=0.5"
        private val Words = setOf("searchTerms", "query", "q")
        private const val Most = 5000
        private const val MostPages = 600
        private const val AtOnce = 6

        /** So few of a page may suit the reader that a search would never end. */
        private const val PagesToFind = 8
        private val New = Regex("(?i)new|recent|latest|нов|недавн|последн")

        /** What a list of all books is called, the best first. */
        private val Whole = listOf(
            Regex("(?i)\\ball books|все книги"),
            Regex("(?i)title|alphabet|названи|алфавит"),
            New
        )

        /** Puts [text] into "…{searchTerms}…", or into "…{?query,author}". What else may be asked is left out. */
        fun fill(template: String, text: String): String {
            val words = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
            return Regex("\\{([^}]*)}").replace(template) { place ->
                val name = place.groupValues[1]
                when {
                    name.startsWith(
                        "?"
                    ) || name.startsWith("&") -> "${name.first()}${name.drop(1).substringBefore(',')}=$words"
                    name.trimEnd('?') in Words -> words
                    name.startsWith("startPage") || name.startsWith("startIndex") -> "1"
                    else -> ""
                }
            }
        }
    }
}

/** Some name themselves by the address they were reached at, which at home is another one. */
private suspend fun Web.text(at: HttpUrl, build: Request.Builder.() -> Unit = {}): String {
    val answer = ask(at, build)
    return good(answer).text.replace("${answer.from.root()}", "${at.root()}")
}
