package org.bookduet.source.wikisource

import com.google.common.truth.Truth.assertThat
import java.net.URLDecoder
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.bookduet.sources.Genre
import org.bookduet.sources.Opened
import org.bookduet.testing.FreeLibraryTest
import org.junit.Test

class WikisourceTest : FreeLibraryTest() {
    override val library = library(http)

    override fun library(http: OkHttpClient) = Wikisource(http)

    override fun answers() {
        listOf("ru", "en").forEach { language ->
            val site = "GET /$language.wikisource.org/w/api.php"
            server.answer("$site?action=query&format=json&formatversion=2&list=", recorded("find-$language.json"))
            server.answer("$site?action=query&format=json&formatversion=2&titles=", recorded("pages-$language.json"))
        }
    }

    private fun leadsTo(page: String) = server.answer(
        "GET /ru.wikisource.org/w/api.php?action=query&format=json&formatversion=2&list=",
        """{"query":{"search":[{"ns":0,"title":"$page"}]}}"""
    )

    private val asked get() = server.asked.map { URLDecoder.decode(it, "UTF-8") }

    @Test
    fun `a chapter that is found leads to its book, once`() {
        answers()
        val book = find("white fang").single()
        assertThat(book.title).isEqualTo("White Fang")
        assertThat(book.author).isEqualTo("Jack London")
        assertThat(book.year).isEqualTo(1906)
        assertThat(book.language).isEqualTo("en")
        assertThat(book.about)
            .isEqualTo("This novel was first serialized in The Outing Magazine in May through October of 1906.")
        assertThat(asked.first()).startsWith("GET /en.wikisource.org/")
        assertThat(asked.last().substringAfter("titles=").substringBefore("&")).isEqualTo("White Fang")
    }

    @Test
    fun `a Russian book is found on the Russian site, with the author as on a cover`() {
        answers()
        val found = find("белые ночи")
        assertThat(found.map { it.title to it.author })
            .containsExactly("Белые ночи" to "Фёдор Достоевский", "Белые ночи" to "Александр Куприн")
        assertThat(find("ночи достоевский", "ru").single().about)
            .isEqualTo("Сентиментальный роман. Из воспоминаний мечтателя")
        assertThat(asked.none { "/en.wikisource.org" in it }).isTrue()
    }

    @Test
    fun `a page without the usual header is known by its name`() {
        answers()
        val book = find("гвардия").single()
        assertThat(book.title).isEqualTo("Белая гвардия")
        assertThat(book.author).isEqualTo("Михаил Булгаков")
    }

    @Test
    fun `a title keeps to its first line, and a translator isn't the author`() {
        answers()
        leadsTo("Импровизатор (Андерсен; Ганзен)")
        val book = find("импровизатор").single()
        assertThat(book.title).isEqualTo("Импровизатор")
        assertThat(book.author).isEqualTo("Ганс Христиан Андерсен")
    }

    @Test
    fun `the novels that most pages lead to come first`() {
        answers()
        assertThat(find("", "ru")).isNotEmpty()
        assertThat(asked.first()).contains("srsearch=hastemplate:Отексте incategory:Романы")
        assertThat(asked.first()).contains("srsort=incoming_links_desc")
        assertThat(find("", "fr")).isEmpty()
        assertThat(find("", "ru", audio = true)).isEmpty()
    }

    @Test
    fun `books of a genre are in a category of the site, when it has one`() {
        answers()
        fun find(genre: Genre, language: String?) = runBlocking { library.ofGenre(genre, language, null, 30) }
        assertThat(find(Genre.ScienceFiction, "ru")).isNotEmpty()
        assertThat(asked.first()).contains("srsearch=hastemplate:Отексте incategory:\"Фантастика\"")
        assertThat(asked.first()).contains("srsort=incoming_links_desc")
        assertThat(find(Genre.Fantasy, "en")).isNotEmpty()
        assertThat(asked.any { "srsearch=hastemplate:header deepcat:\"Fantasy\"" in it }).isTrue()
        val before = asked.size
        assertThat(find(Genre.Business, "ru") + find(Genre.Fantasy, "fr")).isEmpty()
        assertThat(asked).hasSize(before)
    }

    @Test
    fun `it opens as the book that its export tool makes, and its picture is let in`() = runBlocking<Unit> {
        answers()
        leadsTo("Мёртвые души (Гоголь)")
        val book = find("мёртвые души").single()
        val opened = open(book) as Opened.There
        assertThat(opened.address.host).isEqualTo("ws-export.wmcloud.org")
        assertThat(opened.address.queryParameter("page")).isEqualTo("Мёртвые души (Гоголь)")
        assertThat(opened.address.queryParameter("lang")).isEqualTo("ru")
        assertThat(opened.address.queryParameter("format")).isEqualTo("epub-3")
        assertThat((library.cover(book.cover!!) as Opened.There).headers["User-Agent"]).startsWith("BookDuet")
        assertThat(library.cover("https://elsewhere.example/1.jpg")).isNull()
    }
}
