package org.bookduet.server

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HttpAdviceTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val server = MockWebServer().apply { start() }
    private var connected = true
    private val clock = Clock.fixed(Instant.ofEpochMilli(7), ZoneOffset.UTC)
    private val advice = HttpAdvice(Ours(), database.answers(), OkHttpClient(), clock)

    @After
    fun close() {
        server.close()
        database.close()
    }

    private fun sample(name: String) = javaClass.getResource("/$name.json")!!.readText()

    @Test
    fun `asks our server and gives the answer`() = runTest {
        server.enqueue(MockResponse(body = sample("search")))
        val told = advice.search("пелевин", "GB", listOf("ru", "en")).toList().single()
        assertThat(told.old).isFalse()
        val asked = server.takeRequest()
        assertThat(asked.url.encodedPath).isEqualTo("/api/v1/bookduet/search")
        assertThat(asked.url.queryParameter("text")).isEqualTo("пелевин")
        assertThat(asked.url.queryParameter("languages")).isEqualTo("ru,en")
        assertThat(asked.headers["Authorization"]).isEqualTo("Bearer x")
    }

    @Test
    fun `the last answer is there at once, then the new one`() = runTest {
        repeat(2) { server.enqueue(MockResponse(body = sample("search"))) }
        advice.search("пелевин", "GB", emptyList()).toList()
        assertThat(
            advice.search("пелевин", "GB", emptyList()).toList().map { it.old }
        ).containsExactly(true, false).inOrder()
    }

    @Test
    fun `without an answer the last one stays, and nothing is thrown`() = runTest {
        server.enqueue(MockResponse(body = sample("search")))
        server.enqueue(MockResponse(code = 500))
        server.enqueue(MockResponse(body = "<html>"))
        repeat(2) { advice.search("пелевин", "GB", emptyList()).toList() }
        assertThat(advice.search("пелевин", "GB", emptyList()).toList().single().old).isTrue()
        assertThat(advice.search("other", "GB", emptyList()).toList()).isEmpty()
    }

    @Test
    fun `without our server nothing is asked`() = runTest {
        connected = false
        assertThat(advice.there.first()).isFalse()
        assertThat(advice.sources().toList()).isEmpty()
        assertThat(advice.match(emptyList())).isNull()
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `a copy goes to our server as it is, and comes back`() = runTest {
        val copy = HttpServerCopy(Ours(), OkHttpClient())
        val bytes = ByteArray(200_001) { (it * 31).toByte() }
        server.enqueue(MockResponse(code = 204))
        assertThat(copy.keep(9) { bytes.inputStream() }).isTrue()
        val sent = server.takeRequest()
        assertThat("${sent.method} ${sent.url.encodedPath}").isEqualTo("PUT /api/v1/bookduet/backup")
        assertThat(sent.headers["Authorization"]).isEqualTo("Bearer x")
        server.enqueue(MockResponse(body = sent.body!!.utf8()))
        val (at, back) = copy.kept()!!
        assertThat(at).isEqualTo(9)
        assertThat(back.contentEquals(bytes)).isTrue()
    }

    @Test
    fun `a server without a copy, or that can't keep one, is no error`() = runTest {
        val copy = HttpServerCopy(Ours(), OkHttpClient())
        listOf(MockResponse(code = 404), MockResponse(body = "<html>"), MockResponse(body = """{"at":9,"body":"{}"}"""))
            .forEach {
                server.enqueue(it)
                assertThat(copy.kept()).isNull()
            }
        server.enqueue(MockResponse(code = 413))
        assertThat(copy.keep(9) { ByteArray(3).inputStream() }).isFalse()
        connected = false
        assertThat(copy.keep(9) { ByteArray(3).inputStream() }).isFalse()
    }

    private inner class Ours : Sources {
        override val kinds = emptySet<SourceKind>()
        override val connected: Flow<List<Connected>> = flow {
            emit(listOf(Connected("1", "k", "Home", addedAt = 1)).filter { this@HttpAdviceTest.connected })
        }

        override suspend fun source(id: String): Source = object : Source, HasAdvice {
            override fun books(): Flow<List<FoundBook>> = flowOf(emptyList())
            override suspend fun open(copy: Copy): Opened = error("unused")
            override suspend fun advice() = server.url("/api/v1/bookduet") to headersOf("Authorization", "Bearer x")
        }

        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("unused")
        override suspend fun check(id: String?) = Unit
        override suspend fun remove(id: String) = Unit
    }
}
