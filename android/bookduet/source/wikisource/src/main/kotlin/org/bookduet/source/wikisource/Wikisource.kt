package org.bookduet.source.wikisource

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.sources.FreeLibrary
import org.bookduet.sources.Genre
import org.bookduet.sources.Opened
import org.bookduet.sources.R as Shared
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Web
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.bookduet.store.hasWords

/**
 * Wikisource, the Russian one and the English one: each writes what a page is in words of its own. The API is for
 * programs that say who they are and ask one thing after another (foundation.wikimedia.org/wiki/Policy:Wikimedia_
 * Foundation_User-Agent_Policy and mediawiki.org/wiki/API:Etiquette, read in December 2026). The books are made by
 * its export tool, one when a reader asks for one. It wants no crawlers, and must not be used to fetch many.
 */
@ContributesIntoSet(AppScope::class, binding = binding<SourceKind>())
@Inject
class Wikisource(private val http: OkHttpClient) : FreeLibrary(
    "wikisource",
    R.string.wikisource,
    R.string.wikisource_about,
    Shared.drawable.source_globe,
    place = 3
) {
    override suspend fun find(text: String, language: String?, audio: Boolean?, limit: Int): List<FoundBook> {
        val site = Site.entries.find { it.language == (language ?: guess(text)) }
        if (audio == true || site == null) return emptyList()
        val found = if (text.isEmpty()) site.best(site.novels) else site.books(text)
        return found.filter { hasWords("${it.title} ${it.author}", text) }.take(limit)
    }

    override suspend fun ofGenre(genre: Genre, language: String?, audio: Boolean?, limit: Int): List<FoundBook> {
        val site = Site.entries.find { it.language == (language ?: guess("")) }
        val category = site?.categories?.get(genre)
        return if (audio == true || category == null) emptyList() else site.best(category).take(limit)
    }

    /** Those that most pages lead to come first. */
    private suspend fun Site.best(category: String) = books("hastemplate:$header $category", "incoming_links_desc")

    private suspend fun Site.books(search: String, order: String? = null): List<FoundBook> {
        val web = Web(http, "https://$language.wikisource.org/w".toHttpUrl(), Asker)
        // A chapter is found more often than the page of its book, and is a page below it.
        val titles = web.search(search, order).map { it.substringBefore('/') }.distinct().take(AtOnce)
        if (titles.isEmpty()) return emptyList()
        val pages = web.pages(titles).associateBy { it.title }
        return titles.mapNotNull { pages[it]?.asFound(this) }
    }

    private fun guess(text: String) = if (text.isEmpty() || Cyrillic.containsMatchIn(text)) "ru" else "en"

    @Suppress("SpreadOperator") // A few words.
    private suspend fun Web.search(text: String, order: String?): List<String> = get<Answer>(
        "api.php",
        *Usual,
        "list" to "search",
        "srnamespace" to 0,
        "srlimit" to AtOnce,
        "srprop" to "",
        "srsearch" to text,
        "srsort" to order
    ).query?.search.orEmpty().map { it.title }

    /** The beginning of each page, where it says what it is, and its picture if that is free. */
    @Suppress("SpreadOperator") // A few words.
    private suspend fun Web.pages(titles: List<String>): List<Page> = get<Answer>(
        "api.php",
        *Usual,
        "titles" to titles.joinToString("|"),
        "prop" to "revisions|pageimages",
        "rvprop" to "content",
        "rvslots" to "main",
        "rvsection" to 0,
        "piprop" to "thumbnail",
        "pithumbsize" to CoverWidth,
        "pilicense" to "free",
        "pilimit" to AtOnce
    ).query?.pages.orEmpty()

    /** Wikimedia's pictures want to know who asks, too. */
    override suspend fun cover(address: String): Opened? =
        address.toHttpUrl().takeIf { it.host.endsWith(".wikimedia.org") }?.let { Opened.There(it, AskerHeaders) }

    override suspend fun open(copy: Copy): Opened {
        val (language, page) = copy.key.split(':', limit = 2)
        val address = "https://ws-export.wmcloud.org/".toHttpUrl().newBuilder().addQueryParameter("format", "epub-3")
            .addQueryParameter("lang", language).addQueryParameter("page", page).build()
        return Opened.There(address, AskerHeaders)
    }

    @Serializable
    private class Answer(val query: Query? = null)

    @Serializable
    private class Query(val search: List<Title> = emptyList(), val pages: List<Page> = emptyList())

    @Serializable
    private class Title(val title: String)

    private companion object {
        val Usual = arrayOf<Pair<String, Any?>>("action" to "query", "format" to "json", "formatversion" to 2)
        val Cyrillic = Regex("\\p{IsCyrillic}")

        /** The most the site takes in one question. */
        const val AtOnce = 50
        const val CoverWidth = 500
    }
}
