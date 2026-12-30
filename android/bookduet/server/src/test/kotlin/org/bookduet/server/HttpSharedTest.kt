package org.bookduet.server

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.bookduet.sources.Signing
import org.bookduet.sources.SourceProblem
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test

class HttpSharedTest {

    private val server = MockWebServer().apply { start() }
    private var ours = true
    private val shared = HttpShared(
        ThisServer(server) { ours },
        OkHttpClient.Builder().addInterceptor(Signing()).build()
    )

    @After
    fun close() = server.close()

    private fun sample(name: String) = javaClass.getResource("/$name.json")!!.readText()

    private inline fun <reified T> told(name: String): T = Json.decodeFromString(sample(name))

    /** What [ask] gives when the server answers [body], and how it was asked. */
    private suspend fun <T> asked(body: String, code: Int = 200, ask: suspend SharedBooks.() -> T): Pair<T, String> {
        server.enqueue(MockResponse(code = code, body = body))
        val answer = shared.find()!!.books.ask()
        val request = server.takeRequest()
        assertThat(request.headers["Authorization"]).isEqualTo("Bearer x")
        return answer to "${request.method} ${request.url.encodedPath.removePrefix("/api/v1/bookduet/")} " +
            request.body?.utf8().orEmpty()
    }

    private fun String.body(): String = substringAfter(' ').substringAfter(' ')

    @Test
    fun `only our own server keeps any of it, and is known by its source`() = runTest {
        assertThat(shared.find()!!.source).isEqualTo("1")
        assertThat(server.requestCount).isEqualTo(0)
        ours = false
        assertThat(shared.find()).isNull()
    }

    @Test
    fun `tells what it has of the reader in short`() = runTest {
        val (now, how) = asked(sample("shared")) { now() }
        assertThat(now).isEqualTo(told<SharedNow>("shared"))
        assertThat(how).isEqualTo("GET shared ")
    }

    @Test
    fun `keeps taste and Home`() = runTest {
        val taste = told<SharedTaste>("taste.request")
        val (_, tasteTold) = asked("{}") { say(taste) }
        assertThat(tasteTold).startsWith("PUT taste ")
        assertThat(Json.decodeFromString<SharedTaste>(tasteTold.body())).isEqualTo(taste)
        val (_, home) = asked("{}") { arranged(told<SharedHome>("home.request").parts) }
        assertThat(home).startsWith("PUT shared/home ")
        assertThat(Json.decodeFromString<SharedHome>(home.body())).isEqualTo(told<SharedHome>("home.request"))
    }

    @Test
    fun `gives and keeps a history, and what was said of single books`() = runTest {
        val history = told<SharedHistory>("history.request")
        assertThat(asked(sample("history")) { history(4) })
            .isEqualTo(told<SharedHistory>("history") to "GET shared/histories/4 ")
        assertThat(asked(sample("history")) { history(null) }.second).isEqualTo("GET shared/said ")
        val (kept, how) = asked(sample("history.kept")) { keep(4, history) }
        assertThat(kept).isEqualTo(told<SharedAs>("history.kept"))
        assertThat(how).startsWith("PUT shared/histories/4 ")
        assertThat(Json.decodeFromString<SharedHistory>(how.body())).isEqualTo(history)
        assertThat(asked(sample("history.kept")) { keep(null, history) }.second).startsWith("PUT shared/said ")
        assertThat(asked(sample("history.kept")) { begin(history) }.second).startsWith("POST shared/histories ")
        assertThat(asked("") { remove(4) }.second).isEqualTo("DELETE shared/histories/4 ")
    }

    @Test
    fun `says when a history was changed there or is gone, and any other trouble is a problem`() = runTest {
        val history = told<SharedHistory>("history.request")
        listOf(404, 409).forEach { code ->
            assertThat(asked("{}", code) { keep(4, history) }.first).isNull()
        }
        val _ = asked("{}", 404) { remove(4) }
        server.enqueue(MockResponse(code = 500))
        val _ = assertThrows(SourceProblem::class.java) {
            runBlocking { shared.find()!!.books.keep(4, history) }
        }
    }

    @Test
    fun `names the books and tells what the reader thinks of them`() = runTest {
        val names = told<OpinionsAsked>("opinions.request").books
        val long = BookName("x".repeat(2_000), "", "9".repeat(41))
        val (there, how) = asked(sample("opinions")) { opinions(names + long) }
        assertThat(there).isEqualTo(told<Opinions>("opinions"))
        assertThat(how).startsWith("POST shared/opinions ")
        assertThat(Json.decodeFromString<OpinionsAsked>(how.body()).books)
            .isEqualTo(names + BookName("x".repeat(500), ""))
        val opinions = told<OpinionsKept>("opinions.kept.request")
        val (_, kept) = asked(sample("opinions")) { keep(opinions.books) }
        assertThat(kept).startsWith("PUT shared/opinions ")
        assertThat(Json.decodeFromString<OpinionsKept>(kept.body())).isEqualTo(opinions)
    }
}
