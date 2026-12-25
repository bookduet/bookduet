package org.bookduet.source.gutenberg

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.sources.FreeLibrary
import org.bookduet.sources.Genre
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

/**
 * Project Gutenberg. Its pages are for people only. Programs are to use its catalogue file, and a mirror for the books
 * (gutenberg.org/policy/robot_access.html and /ebooks/offline_catalogs.html, read in December 2026). This mirror is
 * its own, and the only one on its list that has the EPUBs.
 */
@ContributesIntoSet(AppScope::class, binding = binding<SourceKind>())
@Inject
class Gutenberg(context: Context, http: OkHttpClient, clock: Clock, scope: CoroutineScope) :
    FreeLibrary("gutenberg", R.string.gutenberg, R.string.gutenberg_about, Shared.drawable.source_book, place = 1) {
    private val web = Web(http, "https://gutenberg.pglaf.org/cache/epub".toHttpUrl(), Asker)
    override val picturesAt = "gutenberg.pglaf.org"
    private val list = CatalogueFile(context.cacheDir.resolve(id), http, clock, scope)

    override suspend fun find(text: String, language: String?, audio: Boolean?, limit: Int): List<FoundBook> =
        if (audio == true) emptyList() else list.find(text, language, limit).map { it.asFound() }

    override suspend fun ofGenre(genre: Genre, language: String?, audio: Boolean?, limit: Int): List<FoundBook> =
        if (audio == true) emptyList() else list.find("", language, limit, genre).map { it.asFound() }

    private fun Listed.asFound() = FoundBook(
        number,
        title,
        author,
        listOf(FoundFile("epub")),
        language = language,
        genres = genres,
        cover = "${web.address("$number/pg$number.cover.medium.jpg")}"
    )

    override suspend fun details(book: FoundBook): FoundBook {
        val page = web.good(web.ask("GET", "${book.key}/pg${book.key}.rdf")).text
        val said = Xml.root(page, "RDF").one("ebook") ?: return book
        val epub = said.all("hasFormat").mapNotNull { it.one("file") }
            .find { it.attributes.item(0).nodeValue.endsWith(".epub3.images") }
        return book.copy(
            about = said.said("marc520"),
            files = book.files.map { it.copy(bytes = epub?.said("extent")?.toLongOrNull()) }
        )
    }

    override suspend fun open(copy: Copy) =
        Opened.There(web.address("${copy.key}/pg${copy.key}-images-3.epub"), AskerHeaders)
}
