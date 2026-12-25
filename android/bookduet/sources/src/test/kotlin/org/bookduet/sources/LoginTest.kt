package org.bookduet.sources

import com.google.common.truth.Truth.assertThat
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class LoginTest {

    private val server = MockWebServer()
    private val other = MockWebServer()
    private val http = OkHttpClient().newBuilder().addInterceptor(Signing()).keepSecrets().build()
    private val seen = CopyOnWriteArrayList<String?>()
    private var answer: (String?) -> MockResponse = { MockResponse() }

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                request.headers["Authorization"].let { answer(it.also(seen::add)) }
        }
        server.start()
        other.start()
    }

    @After
    fun close() {
        server.close()
        other.close()
    }

    private fun ask(login: Login, path: String = "/a?b=%20c") =
        http.newCall(Request.Builder().url(server.url(path)).tag(Login::class.java, login).build()).execute()
            .use { it.code }

    private fun asks(how: String) = MockResponse(401, headersOf("WWW-Authenticate", how))

    @Test
    fun `digest answers as the standard says`() {
        // The example of RFC 2617, but for the client's own part, which is random.
        answer = { given ->
            val parts = given?.let {
                Regex("""(\w+)="?([^",]+)"?""").findAll(it).associate { m ->
                    m.groupValues[1] to
                        m.groupValues[2]
                }
            }
            val wanted = parts?.let {
                md5(
                    "${md5(
                        "Mufasa:testrealm@host.com:Circle Of Life"
                    )}:${it["nonce"]}:${it["nc"]}:${it["cnonce"]}:auth:${md5("GET:/a?b=%20c")}"
                )
            }
            if (wanted != null && parts["response"] == wanted) {
                MockResponse()
            } else {
                asks("""Digest realm="testrealm@host.com", qop="auth,auth-int", nonce="dcd98b", opaque="5ccc"""")
            }
        }
        val login = ChallengedLogin("Mufasa", "Circle Of Life")
        assertThat(ask(login)).isEqualTo(200)
        assertThat(ask(login)).isEqualTo(200)
        assertThat(seen).hasSize(3)
        assertThat(seen.last()).contains("nc=00000002")
        assertThat(ask(ChallengedLogin("Mufasa", "wrong"))).isEqualTo(401)
        assertThat(seen).hasSize(5)
    }

    @Test
    fun `an old nonce is replaced`() {
        answer = {
            if (it == null) asks("""Digest realm="r", nonce="1"""")
            else if ("nonce=\"1\"" in it) asks("""Digest realm="r", nonce="2", stale="true"""")
            else MockResponse()
        }
        val login = ChallengedLogin("я", "п")
        assertThat(ask(login)).isEqualTo(401)
        assertThat(ask(login)).isEqualTo(200)
    }

    @Test
    fun `basic is sent when the server asks for it, and only then`() {
        answer = { if (it == null) asks("""Basic realm="r"""") else MockResponse() }
        val login = ChallengedLogin("me", "secret")
        ask(login)
        ask(login)
        assertThat(seen).containsExactly(null, "Basic bWU6c2VjcmV0", "Basic bWU6c2VjcmV0").inOrder()
    }

    @Test
    fun `tokens that ran out are renewed once and kept before they are used`() {
        answer = { if (it == "Bearer new") MockResponse() else asks("Bearer") }
        val kept = mutableListOf<Tokens>()
        val login = TokenLogin(Tokens("old", "r1"), { Tokens("new", "r2") }, { kept += it })
        assertThat(ask(login)).isEqualTo(200)
        assertThat(ask(login)).isEqualTo(200)
        assertThat(kept).containsExactly(Tokens("new", "r2"))
        assertThat(ask(TokenLogin(Tokens("old", "r1"), { null }))).isEqualTo(401)
    }

    @Test
    fun `a login doesn't follow a request to another server`() {
        answer = { MockResponse(302, headersOf("Location", other.url("/x").toString())) }
        other.enqueue(MockResponse())
        ask(KeyLogin("X-API-Key", "secret"))
        assertThat(other.takeRequest().headers["X-API-Key"]).isNull()
    }

    @Test
    fun `nothing that was meant for a server goes on to another one`() {
        listOf(302, 307, 308).forEach { code ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) =
                    MockResponse(code, headersOf("Location", other.url("/x").toString()))
            }
            other.enqueue(MockResponse())
            val asked = Request.Builder().url(server.url("/a")).header("Cookie", "secret").header("Range", "bytes=5-")
                .header("x-refresh-token", "secret").build()
            http.newCall(asked).execute().close()
            val seen = other.takeRequest().headers
            assertThat(seen.names()).containsNoneOf("Cookie", "x-refresh-token")
            assertThat(seen["Range"]).isEqualTo("bytes=5-")
        }
        val password = Request.Builder().url(server.url("/login")).post("secret".toRequestBody()).build()
        assertThrows(IOException::class.java) { http.newCall(password).execute().close() }
        assertThat(other.requestCount).isEqualTo(3)
    }

    @Test
    fun `a login is only for its own server`() = runBlocking<Unit> {
        other.enqueue(MockResponse())
        val web = Web(http, server.url("/opds"), KeyLogin.bearer("secret"))
        web.ask(other.url("/opds/more"))
        assertThat(other.takeRequest().headers["Authorization"]).isNull()
        web.ask(server.url("/cover"))
        assertThat(seen).containsExactly("Bearer secret")
    }

    @Test
    fun `a key that no header can hold is no crash`() {
        assertThrows(IOException::class.java) { ask(KeyLogin("X-API-Key", "\u0441ecret")) }
    }

    @Test
    fun `however many requests a token ran out for, it is renewed`() = runBlocking<Unit> {
        val refused = CountDownLatch(AtOnce)
        answer = {
            when (it) {
                "Bearer old" -> {
                    refused.countDown()
                    refused.await(5, TimeUnit.SECONDS)
                    asks("Bearer")
                }
                else -> MockResponse()
            }
        }
        val login = TokenLogin(Tokens("old", "r"), {
            Web(http, server.url("/")).ask("GET", "refresh")
            Tokens("new", "r")
        })
        val web = Web(http, server.url("/"), login)
        val answers = List(AtOnce) { async(Dispatchers.IO) { web.ask("GET", "$it").code } }
        try {
            withTimeout(10_000) { assertThat(answers.awaitAll().toSet()).containsExactly(200) }
        } finally {
            http.dispatcher.cancelAll()
        }
    }

    @Test
    fun `a login isn't wrong because its server doesn't answer for a moment`() {
        answer = { asks("Bearer") }
        fun problem(problem: SourceProblem): SourceProblem? = runBlocking {
            val login = TokenLogin(Tokens("old", "r"), { throw problem })
            val web = Web(http, server.url("/"), login)
            runCatching { web.good(web.ask("GET", "a")) }.exceptionOrNull() as SourceProblem?
        }
        assertThat(problem(SourceProblem.WrongLogin())).isInstanceOf(SourceProblem.WrongLogin::class.java)
        assertThat(problem(SourceProblem.Unreachable("x", 1))).isInstanceOf(SourceProblem.Unreachable::class.java)
    }

    private fun md5(text: String) =
        java.security.MessageDigest.getInstance("MD5").digest(text.toByteArray()).toHexString()

    private companion object {
        /** As many as OkHttp sends to one server at a time. */
        const val AtOnce = 5
    }
}
