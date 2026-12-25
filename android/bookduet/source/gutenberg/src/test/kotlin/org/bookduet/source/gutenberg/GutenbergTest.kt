package org.bookduet.source.gutenberg

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPOutputStream
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import mockwebserver3.MockResponse
import okhttp3.OkHttpClient
import okio.Buffer
import org.bookduet.sources.Genre
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem
import org.bookduet.testing.FreeLibraryTest
import org.junit.Assert.assertThrows
import org.junit.Test

class GutenbergTest : FreeLibraryTest() {
    private val scope = CoroutineScope(SupervisorJob())
    private var now = Instant.now()
    private val clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId) = this
        override fun instant() = now
    }
    override val library = library(http)

    override fun library(http: OkHttpClient) =
        Gutenberg(ApplicationProvider.getApplicationContext<Context>(), http, clock, scope)

    override fun answers() = catalogue(recorded("catalogue.csv"))

    private fun catalogue(text: String) {
        val packed = Buffer()
        GZIPOutputStream(packed.outputStream()).use { it.write(text.toByteArray()) }
        server.answerWith { request ->
            MockResponse.Builder().body(packed.clone()).build().takeIf { request.target == Catalogue }
        }
    }

    @Test
    fun `a book is found by words of its title and its author`() {
        answers()
        val book = find("fang london").single()
        assertThat(book.key).isEqualTo("910")
        assertThat(book.title).isEqualTo("White Fang")
        assertThat(book.author).isEqualTo("Jack London")
        assertThat(book.language).isEqualTo("en")
        assertThat(book.genres).containsExactly("Adventure", "Novels", "American Literature").inOrder()
        assertThat(book.files.map { it.format }).containsExactly("epub")
        assertThat(book.cover).endsWith("/cache/epub/910/pg910.cover.medium.jpg")
        assertThat(find("no such book")).isEmpty()
    }

    @Test
    fun `an edition more of the same book isn't another book, and a translator isn't its author`() {
        answers()
        assertThat(find("moby dick").map { it.title }).containsExactly("Moby-Dick")
        assertThat(find("war and peace").single().author).isEqualTo("Leo Tolstoy")
    }

    @Test
    fun `the best known come first, and it has nothing to listen to`() {
        answers()
        assertThat(find("", limit = 3).map { it.key }).containsExactly("15", "796", "1342").inOrder()
        assertThat(find("", "fr").map { it.key }).containsExactly("796", "797").inOrder()
        assertThat(find("white fang", audio = true)).isEmpty()
    }

    @Test
    fun `books of a genre are those it puts there, whatever their titles say, the best known first`() {
        answers()
        fun titles(genre: Genre, language: String? = null, audio: Boolean? = null) =
            runBlocking { library.ofGenre(genre, language, audio, 30) }.map { it.title }
        assertThat(titles(Genre.Fantasy)).containsExactly("Alice's Adventures in Wonderland")
        assertThat(titles(Genre.Adventure)).containsExactly("Moby-Dick", "White Fang").inOrder()
        assertThat(titles(Genre.Classics, "en").first()).isEqualTo("Moby-Dick")
        assertThat(titles(Genre.Poetry, "ru")).contains("Духовные оды")
        assertThat(titles(Genre.Fantasy, audio = true)).isEmpty()
    }

    @Test
    fun `a Russian book has its author in Russian`() {
        answers()
        val book = find("пушкин табак", "ru").single()
        assertThat(book.title).isEqualTo("Красавице, которая нюхала табак")
        assertThat(book.author).isEqualTo("Александр Пушкин")
        assertThat(find("pushkin")).hasSize(1)
    }

    @Test
    fun `the catalogue is fetched once a week, and only when there is a new one`() {
        answers()
        find("white fang")
        find("moby dick")
        assertThat(server.asked).hasSize(1)
        now += Duration.ofDays(8)
        var since: String? = null
        server.answerWith { request ->
            since = request.headers["If-Modified-Since"]
            MockResponse(code = 304)
        }
        assertThat(find("white fang")).hasSize(1)
        arrived()
        assertThat(since).endsWith("GMT")
        find("white fang")
        assertThat(server.asked).hasSize(2)
        now += Duration.ofDays(8)
        catalogue(recorded("catalogue.csv").replace("White Fang", "Black Fang"))
        // Meanwhile the old one is good enough.
        assertThat(find("white fang")).hasSize(1)
        arrived()
        assertThat(find("black fang")).hasSize(1)
        now += Duration.ofDays(8)
        server.server.close()
        find("black fang")
        arrived()
        assertThat(find("black fang")).hasSize(1)
    }

    @Test
    fun `its page says what a book is about and how large it is`() {
        answers()
        server.answer("GET /gutenberg.pglaf.org/cache/epub/910/pg910.rdf", recorded("910.rdf"))
        val book = runBlocking { library.details(find("white fang").single()) }
        assertThat(book.about).startsWith("\"White Fang\" by Jack London is a novel")
        assertThat(book.files.single().bytes).isEqualTo(425_399)
        assertThrows(SourceProblem.NotFound::class.java) {
            runBlocking { library.details(book.copy(key = "11")) }
        }
    }

    @Test
    fun `it opens with its pictures`() {
        answers()
        val opened = open(find("white fang").single()) as Opened.There
        assertThat("${opened.address}")
            .isEqualTo("https://gutenberg.pglaf.org/cache/epub/910/pg910-images-3.epub")
        assertThat(opened.headers["User-Agent"]).startsWith("BookDuet")
    }

    @Test
    fun `the list goes on coming when the search is left`() = runBlocking<Unit> {
        answers()
        val left = launch(Dispatchers.IO) { library.find("white") }
        while (server.asked.isEmpty()) delay(1)
        left.cancelAndJoin()
        find("white fang")
        assertThat(server.asked).hasSize(1)
    }

    @Test
    fun `a list that can't be read isn't fetched again for each search, and the old one stays`() {
        answers()
        find("white fang")
        now += Duration.ofDays(8)
        fun searches() = repeat(5) {
            assertThat(find("white fang")).hasSize(1)
            arrived()
        }
        server.answerWith { MockResponse(body = "not packed") }
        searches()
        assertThat(server.asked).hasSize(2)
        now += Duration.ofHours(2)
        // All its columns have other names: no book is a text.
        catalogue(recorded("catalogue.csv").replaceFirst("Type", "Kind"))
        searches()
        assertThat(server.asked).hasSize(3)
        now += Duration.ofHours(2)
        catalogue(recorded("catalogue.csv").replace("White Fang", "Black Fang"))
        find("white fang")
        arrived()
        assertThat(find("black fang")).hasSize(1)
        assertThat(server.asked).hasSize(4)
    }

    @Test
    fun `a first list without books is another site's`() {
        catalogue(recorded("catalogue.csv").replaceFirst("Type", "Kind"))
        assertThrows(SourceProblem.OtherServer::class.java) { find("white fang") }
    }

    @Test
    fun `the title that is just the words comes first, whatever is before it`() {
        val others = (1..200).joinToString("") { "$it,Text,2000-01-01,The Emma of $it,en,Someone $it,,,\n" }
        val same = "900,Text,2000-01-01,Emma,en,\"Austen, Jane\",,,\n901,Text,2000-01-01,EMMA!,en,Another,,,\n"
        catalogue(recorded("catalogue.csv").lines().first() + "\n" + others + same)
        assertThat(find("emma", limit = 4).map { it.key }).containsExactly("900", "901", "1", "2").inOrder()
    }

    /** The list is a pipe that never ends here, so only a search that is stopped comes to an end. */
    @Test
    fun `a search that is left stops reading the list`() = runBlocking<Unit> {
        val folder = ApplicationProvider.getApplicationContext<Context>().cacheDir.resolve(library.id)
        val books = folder.apply { mkdirs() }.resolve("books")
        assertThat(ProcessBuilder("mkfifo", books.path).start().waitFor()).isEqualTo(0)
        val reading = CompletableDeferred<Unit>()
        val writing = AtomicBoolean(true)
        val writer = scope.launch(Dispatchers.IO) {
            try {
                books.writer().use { to ->
                    repeat(Plenty) { to.appendLine("1\ten\twords\tWords\t\t") }
                    reading.complete(Unit)
                    while (writing.get()) to.appendLine("1\ten\twords\tWords\t\t")
                }
            } catch (_: IOException) {
                // Nobody reads it any more.
            }
        }
        val search = scope.launch { library.find("none of them") }
        try {
            reading.await()
            search.cancel()
            assertThat(withTimeoutOrNull(10.seconds) { search.join() }).isNotNull()
        } finally {
            writing.set(false)
            writer.join()
        }
    }

    private fun arrived() = runBlocking { scope.coroutineContext.job.children.forEach { it.join() } }

    private companion object {
        /** More than a pipe holds. */
        const val Plenty = 10_000
        const val Catalogue = "/www.gutenberg.org/cache/epub/feeds/pg_catalog.csv.gz"
    }
}
