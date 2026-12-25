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
import org.bookduet.library.history.RatedBook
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
    private val hardcover = Hardcover(http, HardcoverSignIn(http) { "app" })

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
        val found = hardcover.read("secret")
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

    private fun answer(body: String) = server.enqueue(MockResponse(body = """{"data":$body}"""))

    /** The variables of each question that was asked. */
    private fun asked(): List<String> = List(server.requestCount) {
        server.takeRequest().body!!.utf8().substringAfter(""""variables":""").dropLast(1)
    }

    @Test
    fun `rates a book by its number, and adds it when it isn't on the shelves`() = runTest {
        answer("""{"books":[{"id":7,"title":"Белая гвардия"}]}""")
        answer("""{"me":[{"account_privacy_setting_id":2,"user_books":[]}]}""")
        answer("""{"insert_user_book":{"user_book":{"id":70},"error":null}}""")
        answer("""{"update_user_book":{"user_book":{"id":70},"error":null}}""")
        val book = RatedBook("Белая гвардия", "Михаил Булгаков", "9780306406157", finished = true, stars = 4)
        assertThat(hardcover.rate("secret", book)).isTrue()
        assertThat(asked()).containsExactly(
            """{"isbn":"9780306406157"}""",
            """{"book":7}""",
            """{"book":{"book_id":7,"status_id":3,"privacy_setting_id":2}}""",
            """{"id":70,"book":{"rating":4}}"""
        ).inOrder()
    }

    @Test
    fun `rates one on the shelves by its name, and takes stars back`() = runTest {
        val found = """{"document":{"id":"8","title":"Dune Messiah","author_names":["Frank Herbert"]}},""" +
            """{"document":{"id":"7","title":"Dune","author_names":["Frank Herbert"]}}"""
        answer("""{"search":{"results":{"hits":[$found]}}}""")
        answer("""{"me":[{"account_privacy_setting_id":1,"user_books":[{"id":70}]}]}""")
        answer("""{"update_user_book":{"user_book":{"id":70},"error":null}}""")
        assertThat(hardcover.rate("secret", RatedBook("Dune", "Frank Herbert", null, false, null))).isTrue()
        assertThat(asked()).containsExactly(
            """{"words":"Dune Frank Herbert"}""",
            """{"book":7}""",
            """{"id":70,"book":{"rating":null}}"""
        ).inOrder()
    }

    @Test
    fun `rates nothing when it isn't sure which book it is`() = runTest {
        answer("""{"search":{"results":{"hits":[{"document":{"id":"8","title":"Dune","author_names":["B"]}}]}}}""")
        assertThat(hardcover.rate("secret", RatedBook("Dune", "Frank Herbert", null, true, 5))).isFalse()
        answer("""{"search":{"results":{"hits":[]}}}""")
        assertThat(hardcover.rate("secret", RatedBook("Dune", "Frank Herbert", null, true, 5))).isFalse()
    }

    @Test
    fun `stars taken back from a book that isn't there add nothing`() = runTest {
        answer("""{"books":[{"id":7,"title":"Dune"}]}""")
        answer("""{"me":[{"account_privacy_setting_id":2,"user_books":[]}]}""")
        assertThat(hardcover.rate("secret", RatedBook("Dune", "Frank Herbert", "9780306406157", false, null))).isTrue()
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `volumes with one ISBN are told apart by their numbers`() = runTest {
        answer("""{"books":[{"id":7,"title":"War and Peace, Volume 1"}]}""")
        answer(
            """{"search":{"results":{"hits":[{"document":{"id":"8","title":"War and Peace, Volume 2",""" +
                """"author_names":["Leo Tolstoy"]}}]}}}"""
        )
        answer("""{"me":[{"account_privacy_setting_id":1,"user_books":[{"id":80}]}]}""")
        answer("""{"update_user_book":{"user_book":{"id":80},"error":null}}""")
        val second = RatedBook("War and Peace, Volume 2", "Leo Tolstoy", "9780306406157", true, 2)
        assertThat(hardcover.rate("secret", second)).isTrue()
        assertThat(asked()).containsAtLeast("""{"book":8}""", """{"id":80,"book":{"rating":2}}""")
    }

    @Test
    fun `an ISBN is asked for without its hyphens`() = runTest {
        listOf("978-0-306-40615-7" to "9780306406157", "0-306-40615-x" to "030640615X").forEach { (kept, isbn) ->
            answer("""{"books":[{"id":7,"title":"Der Wüstenplanet"}]}""")
            answer("""{"me":[{"account_privacy_setting_id":2,"user_books":[]}]}""")
            assertThat(hardcover.rate("secret", RatedBook("Dune", "Frank Herbert", kept, false, null))).isTrue()
            val question = server.takeRequest().body!!.utf8()
            assertThat(question).contains(""""isbn":"$isbn"""")
            assertThat(question).contains(if (isbn.length == 13) "isbn_13" else "isbn_10")
            server.takeRequest()
        }
    }
}
