package org.bookduet.source.standardebooks

import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.bookduet.sources.Genre
import org.bookduet.sources.Opened
import org.bookduet.testing.FreeLibraryTest
import org.junit.Test

class StandardEbooksTest : FreeLibraryTest() {
    private var now = Instant.now()
    private val clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId) = this
        override fun instant() = now
    }
    override val library = library(http)
    override val words = "nemesis"

    override fun library(http: OkHttpClient) = StandardEbooks(http, clock)

    override fun answers() =
        server.answer("GET /standardebooks.org/feeds/atom/new-releases", recorded("new-releases.xml"))

    @Test
    fun `a new book has all that its page says`() {
        answers()
        val book = find("connington nemesis").single()
        assertThat(book.title).isEqualTo("Nemesis at Raynham Parva")
        assertThat(book.author).isEqualTo("J. J. Connington")
        assertThat(book.about).startsWith("A sudden spate of deaths")
        assertThat(book.genres).containsExactly("Fiction", "Mystery").inOrder()
        assertThat(book.files.single().format).isEqualTo("epub")
        assertThat(book.files.single().bytes).isEqualTo(577_040)
        assertThat(book.cover).endsWith("/nemesis-at-raynham-parva/downloads/cover-thumbnail.jpg")
    }

    @Test
    fun `the newest come first, in English, to read`() {
        answers()
        assertThat(find("").map { it.title })
            .containsExactly("Nemesis at Raynham Parva", "Confessions of Zeno").inOrder()
        assertThat(find("", limit = 1)).hasSize(1)
        assertThat(find("", "en", audio = false)).hasSize(2)
        assertThat(find("", "ru")).isEmpty()
        assertThat(find("", audio = true)).isEmpty()
    }

    @Test
    fun `of a genre there is what is new in it`() {
        answers()
        val found = runBlocking { library.ofGenre(Genre.Crime, "en", null, 30) }
        assertThat(found.map { it.title }).containsExactly("Nemesis at Raynham Parva")
        assertThat(runBlocking { library.ofGenre(Genre.Crime, "ru", null, 30) }).isEmpty()
    }

    @Test
    fun `the short list is asked for once an hour, not at every letter`() {
        answers()
        listOf("n", "ne", "nem").forEach { assertThat(find(it)).isNotEmpty() }
        assertThat(server.asked).hasSize(1)
        now += Duration.ofHours(2)
        find("nemesis")
        assertThat(server.asked).hasSize(2)
    }

    @Test
    fun `it opens as the file that every reader can show`() {
        answers()
        val opened = open(find("zeno").single()) as Opened.There
        assertThat("${opened.address}").isEqualTo(
            "https://standardebooks.org/ebooks/italo-svevo/confessions-of-zeno/beryl-de-zoete/downloads/" +
                "italo-svevo_confessions-of-zeno_beryl-de-zoete.epub?source=feed"
        )
    }

    @Test
    fun `a link without a host is one of the site, and one that is no address is left out`() {
        val feed = recorded("new-releases.xml").replace("href=\"https://standardebooks.org/", "href=\"/")
            .replaceFirst("href=\"/ebooks/", "href=\"http://[/")
        server.answer("GET /standardebooks.org/feeds/atom/new-releases", feed)
        assertThat(find("").map { it.title })
            .containsExactly("Nemesis at Raynham Parva", "Confessions of Zeno").inOrder()
    }
}
