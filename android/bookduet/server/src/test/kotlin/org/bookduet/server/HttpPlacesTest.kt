package org.bookduet.server

import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.bookduet.sources.Finish
import org.bookduet.sources.Signing
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Work
import org.junit.After
import org.junit.Test

class HttpPlacesTest {

    private val server = MockWebServer().apply { start() }
    private var ours = true
    private val http = OkHttpClient.Builder().addInterceptor(Signing()).build()
    private val places = ThisServer(server) { ours }.let {
        HttpPlaces(it, http, Clock.fixed(Instant.ofEpochMilli(1000), ZoneOffset.UTC))
    }
    private val guard = Work(7, "Белая гвардия", "Михаил Булгаков", addedAt = 1, language = "ru")

    @After
    fun close() = server.close()

    private fun sample(name: String) = javaClass.getResource("/$name.json")!!.readText()

    @Test
    fun `a book is found by its name, and the server says where each device is in it`() = runTest {
        server.enqueue(MockResponse(body = sample("places")))
        val found = places.find(guard)!!
        assertThat(found.source).isEqualTo("1")
        val there = found.sync.places(found.key)
        assertThat(there.map { Triple(it.name, it.kind, it.page) }).containsExactly(
            Triple("Tablet", PlaceKind.Text, 41),
            Triple("Tablet", PlaceKind.Audio, 44),
            Triple("Web reader", PlaceKind.Text, 12)
        )
        val asked = server.takeRequest()
        assertThat("${asked.method} ${asked.url.encodedPath}").isEqualTo("POST /api/v1/bookduet/places")
        assertThat(asked.headers["Authorization"]).isEqualTo("Bearer x")
        assertThat(asked.told()).isEqualTo(PlacesAsked(guard.bookName(), now = 1000))
    }

    @Test
    fun `both places of this phone go there together`() = runTest {
        server.enqueue(MockResponse(body = sample("places")))
        val found = places.find(guard)!!
        val text = Place(7, "phone-1", PlaceKind.Text, 0.02, "", page = 7, deviceName = "Phone", seenAt = 5)
        found.sync.send(found.key, listOf(text, text.copy(kind = PlaceKind.Audio, fraction = 0.1, at = "900")))
        val told = server.takeRequest().told()
        assertThat(told.book).isEqualTo(guard.bookName())
        assertThat(told.places).containsExactly(
            DevicePlace("phone-1", "Phone", "text", 0.02, null, 7, null, 5),
            DevicePlace("phone-1", "Phone", "audio", 0.1, "900", 7, null, 5)
        )
    }

    @Test
    fun `a book with more authors than the server takes goes by the first of them`() = runTest {
        server.enqueue(MockResponse(body = sample("places")))
        val authors = List(70) { "Somebody Number $it" }.joinToString()
        val found = places.find(guard.copy(author = authors, isbn = "9".repeat(41)))!!
        val _ = found.sync.places(found.key)
        assertThat(server.takeRequest().told().book)
            .isEqualTo(BookName(guard.title, authors.take(500), language = "ru"))
    }

    @Test
    fun `it keeps whether the book is finished, and that it was opened again`() = runTest {
        repeat(3) { server.enqueue(MockResponse(body = sample("places"))) }
        val found = places.find(guard)!!
        assertThat(found.sync.finished(found.key)).isEqualTo(Finish(1_798_149_000_000, 1_798_149_000_000))
        found.sync.send(found.key, Finish(at = 5, saidAt = 9), null)
        found.sync.send(found.key, Finish(at = null, saidAt = 10), null)
        val _ = server.takeRequest()
        assertThat(server.takeRequest().told().finished).isEqualTo(Finished(5, 9))
        assertThat(server.takeRequest().told().finished).isEqualTo(Finished(null, 10))
        server.enqueue(MockResponse(body = """{"places": []}"""))
        assertThat(found.sync.finished(found.key)).isNull()
    }

    @Test
    fun `without our server there is nothing, and without its answer that is said`() = runTest {
        server.enqueue(MockResponse(code = 503))
        val found = places.find(guard)!!
        assertThat(runCatching { found.sync.places(found.key) }.exceptionOrNull())
            .isInstanceOf(SourceProblem.Unreachable::class.java)
        ours = false
        assertThat(places.find(guard)).isNull()
    }

    private fun RecordedRequest.told() = Json.decodeFromString<PlacesAsked>(body!!.utf8())
}
