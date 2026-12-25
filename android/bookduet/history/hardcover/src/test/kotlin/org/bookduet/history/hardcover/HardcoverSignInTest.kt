package org.bookduet.history.hardcover

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.bookduet.library.history.SignIn
import org.bookduet.library.history.Tokens
import org.bookduet.sources.SourceProblem
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test

/** The answers have the shape of docs.hardcover.app/api/oauth, with made-up codes. */
class HardcoverSignInTest {

    private val server = MockWebServer().apply { start() }
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        assertThat(chain.request().url.host).isEqualTo("api.hardcover.app")
        val there = chain.request().url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
        chain.proceed(chain.request().newBuilder().url(there).build())
    }.build()
    private var app = "app"
    private val signIn = HardcoverSignIn(http) { app }

    @After
    fun close() = server.close()

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse(code, body = body))

    private fun asked() = server.takeRequest().let { it.target to it.body?.utf8() }

    private val code = """{"device_code":"d","user_code":"KXPD-42","verification_uri":"https://hardcover.app/link",
        "verification_uri_complete":"https://hardcover.app/link?user_code=KXPD-42","expires_in":900,"interval":5}"""
    private val tokens = """{"access_token":"hc_at_1","refresh_token":"hc_rt_1","expires_in":604800}"""

    @Test
    fun `gives a code to type, and asks to write only for ratings`() = runTest {
        repeat(2) { answer(code) }
        val begun = signIn.begin(toRate = false)
        assertThat(begun).isEqualTo(
            SignIn.Code(
                "KXPD-42",
                "https://hardcover.app/link",
                "https://hardcover.app/link?user_code=KXPD-42",
                "d",
                seconds = 900,
                everySeconds = 5
            )
        )
        signIn.begin(toRate = true)
        val scopes = "read%3Ame%3Acontent+read%3Alibrary+read%3Acatalog"
        assertThat(asked()).isEqualTo("/oauth2/device" to "client_id=app&scope=$scopes")
        assertThat(asked().second).isEqualTo("client_id=app&scope=$scopes+write%3Alibrary")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `waits for the reader, and slower when told to`() = runTest {
        answer(code)
        answer("""{"error":"authorization_pending"}""", 400)
        answer("""{"error":"slow_down"}""", 400)
        answer(tokens)
        val got = signIn.finish(signIn.begin(toRate = false))
        assertThat(got).isEqualTo(Tokens("hc_at_1", "hc_rt_1", 604_800))
        assertThat(testScheduler.currentTime).isEqualTo(20_000)
        assertThat(server.takeRequest().target).isEqualTo("/oauth2/device")
        val grant = "urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Adevice_code"
        assertThat(asked()).isEqualTo("/oauth2/token" to "grant_type=$grant&device_code=d&client_id=app")
    }

    @Test
    fun `a code gets old, and the reader can say no`() = runTest {
        answer(code)
        answer("""{"error":"expired_token"}""", 400)
        assertThat(signIn.finish(signIn.begin(toRate = false))).isNull()
        answer(code)
        val begun = signIn.begin(toRate = false)
        answer("""{"error":"access_denied"}""", 400)
        val _ = assertThrows(SourceProblem.WrongLogin::class.java) { runBlocking { signIn.finish(begun.now()) } }
    }

    @Test
    fun `goes on after the network was gone for a while`() = runTest {
        answer(code)
        server.enqueue(MockResponse(code = 502))
        answer(tokens)
        assertThat(signIn.finish(signIn.begin(toRate = false))?.token).isEqualTo("hc_at_1")
    }

    @Test
    fun `renews and leaves`() = runTest {
        answer(tokens)
        answer("")
        assertThat(signIn.renew("old").renew).isEqualTo("hc_rt_1")
        signIn.leave("hc_rt_1")
        assertThat(asked())
            .isEqualTo("/oauth2/token" to "grant_type=refresh_token&refresh_token=old&client_id=app")
        assertThat(asked())
            .isEqualTo("/oauth2/revoke" to "token=hc_rt_1&token_type_hint=refresh_token&client_id=app")
        answer("""{"error":"invalid_grant"}""", 400)
        val _ = assertThrows(SourceProblem.WrongLogin::class.java) { runBlocking { signIn.renew("old") } }
    }

    @Test
    fun `a site that is busy or broken signs nobody out`() = runTest {
        listOf(429 to "Throttled", 500 to "Internal Server Error", 400 to "invalid_request").forEach { (code, said) ->
            answer("""{"status":$code,"error":"$said"}""", code)
            val _ = assertThrows(SourceProblem.Broken::class.java) { runBlocking { signIn.renew("old") } }
        }
        listOf("invalid_grant", "invalid_client", "unauthorized_client").forEach { said ->
            answer("""{"error":"$said"}""", 401)
            val _ = assertThrows(SourceProblem.WrongLogin::class.java) { runBlocking { signIn.renew("old") } }
        }
    }

    @Test
    fun `a site that is busy or broken is asked again while the reader types the code`() = runTest {
        answer(code)
        answer("""{"error":"Throttled"}""", 429)
        answer("""{"status":500,"error":"Internal Server Error"}""", 500)
        answer(tokens)
        assertThat(signIn.finish(signIn.begin(toRate = false))?.token).isEqualTo("hc_at_1")
    }

    @Test
    fun `a copy of the app the site wasn't told about can't sign in`() {
        app = ""
        assertThat(signIn.possible).isFalse()
        app = "app"
        assertThat(signIn.possible).isTrue()
    }

    /** Asked without a wait. */
    private fun SignIn.Code.now() = copy(everySeconds = 0)
}
