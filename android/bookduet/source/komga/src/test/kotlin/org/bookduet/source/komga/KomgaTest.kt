package org.bookduet.source.komga

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import okhttp3.Headers.Companion.headersOf
import org.bookduet.sources.Finish
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.testing.KindTest
import org.junit.Assert.assertThrows
import org.junit.Test

class KomgaTest : KindTest() {

    override val kind by lazy { KomgaKind(http, database.connections()) }
    private val guard = "0SMWSRTP7QMYT"

    private fun answers() {
        listOf(
            "v2/users/me" to "me",
            "v1/libraries" to "libraries",
            "v1/series" to "series",
            "v1/books" to "books",
            "v1/books/$guard/positions" to "positions"
        ).forEach { (path, name) -> server.answer("GET /books/api/$path", recorded("$name.json")) }
        server.answer("GET /books/api/v1/oauth2/providers", "[]")
        server.answer("GET /books/api/v1/books/$guard/progression", "", 204)
    }

    @Test
    fun `it signs in with a password or a key`() {
        answers()
        assertThat(connect().secrets).containsExactly("password", "secret")
        assertThat(connect(Way.ApiKey, key = "k").secrets).containsExactly("apiKey", "k")
        server.answerWith { MockResponse(401).takeIf { _ -> it.headers["X-API-Key"] == null } }
        assertThat(connect(Way.ApiKey).user).isEqualTo("reader@example.org")
        assertThrows(SourceProblem.WrongLogin::class.java) { connect() }
    }

    @Test
    fun `it is recognised without a login`() = runBlocking<Unit> {
        answers()
        assertThat(kind.isAt(address)).isTrue()
    }

    @Test
    fun `its books come with all that is known of them`() = runBlocking<Unit> {
        answers()
        val source = open()
        val (tiny, guard) = source.all()
        assertThat(
            tiny.files.single().let { Triple(it.format, it.bytes, it.pages) }
        ).isEqualTo(Triple("cbz", 4_815L, 5))
        assertThat(guard.title to guard.author).isEqualTo("Белая гвардия" to "Михаил Булгаков")
        assertThat(guard.year to guard.about).isEqualTo(1925 to "Киев, 1918.")
        assertThat(guard.series).isNull()
        assertThat(guard.cover).isEqualTo("$address/api/v1/books/${guard.key}/thumbnail")
        val opened = source.open(Copy(work = 1, source = "s", key = guard.key, format = "epub")) as Opened.There
        assertThat(opened.address.toString()).isEqualTo("$address/api/v1/books/${guard.key}/file")
    }

    @Test
    fun `a book of several is in its series`() {
        answers()
        server.answer(
            "GET /books/api/v1/series",
            recorded("series.json").replace(""""booksCount": 1""", """"booksCount": 2""")
        )
        val book = open().all().last()
        assertThat(book.series to book.seriesNumber).isEqualTo("Bulgakov" to 1.0)
    }

    @Test
    fun `very many books come page by page, and nothing is no problem`() {
        answers()
        server.answerWith { request ->
            if ("/api/v1/books?" !in request.target) return@answerWith null
            val page = request.url.queryParameter("page")!!.toInt()
            val size = request.url.queryParameter("size")!!.toInt()
            val books = (page * size until minOf(155_000, (page + 1) * size)).joinToString(",") {
                """{"id": "$it", "seriesId": "1", "name": "Книга $it", "url": "/$it.epub", "media": {}}"""
            }
            MockResponse(200, headersOf(), """{"content": [$books], "totalElements": 155000}""")
        }
        assertThat(open().all().distinctBy { it.key }).hasSize(155_000)
        server.answer("GET /books/api/v1/books?", """{"content": [], "totalElements": 0}""")
        assertThat(open().all()).isEmpty()
    }

