package org.bookduet.history.hardcover

import com.google.common.truth.Truth.assertThat
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.bookduet.library.history.AccountLogin
import org.bookduet.library.history.Tokens
import org.bookduet.sources.Secrets
import org.bookduet.sources.SourceProblem
import org.bookduet.testing.RatingSiteTest
import org.junit.Assert.assertThrows
import org.junit.Test

class HardcoverStarsTest : RatingSiteTest() {

    private val login = AccountLogin(
        object : Secrets {
            val kept = mutableMapOf<String, Map<String, String>>()
            override suspend fun of(source: String) = kept[source].orEmpty()
            override suspend fun keep(source: String, secrets: Map<String, String>) = kept.set(source, secrets)
            override suspend fun forget(source: String) {
                kept -= source
            }
        },
        Clock.systemUTC()
    )

    private fun account(http: OkHttpClient) = Hardcover(http, HardcoverSignIn(http) { "app" })

    override fun site(http: OkHttpClient) = account(http).let { account ->
        runBlocking { login.keep(account, Tokens("key", "renew", 1_000), toRate = false) }
        HardcoverStars(http, account, login)
    }

    override fun knowsNothing() = answers()

    private fun answers(vararg books: String) {
        val hits = books.joinToString(",") { """{"document":$it}""" }
        val answer = """{"data":{"search":{"error":null,"results":{"hits":[$hits]}}}}"""
        server.answer("POST /api.hardcover.app/v1/graphql", answer)
    }

    private val wager = """{"id":"7","slug":"the-wager","title":"The Wager","author_names":["David Green"],""" +
        """"rating":4.31,"ratings_count":2210}"""

    @Test
    fun `it finds the book by its name, with the reader's key`() {
        answers("""{"id":"8","title":"The Wager Returns","author_names":["David Green"],"ratings_count":9000}""", wager)
        var key: String? = null
        server.answerWith { request ->
            key = request.headers["Authorization"]
            null
        }
        val found = find("The Wager: A Tale of Towers", "David Green; Anna Reader")!!
        assertThat(found.value to found.ratings).isEqualTo(4.31 to 2210)
        assertThat(found.address).isEqualTo("https://hardcover.app/books/the-wager")
        assertThat(key).isEqualTo("Bearer key")
        assertThat(server.sent.single()).contains("\"The Wager David Green\"")
    }

    @Test
    fun `a book nobody rated is there without ratings, and an error is no answer`() {
        answers("""{"id":"7","title":"The Wager","author_names":["David Green"],"rating":null}""")
        assertThat(find("The Wager", "David Green")?.ratings).isEqualTo(0)
        server.answer("POST /", """{"data":{"search":{"error":"busy","results":null}}}""")
        assertThrows(SourceProblem::class.java) { find("The Wager", "David Green") }
    }

    @Test
    fun `it is only ready while the reader is signed in`() = runTest {
        val account = account(server.http)
        val site = HardcoverStars(server.http, account, login)
        assertThat(site.isReady.first()).isFalse()
        login.keep(account, Tokens("key", "renew", 1_000), toRate = false)
        assertThat(site.isReady.first()).isTrue()
        login.leave(account)
        assertThat(site.isReady.first()).isFalse()
    }
}
