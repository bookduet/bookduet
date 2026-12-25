// These are tests, though they are in no folder of tests.
@file:Suppress("FunctionNaming", "MagicNumber")

package org.bookduet.testing

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.bookduet.sources.Login
import org.bookduet.sources.Opened
import org.bookduet.sources.Secrets
import org.bookduet.sources.Signing
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceKind.Answers
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What every kind of server must do, tried against recorded answers from the folder of the test's resources with the
 * name of the kind. [liveServer] tries a real one, when the environment says where it is.
 */
@RunWith(RobolectricTestRunner::class)
abstract class KindTest {

    @get:Rule
    val server = Recorded()
    protected val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    protected val http = OkHttpClient().newBuilder().addInterceptor(Signing()).build()
    protected val secrets = MemorySecrets()
    protected val address get() = server.server.url("/books").toString()
    protected abstract val kind: SourceKind

    @After
    fun close() = database.close()

    protected fun recorded(name: String) = javaClass.getResource("/${kind.id}/$name")!!.readText()

    protected fun connect(
        way: Way = Way.Password,
        to: String = address,
        user: String? = "reader",
        key: String = "secret"
    ) = runBlocking { kind.connect(Answers(way, to, user = user, password = key, apiKey = key)) }

    protected fun open(
        way: Way = Way.Password,
        to: String = address,
        user: String? = "reader",
        key: String = "secret"
    ) = runBlocking {
        val connection = connect(way, to, user, key)
        secrets.keep(Id, connection.secrets)
        val connected = with(
            connection
        ) { Connected(Id, kind.id, name, this.address, this.user, options, addedAt = 1) }
        database.connections().put(connected)
        kind.open(connected, connection.secrets)
    }

    protected fun Source.all(): List<FoundBook> = runBlocking { books().toList().flatten() }

    /** The bytes at [address], asked for as the app does. */
    protected fun Source.fetch(address: String): ByteArray =
        http.newCall(Request.Builder().url(address).tag(Login::class.java, login).build()).execute().use {
            assertThat(it.code).isEqualTo(200)
            it.body.bytes()
        }

    @Test
    fun `a page, another server and no server are told apart`() = runBlocking<Unit> {
        fun problem(): SourceProblem = assertThrows(SourceProblem::class.java) { connect() }
        assertThat(kind.isAt(address)).isFalse()
        assertThat(problem()::class).isAnyOf(SourceProblem.NotFound::class, SourceProblem.OtherServer::class)
        server.answer("", "<!DOCTYPE html><html><body>Hello</body></html>")
        assertThat(kind.isAt(address)).isFalse()
        assertThat(problem()).isInstanceOf(SourceProblem.OtherServer::class.java)
        server.answer("", """{"app": "another"}""")
        assertThat(kind.isAt(address)).isFalse()
        assertThat(problem()).isInstanceOf(SourceProblem.OtherServer::class.java)
        server.server.close()
        assertThat(kind.isAt(address)).isFalse()
        assertThat(problem()).isInstanceOf(SourceProblem.Unreachable::class.java)
    }

    /** With LIVE_<KIND> the address, LIVE_USER and LIVE_PASSWORD, or LIVE_KEY. */
    @Test
    fun liveServer() = runBlocking<Unit> {
        val to = System.getenv("LIVE_${kind.id.uppercase()}")
        assumeNotNull(to)
        assertThat(kind.isAt(to!!)).isTrue()
        val key = System.getenv("LIVE_KEY")
        val user = System.getenv("LIVE_USER")
        if (key == null && user != null) {
            assertThrows(SourceProblem.WrongLogin::class.java) { connect(to = to, user = user, key = "wrong") }
        }
        val password = System.getenv("LIVE_PASSWORD").orEmpty()
        val source = open(if (key == null) Way.Password else Way.ApiKey, to, user, key ?: password)
        val books = source.all()
        println("${books.size} books, ${source.libraries?.all()}")
        books.forEach { book ->
            println("  $book")
            book.cover?.let { assertThat(source.fetch(it)).isNotEmpty() }
            book.files.forEach { file ->
                source.open(Copy(work = 1, source = Id, key = book.key, format = file.format)).addresses().forEach {
                    assertThat(source.fetch(it)).isNotEmpty()
                }
            }
        }
        source.changes?.run { assertThat(state()).isEqualTo(state()) }
        liveSync(source, books)
    }

    protected open suspend fun liveSync(source: Source, books: List<FoundBook>) {
        val sync = source.sync ?: return
        books.forEach { book ->
            val kind = if (book.files.any { it.format in Texts }) PlaceKind.Text else PlaceKind.Audio
            val at = if (kind == PlaceKind.Text) "epubcfi(/6/4!/4/2)" else "15000"
            sync.send(book.key, Place(1, "live", kind, 0.5, at, page = 1, seenAt = System.currentTimeMillis()))
            println("  ${book.title}: ${sync.places(book.key)}")
            assertThat(sync.places(book.key).map { it.kind }).contains(kind)
        }
    }

    protected fun Opened.addresses(): List<String> = when (this) {
        is Opened.Here -> emptyList()
        is Opened.There -> listOf(address.toString())
        is Opened.Parts -> parts.flatMap { it.from.addresses() }
    }

    class MemorySecrets : Secrets {
        private val all = ConcurrentHashMap<String, Map<String, String>>()

        override suspend fun of(source: String) = all[source].orEmpty()

        override suspend fun keep(source: String, secrets: Map<String, String>) = all.set(source, secrets)

        override suspend fun forget(source: String) {
            all -= source
        }
    }

    protected companion object {
        const val Id = "source"
        private val Texts = setOf("epub", "fb2", "pdf", "cbz")
    }
}
