package org.bookduet.server

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import org.bookduet.sources.KeyLogin
import org.bookduet.sources.Opened
import org.bookduet.sources.Signing
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Work
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HttpPlacesTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val server = MockWebServer().apply { start() }
    private var ours = true
    private val http = OkHttpClient.Builder().addInterceptor(Signing()).build()
    private val places = Connections().let {
        HttpPlaces(it, HttpAdvice(it, database.answers(), http, Clock.systemUTC()), http)
    }
    private val guard = Work(7, "Белая гвардия", "Михаил Булгаков", addedAt = 1, language = "ru")

    @After
    fun close() {
        server.close()
        database.close()
    }

    private fun sample(name: String) = javaClass.getResource("/$name.json")!!.readText()

    @Test
    fun `a book is found by its name, and the server says where each device is in it`() = runTest {
        server.enqueue(MockResponse(body = sample("about")))
        server.enqueue(MockResponse(body = sample("places")))
        val found = places.find(guard)!!
        assertThat(found.source).isEqualTo("1")
        val there = found.sync.places(found.key)
        assertThat(there.map { Triple(it.name, it.kind, it.page) }).containsExactly(
            Triple("Tablet", PlaceKind.Text, 41),
            Triple("Tablet", PlaceKind.Audio, 44),
            Triple("Web reader", PlaceKind.Text, 12)
        )
        assertThat(server.takeRequest().body!!.utf8()).contains("Белая гвардия")
        val asked = server.takeRequest()
        assertThat(asked.url.encodedPath).isEqualTo("/api/v1/bookduet/places/${found.key}")
        assertThat(asked.headers["Authorization"]).isEqualTo("Bearer x")
    }

    @Test
    fun `both places of this phone go there together`() = runTest {
        server.enqueue(MockResponse(body = sample("about")))
        server.enqueue(MockResponse(code = 204))
        val found = places.find(guard)!!
        val text = Place(7, "phone-1", PlaceKind.Text, 0.02, "", page = 7, deviceName = "Phone", seenAt = 5)
        found.sync.send(found.key, listOf(text, text.copy(kind = PlaceKind.Audio, fraction = 0.1, at = "900")))
        server.takeRequest()
        val sent = server.takeRequest()
        assertThat(sent.method).isEqualTo("PUT")
        assertThat(Json.decodeFromString<DevicePlaces>(sent.body!!.utf8()).places).containsExactly(
            DevicePlace("phone-1", "Phone", "text", 0.02, null, 7, null, 5),
            DevicePlace("phone-1", "Phone", "audio", 0.1, "900", 7, null, 5)
        )
    }

    @Test
    fun `without our server there is nothing, and without its answer that is said`() = runTest {
        server.enqueue(MockResponse(code = 503))
        assertThat(runCatching { places.find(guard) }.exceptionOrNull())
            .isInstanceOf(SourceProblem.Unreachable::class.java)
        ours = false
        assertThat(places.find(guard)).isNull()
    }

    private inner class Connections : Sources {
        override val kinds = emptySet<SourceKind>()
        override val connected: Flow<List<Connected>> = flow {
            emit(listOf(Connected("0", "k", "Folder", addedAt = 1), Connected("1", "k", "Home", addedAt = 1)))
        }

        override suspend fun source(id: String): Source = if (id == "1" && ours) Ours() else Folder()

        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("unused")
        override suspend fun check(id: String?) = Unit
        override suspend fun remove(id: String) = Unit
    }

    private open class Folder : Source {
        override fun books(): Flow<List<FoundBook>> = flowOf(emptyList())
        override suspend fun open(copy: Copy): Opened = error("unused")
    }

    private inner class Ours :
        Folder(),
        HasAdvice {
        override val login = KeyLogin.bearer("x")

        override suspend fun advice() = server.url("/api/v1/bookduet") to headersOf()
    }
}
