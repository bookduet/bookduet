package org.bookduet.source.standardebooks

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.sources.Facts
import org.bookduet.sources.FreeLibrary
import org.bookduet.sources.Genre
import org.bookduet.sources.Names
import org.bookduet.sources.Opened
import org.bookduet.sources.R as Shared
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Web
import org.bookduet.sources.Xml
import org.bookduet.sources.all
import org.bookduet.sources.one
import org.bookduet.sources.said
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.hasWords
import org.w3c.dom.Element

/**
 * Standard Ebooks. The list of its fifteen newest books is open to all, and only that is asked for. The rest of its
 * lists, search included, are for those who support it (standardebooks.org/feeds, read in December 2026): they add
 * its catalogue as an OPDS address with their own login.
 */
@ContributesIntoSet(AppScope::class, binding = binding<SourceKind>())
@Inject
class StandardEbooks(http: OkHttpClient, private val clock: Clock) : FreeLibrary(
    "standardebooks",
    R.string.standard_ebooks,
    R.string.standard_ebooks_about,
    Shared.drawable.source_library,
    place = 4
) {
    private val web = Web(http, "https://standardebooks.org".toHttpUrl(), Asker)
    override val picturesAt = "standardebooks.org"
    private val one = Mutex()
    private var newest = emptyList<FoundBook>()
    private var askedAt = 0L

    override suspend fun find(text: String, language: String?, audio: Boolean?, limit: Int): List<FoundBook> {
        if (audio == true || language !in setOf(null, English)) return emptyList()
        return newest().filter { hasWords("${it.title} ${it.author}", text) }.take(limit)
    }

    override suspend fun ofGenre(genre: Genre, language: String?, audio: Boolean?, limit: Int): List<FoundBook> =
        find("", language, audio, limit).filter { book -> book.genres.any { Genre.of(it) == genre } }

    private suspend fun newest(): List<FoundBook> = one.withLock {
        if (clock.millis() - askedAt > Hour) {
            val feed = Xml.root(web.good(web.ask("GET", "feeds/atom/new-releases")).text, "feed")
            newest = feed.all("entry").mapNotNull { it.asFound() }
            askedAt = clock.millis()
        }
        newest
    }

    private fun Element.asFound(): FoundBook? {
        val id = said("id")?.substringAfter("/ebooks/", "")?.ifEmpty { null } ?: return null
        val epub = all("link").find { web.base.resolve(it.getAttribute("href")) == epub(id) } ?: return null
        val subjects = all("category").filter { it.getAttribute("scheme").endsWith("/vocab/subjects") }
        return FoundBook(
            id,
            Names.title(said("title") ?: return null),
            all("author").mapNotNull { it.said("name") }.joinToString(", ", transform = Names::person),
            listOf(FoundFile("epub", epub.getAttribute("length").toLongOrNull())),
            language = English,
            about = Facts.plain(said("content") ?: said("summary")),
            genres = subjects.map { it.getAttribute("term") },
            cover = one("thumbnail")?.getAttribute("url")
        )
    }

    /** The one it recommends. Another, "advanced", isn't for every reader. */
    private fun epub(id: String) = web.address("ebooks/$id/downloads/${id.replace('/', '_')}.epub", "source" to "feed")

    override suspend fun open(copy: Copy) = Opened.There(epub(copy.key), AskerHeaders)

    private companion object {
        const val English = "en"
        val Hour = Duration.ofHours(1).toMillis()
    }
}
