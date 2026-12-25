package org.bookduet.history.hardcover

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import org.bookduet.library.history.FoundPast
import org.bookduet.sources.SourceProblem
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test

/** The answers have the shape of the API's, with made-up reading. */
class HardcoverTest {

    private val server = MockWebServer().apply { start() }
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        assertThat(chain.request().url.toString()).isEqualTo("https://api.hardcover.app/v1/graphql")
        chain.proceed(chain.request().newBuilder().url(server.url("/")).build())
    }.build()
    private val hardcover = Hardcover(http)

    @After
    fun close() = server.close()

    private fun book(status: Int, title: String = "Белая гвардия") =
        """{"status_id":$status,"rating":4.5,"first_started_reading_date":"2025-04-21",""" +
            """"last_read_date":"2025-05-03","book":{"title":"$title","cached_contributors":[""" +
            """{"author":{"name":"A Translator"},"contribution":"Translator"},""" +
            """{"author":{"name":"Михаил Булгаков"},"contribution":null}]},""" +
            """"edition":{"isbn_10":"0306406152","isbn_13":null}}"""

    private fun shelf(vararg books: String) =
        MockResponse(body = """{"data":{"me":[{"user_books":[${books.joinToString(",")}]}]}}""")

    @Test
    fun `reads the shelves with the key`() = runTest {
        server.enqueue(shelf(book(3), book(1, "Dune"), book(5, "Ulysses"), book(6, "Ignored")))
        val found = hardcover.read("Bearer secret")
        assertThat(found).containsExactly(
            FoundPast(
                "Белая гвардия",
                "Михаил Булгаков",
                "9780306406157",
                startedOn = LocalDate.of(2025, 4, 21),
                finishedOn = LocalDate.of(2025, 5, 3),
                stars = 4.5
            ),
            FoundPast(
                "Dune",
                "Михаил Булгаков",
                "9780306406157",
                startedOn = LocalDate.of(2025, 4, 21),
                stars = 4.5
            ),
            FoundPast(
                "Ulysses",
                "Михаил Булгаков",
                "9780306406157",
                startedOn = LocalDate.of(2025, 4, 21),
                opened = true,
                stars = 4.5
            )
        ).inOrder()
        assertThat(server.takeRequest().headers["Authorization"]).isEqualTo("Bearer secret")
    }

    @Test
    fun `asks for page after page, and waits when told to`() = runTest {
        server.enqueue(shelf(*Array(100) { book(3, "Book $it") }))
        server.enqueue(MockResponse(code = 429, headers = headersOf("Retry-After", "30")))
        server.enqueue(shelf(book(3)))
        assertThat(hardcover.read("secret")).hasSize(101)
        assertThat(server.requestCount).isEqualTo(3)
    }

    @Test
    fun `what goes wrong is said`() {
        fun fails(answer: MockResponse, problem: Class<out SourceProblem>) {
            server.enqueue(answer)
            val _ = assertThrows(problem) { runBlocking { hardcover.read("secret") } }
        }
        fails(MockResponse(code = 401, body = """{"error":"invalid_token"}"""), SourceProblem.WrongLogin::class.java)
        fails(MockResponse(body = """{"errors":[{"message":"no"}]}"""), SourceProblem.Broken::class.java)
        fails(MockResponse(body = "<html>"), SourceProblem.Broken::class.java)
    }
}
