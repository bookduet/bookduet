package org.bookduet.sources

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Import
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Past
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading
import org.bookduet.store.Refused
import org.bookduet.store.Sitting
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ConnectedSourcesTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private var now = 1_000L
    private val clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId) = this
        override fun instant(): Instant = Instant.ofEpochMilli(now)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val secrets = MemorySecrets()
    private val one = Kind("one")
    private val two = Kind("two", at = "http://two")
    private val library = Library()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val free = FreeLibraries(setOf(one, two, library), database.settings(), context)
    private var signature: String? = null
    private val http = OkHttpClient().newBuilder().addInterceptor { chain ->
        // Every address in these tests is there.
        signature = chain.request().header("Authorization")
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").build()
    }.build()
    private val reach: Reach = Reach(http, database.connections(), secrets, lazy { sources })
    private val sources: ConnectedSources = ConnectedSources(
        setOf(one, two, library),
        database.connections(),
        free,
        database.books(),
        database.answers(),
        secrets,
        reach,
        clock,
        scope
    )

    @After
    fun close() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        database.close()
    }

    private fun answers(address: String = "http://one") =
        SourceKind.Answers(SourceKind.Way.Password, address, user = "me", password = "secret")

    @Test
    fun `a password is kept apart from the database, and the source gets it`() = runTest {
        val connected = connect("one", answers())
        assertThat(connected.toString()).doesNotContain("secret")
        assertThat(secrets.of(connected.id)).containsExactly("password", "secret")
        sources.source(connected.id)
        assertThat(one.opened.single().second).containsExactly("password", "secret")
    }

    @Test
    fun `a check adds what is new and drops what is gone`() = runTest {
        val id = connect("one", answers()).id
        one.has = listOf(book("1", "War"), book("2", "Peace"))
        sources.check()
        one.has = listOf(book("2", "Peace"), book("3", "Rest"))
        sources.check(id)
        assertThat(
            listOf("War", "Peace", "Rest").map { database.books().search(it).size }
        ).containsExactly(0, 1, 1).inOrder()
        assertThat(connected().checkedAt).isEqualTo(now)
    }

    @Test
    fun `a check that breaks off drops nothing and says what went wrong`() = runTest {
        connect("one", answers())
        one.has = listOf(book("1", "War"), book("2", "Peace"))
        sources.check()
        now++
        one.has = listOf(book("1", "War"))
        one.breaks = SourceProblem.WrongLogin()
        sources.check()
        assertThat(database.books().count()).isEqualTo(2)
        assertThat(connected().problem).isEqualTo("wrong login")
        one.breaks = null
        sources.check()
        assertThat(connected().problem).isNull()
        assertThat(database.books().count()).isEqualTo(1)
    }

    @Test
    fun `a server of another kind is recognised`() = runTest {
        one.refuses = SourceProblem.OtherServer(null)
        val problem = assertThrows(SourceProblem.OtherServer::class.java) {
            runBlocking { connect("one", answers("http://two")) }
        }
        assertThat(problem.kind).isEqualTo("two")
        assertThat(connected.first()).isEmpty()
    }

    @Test
    fun `a changed password opens the source anew under the same name`() = runTest {
        val id = connect("one", answers()).id
        sources.source(id)
        connect("one", answers().copy(password = "other"), change = id)
        sources.source(id)
        assertThat(one.opened.last().second).containsExactly("password", "other")
        assertThat(connected.first()).hasSize(1)
        assertThat(connected().addedAt).isEqualTo(1_000L)
    }

    @Test
    fun `another account is told all that the reader did, and only that`() = runTest {
        val id = connect("one", answers()).id
        one.has = listOf(book("1", "War"))
        sources.check(id)
        val war = database.books().search("War").single().id
        val mark = Mark("m", war, MarkKind.Highlight, at = "x", fraction = 0.1, madeAt = 1, sent = true)
        database.marks().put(mark)
        database.places().put(Place(war, Place.ThisDevice, PlaceKind.Text, 0.1, "x", seenAt = 1, sent = true))
        database.sittings().put(Sitting("s", war, PlaceKind.Text, 1, 2, 1, sent = true))
        suspend fun news() = with(database.exchanges()) {
            listOf(marks(war).single().sent, places(war).single().sent, sittings(war).isEmpty())
        }
        connect("one", answers().copy(password = "new"), change = id)
        assertThat(news()).containsExactly(true, true, true)
        connect("one", answers().copy(user = "somebody"), change = id)
        assertThat(news()).containsExactly(false, false, false)
        database.marks().put(mark)
        connect("one", answers("http://two").copy(user = "somebody"), change = id)
        assertThat(news().first()).isFalse()
    }

    @Test
    fun `a server that comes later is told what those before it know already`() = runTest {
        val id = connect("one", answers()).id
        one.has = listOf(book("1", "War"))
        sources.check(id)
        val war = database.books().search("War").single().id
        val place = Place(war, Place.ThisDevice, PlaceKind.Text, 0.1, "x", seenAt = 1, sent = true)
        database.places().put(place)
        database.marks().put(Mark("m", war, MarkKind.Highlight, at = "x", fraction = 0.1, madeAt = 1, sent = true))
        database.readings().put(Reading(war, 1.0, finishedAt = 5))
        suspend fun news() = with(database.exchanges()) {
            listOf(!marks(war).single().sent, !places(war).single().sent, war in allFinishesSaid())
        }
        two.breaks = SourceProblem.Broken("busy")
        two.keepsPlaces = true
        val later = connect("two", answers("http://two")).id
        sources.check(later)
        assertThat(news()).containsExactly(false, false, false)
        two.breaks = null
        sources.check(later)
        assertThat(news()).containsExactly(true, true, true)
        // Once is enough.
        database.places().put(place)
        sources.check(later)
        assertThat(news()[1]).isFalse()
    }

    @Test
    fun `another account is told what the reader finished, but not what only a history told`() = runTest {
        val id = connect("one", answers()).id
        one.has = listOf(book("1", "War"), book("2", "Emma"), book("3", "Peace"))
        sources.check(id)
        val (war, emma) = listOf("War", "Emma").map { database.books().search(it).single().id }
        listOf(war, emma).forEach { database.readings().put(Reading(it, 1.0, finishedAt = 5)) }
        val history = database.imports().start(Import(format = "x", from = "X", at = 1))
        database.imports().put(
            listOf(Past(import = history, title = "Emma", author = "A", work = emma, gaveTo = emma, gaveFinish = 5))
        )
        // Read a second time, and not told yet.
        val peace = Reading(database.books().search("Peace").single().id, 1.0, finishedAt = 5, finishSaidAt = 9)
        database.readings().put(peace)
        connect("one", answers().copy(user = "somebody"), change = id)
        assertThat(database.exchanges().allFinishesSaid()).containsExactly(war, peace.work)
        assertThat(database.exchanges().reading(peace.work)).isEqualTo(peace)
    }

    @Test
    fun `an address without a scheme is completed, and at home it may be without encryption`() = runTest {
        assertThat(connect("one", answers("home.example/x/")).address).isEqualTo("https://home.example/x")
        assertThrows(SourceProblem.NotAnAddress::class.java) {
            runBlocking { connect("one", answers("no address")) }
        }
    }

    @Test
    fun `details are kept with the secrets, and a header reaches the server`() = runTest {
        val details = SourceKind.ConnectionDetails(headers = mapOf("X-Access-Id" to "x"), atHome = "nas:80")
        val connected = connect("one", answers().copy(details = details))
        assertThat(connected.toString()).doesNotContain("nas")
        assertThat(detailsOf(secrets.of(connected.id))).isEqualTo(details)
        val asked = reach.http.newCall(Request.Builder().url("http://one/cover").build()).execute().request
        assertThat(asked.header("X-Access-Id")).isEqualTo("x")
        val elsewhere = reach.http.newCall(Request.Builder().url("http://two/cover").build()).execute().request
        assertThat(elsewhere.header("X-Access-Id")).isNull()
    }

    @Test
    fun `whatever is asked of a source's server is signed`() = runTest {
        connect("one", answers("http://one/books"))
        fun signed(address: String) =
            reach.http.newCall(Request.Builder().url(address).build()).execute().request.header("Authorization")
        assertThat(signed("http://one/books/cover/1")).isEqualTo("Bearer secret")
        assertThat(signed("http://one/other")).isNull()
    }

    @Test
    fun `signing in anew at the same address doesn't use the old login`() = runTest {
        connect("one", answers("http://one/books"))
        Web(reach.http, "http://one/books".toHttpUrl()).ask("POST", "login", "{}")
        assertThat(signature).isNull()
    }

    @Test
    fun `two checks at once ask the server once`() = runBlocking<Unit> {
        connect("one", answers())
        one.wait = CompletableDeferred()
        val both = listOf(async { sources.check() }, async { sources.check() })
        while (one.asked == 0) delay(1)
        one.wait!!.complete(Unit)
        both.awaitAll()
        assertThat(one.asked).isEqualTo(1)
        sources.check()
        assertThat(one.asked).isEqualTo(2)
    }

    @Test
    fun `what the reader chooses during a check begins it anew, for everyone who waits`() = runBlocking<Unit> {
        val id = connect("one", answers()).id
        one.has = listOf(book("1", "War"))
        one.wait = CompletableDeferred()
        val before = async { sources.check() }
        while (one.asked == 0) delay(1)
        database.connections().setOptions(id, "new")
        val after = async { sources.check() }
        while (one.asked == 1) delay(1)
        one.wait!!.complete(Unit)
        withTimeout(5_000) { awaitAll(before, after) }
        assertThat(one.asked).isEqualTo(2)
        assertThat(connected().options).isEqualTo("new")
        assertThat(connected().checkedAt).isEqualTo(now)
    }

    @Test
    fun `a source removed during a check stays removed`() = runBlocking<Unit> {
        val id = connect("one", answers()).id
        one.has = listOf(book("1", "War"))
        one.wait = CompletableDeferred()
        val check = async { sources.check() }
        while (one.asked == 0) delay(1)
        sources.remove(id)
        check.await()
        assertThat(connected.first()).isEmpty()
        assertThat(database.books().count()).isEqualTo(0)
    }

    @Test
    fun `a server that tells what changed is asked only for that`() = runTest {
        val id = connect("one", answers()).id
        one.has = listOf(book("1", "War"), book("2", "Peace"))
        one.changes = Changing("1")
        sources.check()
        sources.check()
        assertThat(one.asked).isEqualTo(1)
        now++
        one.changes = Changing("2", Changes.Changed(flowOf(listOf(book("3", "Rest"))), listOf("2", "3")))
        one.has = emptyList()
        sources.check()
        assertThat(one.asked).isEqualTo(1)
        assertThat(
            listOf("War", "Peace", "Rest").map { database.books().search(it).size }
        ).containsExactly(0, 1, 1).inOrder()
        // Other libraries are another question.
        now++
        database.connections().setOptions(id, "x")
        sources.check()
        assertThat(database.books().count()).isEqualTo(0)
    }

    @Test
    fun `what is new stays when the check breaks off, and nothing is taken for gone`() = runTest {
        connect("one", answers())
        one.has = listOf(book("1", "War"), book("2", "Peace"))
        one.changes = Changing("1")
        sources.check()
        now++
        val broken = flow {
            emit(listOf(book("3", "Rest")))
            throw SourceProblem.Unreachable("one", null)
        }
        one.changes = Changing("2", Changes.Changed(broken, listOf("3")))
        sources.check()
        val books = database.books()
        assertThat(listOf("War", "Peace", "Rest").map { books.search(it).size }).containsExactly(1, 1, 1)
        // The next check asks again, as if this one had never been.
        now++
        one.changes = Changing("2", Changes.Changed(flowOf(emptyList()), listOf("2", "3")))
        sources.check()
        assertThat(listOf("War", "Peace", "Rest").map { books.search(it).size }).containsExactly(0, 1, 1).inOrder()
    }

    @Test
    fun `a library that is shown again brings its books back`() = runTest {
        val id = connect("one", answers()).id
        suspend fun choose(options: String?, vararg books: FoundBook) {
            database.connections().setOptions(id, options)
            one.has = books.toList()
            one.changes = Changing("the same", Changes.Changed(flowOf(emptyList()), books.map { it.key }))
            now++
            sources.check()
        }
        choose(null, book("1", "War"), book("2", "Peace"))
        choose("2", book("1", "War"))
        assertThat(database.books().count()).isEqualTo(1)
        choose(null, book("1", "War"), book("2", "Peace"))
        assertThat(database.books().count()).isEqualTo(2)
    }

    @Test
    fun `at another address the source is read anew`() = runTest {
        val id = connect("one", answers()).id
        database.connections().setOptions(id, "hidden there")
        one.has = listOf(book("1", "War"), book("2", "Peace"))
        one.changes = Changing("a")
        sources.check()
        database.books().run { setSaved(copies(search("Peace").single().id).single().id, "/peace") }
        now++
        // It has other books by the same keys, and nothing changed lately.
        one.has = listOf(book("1", "War"), book("2", "Rest"))
        one.changes = Changing("a", Changes.Changed(flowOf(emptyList()), listOf("1", "2")))
        connect("one", answers("http://elsewhere"), change = id)
        assertThat(connected().options).isNull()
        val books = database.books()
        val rest = books.search("Rest").single()
        assertThat(books.copies(rest.id).single().saved).isNull()
        // What was downloaded is still what it was.
        assertThat(books.copies(books.search("Peace").single().id).single().saved).isEqualTo("/peace")
        assertThat(books.count()).isEqualTo(3)
    }

    private class Changing(val state: String, val changed: Changes.Changed? = null) : Changes {
        override suspend fun state() = state
        override suspend fun since(before: String) = changed
    }

    @Test
    fun `a source that is removed takes its books, files and password`() = runTest {
        val id = connect("one", answers()).id
        one.has = listOf(book("1", "War"))
        one.refused = listOf(Refused(id, "x", "x.azw", Refused.Why.ProtectedByAmazon))
        sources.check()
        assertThat(database.connections().refused().first()).hasSize(1)
        sources.remove(id)
        assertThat(database.books().count()).isEqualTo(0)
        assertThat(database.connections().refused().first()).isEmpty()
        assertThat(secrets.of(id)).isEmpty()
        assertThat(sources.source(id)).isNull()
    }

    @Test
    fun `a source says while it is asked`() = runTest {
        val id = connect("one", answers()).id
        var seen = emptySet<String>()
        one.meanwhile = { seen = sources.checking.first() }
        sources.check(id)
        assertThat(seen).containsExactly(id)
        assertThat(sources.checking.first()).isEmpty()
    }

    @Test
    fun `what can't be opened stays listed during a check`() = runTest {
        val id = connect("one", answers()).id
        one.refused = listOf(Refused(id, "x", "x.azw", Refused.Why.ProtectedByAmazon))
        sources.check()
        var listed = 0
        one.atRefused = { listed = database.connections().refused().first().size }
        sources.check()
        assertThat(listed).isEqualTo(1)
    }

    /** Connects, and lets the check that follows by itself come to its end. */
    private suspend fun connect(kind: String, answers: SourceKind.Answers, change: String? = null): Connected {
        val connected = sources.connect(kind, answers, change)
        scope.coroutineContext.job.children.forEach { it.join() }
        one.asked = 0
        return connected
    }

    private suspend fun connected() = connected.first().single()

    private val connected get() = database.connections().all()

    @Test
    fun `a free library is there by itself, until the reader turns it off`() = runTest {
        val shown = sources.connected.first().single()
        assertThat(shown.id).isEqualTo("library")
        assertThat(sources.source(shown.id)?.catalogue).isEqualTo(library)
        assertThat(free.all.first().map { it.kind to it.on }).containsExactly(library to true)
        database.books().add("library", listOf(book("1", "War")), 1)
        sources.check()
        free.turn("library", false)
        assertThat(sources.connected.first()).isEmpty()
        assertThat(free.all.first().single().on).isFalse()
        // Its book stays and opens.
        val copy = database.books().search("War").flatMap { database.books().copies(it.id) }.single()
        assertThat(sources.open(copy)).isEqualTo(Opened.Here("/1"))
        // Its cover is still asked for as it wants.
        val cover = sources.cover("https://pictures.library.example/1.jpg") as Opened.There
        assertThat(cover.headers["User-Agent"]).isEqualTo(FreeLibrary.AppName)
        assertThat(sources.cover("https://notlibrary.example/1.jpg")).isNull()
    }

    private class Library : FreeLibrary("library", android.R.string.ok, 0, 0, place = 1) {
        override val picturesAt = "library.example"

        override suspend fun open(copy: Copy) = Opened.Here("/${copy.key}")

        override suspend fun find(text: String, language: String?, audio: Boolean?, limit: Int) = emptyList<FoundBook>()
    }

    private fun book(key: String, title: String) = FoundBook(key, title, "Someone", listOf(FoundFile("epub")))

    private class MemorySecrets : Secrets {
        private val all = mutableMapOf<String, Map<String, String>>()
        override suspend fun of(source: String) = all[source].orEmpty()
        override suspend fun keep(source: String, secrets: Map<String, String>) = all.set(source, secrets)
        override suspend fun forget(source: String) {
            all -= source
        }
    }

    @Test
    fun `the source a cover belongs to says how to get it`() = runTest {
        sources.connect("two", answers("http://two"))
        sources.connect("one", answers())
        assertThat(sources.cover("http://one/cover/1")).isEqualTo(Opened.Here("/one"))
        assertThat(sources.cover("http://elsewhere/1")).isNull()
    }

    @Test
    fun `a source this version of the app doesn't know is left alone`() = runTest {
        database.connections().put(Connected("x", "later", "Later", addedAt = 0))
        sources.check()
        assertThat(sources.source("x")).isNull()
        sources.remove("x")
        assertThat(database.connections().all().first()).isEmpty()
    }

    private object NoPlaces : Sync {
        override suspend fun places(key: String) = emptyList<RemotePlace>()
        override suspend fun send(key: String, place: Place) = Unit
    }

    private class Kind(override val id: String, val at: String? = null) : SourceKind {
        override val shown = SourceKind.Shown(0, 0, 0)
        override val signIn = SourceKind.SignIn(address = 0, example = "", user = null, action = 0)
        val opened = mutableListOf<Pair<Connected, Map<String, String>>>()
        var has = emptyList<FoundBook>()
        var refused = emptyList<Refused>()
        var changes: Changes? = null
        var keepsPlaces = false
        var wait: CompletableDeferred<Unit>? = null
        var asked = 0
        var breaks: SourceProblem? = null
        var refuses: SourceProblem? = null
        var meanwhile: suspend () -> Unit = {}
        var atRefused: suspend () -> Unit = {}

        override suspend fun connect(answers: SourceKind.Answers): SourceKind.Connection {
            refuses?.let { throw it }
            return SourceKind.Connection(
                "Mine",
                answers.address,
                answers.user,
                secrets = mapOf("password" to answers.password.orEmpty())
            )
        }

        override suspend fun isAt(address: String) = address == "$at/"

        override fun open(connected: Connected, secrets: Map<String, String>): Source {
            opened += connected to secrets
            return object : Source {
                override val login = KeyLogin.bearer(secrets["password"].orEmpty())
                override val changes get() = this@Kind.changes
                override val sync = NoPlaces.takeIf { keepsPlaces }
                override fun books(): Flow<List<FoundBook>> = flow {
                    asked++
                    wait?.await()
                    meanwhile()
                    emit(has)
                    breaks?.let { throw it }
                }

                override suspend fun open(copy: Copy): Opened = Opened.Here("/${copy.key}")
                override suspend fun refused() = refused.also { atRefused() }

                override suspend fun cover(address: String) =
                    Opened.Here("/$id").takeIf { address.startsWith(connected.address.orEmpty()) }
            }
        }
    }
}
