package org.bookduet.server

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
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
    private var day = 0L
    private val clock get() = Clock.fixed(Instant.EPOCH.plus(Duration.ofDays(day)), ZoneOffset.UTC)
    private val advice get() = HttpAdvice(Ours(), database.answers(), OkHttpClient(), clock)

    @After
    fun close() {
        server.close()
        database.close()
    }

    private fun sample(name: String) = javaClass.getResource("/$name.json")!!.readText()

    @Test
    fun `tells how far the server is with its library, and whether to go on`() = runTest {
        server.enqueue(MockResponse(body = sample("library")))
        assertThat(advice.library()).isEqualTo(Library(on = true, done = 40_000, all = 155_212, daysLeft = 6))
        assertThat(server.takeRequest().run { "$method ${url.encodedPath}" }).isEqualTo("GET /api/v1/bookduet/library")
        server.enqueue(MockResponse(code = 204))
        assertThat(advice.rateLibrary(false)).isTrue()
        val sent = server.takeRequest()
        assertThat("${sent.method} ${sent.url.encodedPath}").isEqualTo("PUT /api/v1/bookduet/library")
        assertThat(sent.body!!.utf8()).isEqualTo("""{"on":false}""")
        // Somebody else's server.
        repeat(2) { server.enqueue(MockResponse(code = 403)) }
        assertThat(advice.library()).isNull()
        assertThat(advice.rateLibrary(true)).isFalse()
    }

    @Test
    fun `says when the server took a change of the sites it asks, and only then`() = runTest {
        val advice = advice
        var times = 0
        val counting = launch(Dispatchers.Unconfined) { advice.changed.collect { times++ } }
        server.enqueue(MockResponse(code = 500))
        assertThat(advice.change("goodreads", SourceChange(on = true))).isFalse()
        assertThat(times).isEqualTo(0)
        server.enqueue(MockResponse(code = 204))
        assertThat(advice.change("goodreads", SourceChange(on = true, lists = true))).isTrue()
        assertThat(times).isEqualTo(1)
        server.enqueue(MockResponse(code = 204))
        assertThat(advice.change("hardcover", SourceChange(token = "the same as before"))).isTrue()
        assertThat(times).isEqualTo(1)
        counting.cancelAndJoin()
    }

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
    fun `what each site said is asked for, and once more when the reader wants it`() = runTest {
        server.enqueue(MockResponse(body = sample("sites")))
        val said = advice.sites(BookName("The Academy", "Nathan Hystad"), again = true)!!
        assertThat(said.sites.first().reply).isEqualTo(Sites.Reply.Unrated)
        val asked = Json.decodeFromString<SitesAsked>(server.takeRequest().body!!.utf8())
        assertThat(asked).isEqualTo(Json.decodeFromString<SitesAsked>(sample("sites.request")))
    }

    @Test
    fun `it tells when the reader has to sign in again`() = runTest {
        val advice = advice
        assertThat(advice.shut.first()).isNull()
        server.enqueue(MockResponse(code = 401))
        assertThat(advice.scoresNow(listOf(BookName("Emma", "Jane Austen")), look = true)).isNull()
        assertThat(advice.shut.first()?.id).isEqualTo("1")
        server.enqueue(MockResponse(body = """{"scores":[null]}"""))
        assertThat(advice.scoresNow(listOf(BookName("Emma", "Jane Austen")), look = true)).isNotNull()
        assertThat(advice.shut.first()).isNull()
    }

    /** The server refuses a whole question for one name that is longer than any real one. */
    @Test
    fun `an odd book is asked about without what is odd in it`() = runTest {
        val free = "free standardebooks j-j-connington/nemesis-at-raynham-parva"
        val odd = BookName("Nemesis", "J. J. Connington, ".repeat(100), isbn = "9780380809066, ".repeat(3), key = free)
        val asked = listOf<suspend () -> Unit>(
            { advice.score(odd).toList() },
            { advice.about(odd).toList() },
            { advice.scores(listOf(odd)).toList() },
            { advice.offers(OffersAsked(odd, "GB")).toList() },
            { advice.match(listOf(odd)) }
        )
        asked.forEach { ask ->
            server.enqueue(MockResponse(code = 500))
            ask()
            val request = server.takeRequest()
            val sent = request.body!!.utf8()
            assertWithMessage(request.url.encodedPath).that(sent).contains("Nemesis")
            listOf("standardebooks", "9780380809066", "J. J. Connington, ".repeat(30)).forEach {
                assertWithMessage(request.url.encodedPath).that(sent).doesNotContain(it)
            }
        }
    }

    @Test
    fun `a text longer than the server takes is cut`() = runTest {
        val long = "long ".repeat(200)
        val asked = listOf<Triple<suspend () -> Unit, String, Int>>(
            Triple({ advice.search(long, "GB", emptyList()).toList() }, "text", 200),
            Triple({ advice.best(BestAsked(genre = long)).toList() }, "genre", 100),
            Triple({ advice.authors(long).toList() }, "genre", 100),
            Triple({ advice.author(long).toList() }, "name", 300),
            Triple({ advice.series(long, long).toList() }, "author", 300),
            Triple({ advice.series(long, long).toList() }, "name", 300)
        )
        asked.forEach { (ask, name, most) ->
            server.enqueue(MockResponse(code = 500))
            ask()
            assertWithMessage(name).that(server.takeRequest().url.queryParameter(name)!!.length).isAtMost(most)
        }
    }

    @Test
    fun `waits for a server that waits for slow sites`() = runTest {
        val hasty = OkHttpClient().newBuilder().readTimeout(Duration.ofMillis(50)).build()
        val advice = HttpAdvice(Ours(), database.answers(), hasty, clock)
        val slow = MockResponse.Builder().body(sample("search")).headersDelay(300, TimeUnit.MILLISECONDS)
        server.enqueue(slow.build())
        assertThat(advice.search("пелевин", "GB", emptyList()).toList()).hasSize(1)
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
    fun `what wasn't asked for three months isn't kept`() = runTest {
        suspend fun ask(text: String) = advice.search(text, "GB", emptyList()).toList()
        repeat(3) { server.enqueue(MockResponse(body = sample("search"))) }
        ask("пелевин")
        day = 60
        ask("булгаков")
        day = 100
        ask("толстой")
        repeat(2) { server.enqueue(MockResponse(code = 500)) }
        assertThat(ask("пелевин")).isEmpty()
        assertThat(ask("булгаков").single().old).isTrue()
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
        assertThat(advice.match(names(1))).isNull()
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `a question nobody waits for any more holds nothing up`() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().headersDelay(5, TimeUnit.SECONDS).build())
        val left = launch(Dispatchers.Default) { advice.search("пеле", "GB", emptyList()).toList() }
        withContext(Dispatchers.IO) { server.takeRequest() }
        assertThat(measureTimeMillis { left.cancelAndJoin() }).isLessThan(2_000)
    }

    private fun names(count: Int) = List(count) { BookName("Book $it", "Ann") }

    /** Answers each question as our server does: as many answers as books, and none to too many at once. */
    private fun answerAsMany(answer: (String) -> String, name: String) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val asked = Json { ignoreUnknownKeys = true }.decodeFromString<MatchAsked>(request.body!!.utf8()).books
                if (asked.size > 2_000) return MockResponse(code = 400)
                return MockResponse(body = """{"$name":[${asked.joinToString { answer(it.title) }}]}""")
            }
        }
    }

    @Test
    fun `more books than the server takes at once are asked about in parts, and stay in order`() = runTest {
        val all = names(4_100)
        answerAsMany({ """{"key":"$it","score":4.0,"ratings":1}""" }, "scores")
        val told = advice.scores(all).toList().last()
        assertThat(told.what.scores.map { it?.key }).isEqualTo(all.map { it.title })
        assertThat(told.old).isFalse()
        assertThat(server.requestCount).isEqualTo(3)
        assertThat(advice.scores(all).first().old).isTrue()

        // What is asked for now isn't kept: the books keep their scores.
        assertThat(advice.scoresNow(all, look = false)!!.scores.map { it?.key }).isEqualTo(all.map { it.title })

        answerAsMany({ """{"book":{"key":"$it","title":"$it","author":"Ann"},"sure":true}""" }, "matches")
        assertThat(advice.match(all)!!.matches.map { it.book?.key }).isEqualTo(all.map { it.title })
    }

    @Test
    fun `it is told which books of all are still being looked up`() = runTest {
        repeat(2) { server.enqueue(MockResponse(body = """{"scores":[null,null],"looking":[1],"settled":[0]}""")) }
        val told = advice.scoresNow(names(2_001), look = true)!!
        assertThat(told.looking).containsExactly(1, 2_001)
        assertThat(told.settled).containsExactly(0, 2_000)
        assertThat(server.takeRequest().body!!.utf8()).contains(""""books":[""")
        server.enqueue(MockResponse(code = 500))
        assertThat(advice.scoresNow(names(1), look = false)).isNull()
        val _ = server.takeRequest()
        assertThat(server.takeRequest().body!!.utf8()).contains(""""look":false""")
    }

    @Test
    fun `when one part gets no answer there is none, so that no book gets that of another`() = runTest {
        server.enqueue(MockResponse(body = """{"matches":[]}"""))
        server.enqueue(MockResponse(code = 500))
        assertThat(advice.match(names(2_001))).isNull()
    }

    @Test
    fun `a copy goes to our server as it is, and comes back`() = runTest {
        val copy = HttpServerCopy(Ours(), OkHttpClient())
        val bytes = ByteArray(200_001) { (it * 31).toByte() }
        server.enqueue(MockResponse(code = 204))
        assertThat(copy.keep(9, replacing = true) { bytes.inputStream() }).isTrue()
        val sent = server.takeRequest()
        assertThat("${sent.method} ${sent.url.encodedPath}").isEqualTo("PUT /api/v1/bookduet/backup")
        assertThat(sent.headers["Authorization"]).isEqualTo("Bearer x")
        val told = Json.decodeFromString<BackupSent>(sent.body!!.utf8())
        assertThat(told.at to told.replacing).isEqualTo(9L to true)
        server.enqueue(MockResponse(body = Json.encodeToString(Backup(told.at, told.body))))
        val back = copy.kept() as Kept.Copy
        assertThat(back.at).isEqualTo(9)
        assertThat(back.bytes.contentEquals(bytes)).isTrue()
    }

    @Test
    fun `a server without a copy says so, and one that gives no answer isn't taken for it`() = runTest {
        val copy = HttpServerCopy(Ours(), OkHttpClient())
        listOf(MockResponse(code = 404), MockResponse(code = 204), MockResponse(body = "null")).forEach {
            server.enqueue(it)
            assertThat(copy.kept()).isEqualTo(Kept.None)
        }
        listOf(MockResponse(code = 500), MockResponse(code = 401), MockResponse(body = "<html>")).forEach {
            server.enqueue(it)
            assertThat(copy.kept()).isNull()
        }
        server.enqueue(MockResponse(body = sample("backup")))
        assertThat((copy.kept() as Kept.Copy).at).isEqualTo(1798081800000)
        server.enqueue(MockResponse(code = 413))
        assertThat(copy.keep(9, replacing = false) { ByteArray(3).inputStream() }).isFalse()
        connected = false
        assertThat(copy.kept()).isNull()
        assertThat(copy.keep(9, replacing = false) { ByteArray(3).inputStream() }).isFalse()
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