    @Test
    fun `a place in a book with chapters goes both ways`() = runBlocking<Unit> {
        answers()
        val sync = open().sync!!
        assertThat(sync.places(guard)).isEmpty()
        server.answer("PUT /books/api/v1/books/$guard/progression", "", 204)
        sync.send(guard, Place(1, "id", PlaceKind.Text, 0.7, "epubcfi(/6/4)", seenAt = 1_798_146_300_000))
        val sent = server.sent.last()
        assertThat(sent).contains(""""modified":"2026-12-24T21:05:00Z","device":{"id":"id","name":"BookDuet"}""")
        assertThat(sent).contains(""""href":"titlepage.xhtml"""")
        assertThat(sent).contains(""""totalProgression":0.7""")
        server.answer("GET /books/api/v1/books/$guard/progression", sent)
        val place = sync.places(guard).single()
        assertThat(Triple(place.device, place.fraction, place.seenAt)).isEqualTo(Triple("id", 0.7, 1_798_146_300_000))
        server.answer("PUT /books/api/v1/books/$guard/progression", "", 409)
        sync.send(guard, Place(1, "id", PlaceKind.Text, 0.1, "epubcfi(/6/2)", seenAt = 1))
    }

    @Test
    fun `a place in a comic is its page`() = runBlocking<Unit> {
        answers()
        val book = """{"id": "c", "seriesId": "s", "name": "C", "url": "c.cbz", "media": {"pagesCount": 5}, """ +
            """"readProgress": {"page": 3, "readDate": "2026-12-24T21:05:00Z", "deviceName": "Tablet"}}"""
        server.answer("GET /books/api/v1/books/c", book)
        server.answer("GET /books/api/v1/books/c/positions", "", 404)
        server.answer(
            "GET /books/api/v1/books/c/progression",
            """{"modified": "2026-12-24T21:05:00Z", "device": {"id": "", "name": ""}, "locator": {}}"""
        )
        server.answer("PATCH /books/api/v1/books/c/read-progress", "", 204)
        val sync = open().sync!!
        val place = sync.places("c").single()
        assertThat(Triple(place.name, place.page, place.fraction)).isEqualTo(Triple("Tablet", 3, 0.6))
        sync.send("c", Place(1, "id", PlaceKind.Text, 1.0, "", page = 5, seenAt = 1))
        assertThat(server.sent.last()).isEqualTo("""{"page":5,"completed":true}""")
    }

    @Test
    fun `a finished book goes both ways`() = runBlocking<Unit> {
        answers()
        fun isRead(completed: Boolean) {
            server.answer(
                "GET /books/api/v1/books/c",
                """{"id": "c", "seriesId": "s", "name": "C", "url": "c.cbz", "media": {"pagesCount": 5}, """ +
                    """"readProgress": {"page": 5, "completed": $completed, "readDate": "2026-12-24T21:05:00Z"}}"""
            )
            server.answer("GET /books/api/v1/books/c/positions", "", 404)
        }
        isRead(completed = false)
        listOf("PATCH", "DELETE").forEach { server.answer("$it /books/api/v1/books/c/read-progress", "", 204) }
        val sync = open().sync!!
        assertThat(sync.finished("c")).isNull()
        sync.send("c", Finish(at = 7, saidAt = 9), null)
        assertThat(server.sent.last()).isEqualTo("""{"completed":true}""")
        fun forgotten() = server.asked.count { it == "DELETE /books/api/v1/books/c/read-progress" }
        val again = Place(1, "id", PlaceKind.Text, 0.4, "", page = 2, seenAt = 1)
        sync.send("c", Finish(at = null, saidAt = 9), again)
        assertThat(forgotten()).isEqualTo(0)
        isRead(completed = true)
        assertThat(sync.finished("c")).isEqualTo(Finish(1_798_146_300_000, 1_798_146_300_000))
        sync.send("c", Finish(at = null, saidAt = 9), again)
        assertThat(forgotten()).isEqualTo(1)
        assertThat(server.sent.last()).isEqualTo("""{"page":2,"completed":false}""")
    }
}
