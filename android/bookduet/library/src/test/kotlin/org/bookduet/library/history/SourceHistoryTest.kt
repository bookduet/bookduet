package org.bookduet.library.history

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.bookduet.sources.ConnectedSources
import org.bookduet.sources.Finish
import org.bookduet.sources.FreeLibraries
import org.bookduet.sources.FreeLibrary
import org.bookduet.sources.Opened
import org.bookduet.sources.Reach
import org.bookduet.sources.RemotePlace
import org.bookduet.sources.Secrets
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sync
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SourceHistoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val clock = Clock.fixed(Instant.ofEpochMilli(1_797_000_000_000), ZoneOffset.UTC)
    private val books = database.pastBooks()
    private var answers = true

    /** Tells a place in the book called "far", that the one called "finished" is, and nothing of the others. */
    private inner class Server : Source, Sync, SourceKind {
        override val id = "server"
        override val shown = SourceKind.Shown(0, 0, 0)
        override val signIn = null
        override val sync = this
        override suspend fun connect(answers: SourceKind.Answers) = error("unused")
        override fun open(connected: Connected, secrets: Map<String, String>) = this
        override fun books(): Flow<List<FoundBook>> = flowOf(emptyList())
        override suspend fun open(copy: Copy): Opened = error("unused")
        override suspend fun send(key: String, place: Place) = Unit
        override suspend fun finished(key: String) = Finish(1_700_000_000_000, 1).takeIf { key == "finished" }
        override suspend fun places(key: String): List<RemotePlace> {
            if (!answers) throw SourceProblem.Unreachable("server", null)
            return listOf(RemotePlace("tablet", null, PlaceKind.Audio, 0.99, null, null, 1_700_000_000_000))
                .filter { key == "far" }
        }
    }

    private object NoSecrets : Secrets {
        override suspend fun of(source: String) = emptyMap<String, String>()
        override suspend fun keep(source: String, secrets: Map<String, String>) = Unit
        override suspend fun forget(source: String) = Unit
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val reach: Reach = Reach(OkHttpClient(), database.connections(), NoSecrets, lazy { sources })
    private object Free : FreeLibrary("free", android.R.string.ok, 0, 0, place = 1) {
        override val picturesAt = "free.example"
        override suspend fun open(copy: Copy): Opened = error("unused")
        override suspend fun find(text: String, language: String?, audio: Boolean?, limit: Int) = emptyList<FoundBook>()
    }

    private val sources: ConnectedSources = ConnectedSources(
        setOf(Server(), Free),
        database.connections(),
        FreeLibraries(setOf(Free), database.settings(), context),
        database.books(),
        database.answers(),
        NoSecrets,
        reach,
        clock,
        scope
    )
    private val histories = Histories(emptySet(), database.imports(), books, database.copying(), context, clock)
    private val history = SourceHistory(sources, books, histories, clock)

    @After
    fun close() {
        scope.cancel()
        database.close()
    }

    private suspend fun connect(id: String, kind: String, vararg keys: String) {
        database.connections().put(Connected(id, kind, "My $id", addedAt = 1))
        database.books().add(id, keys.map { FoundBook(it, "Title $it", "A", listOf(FoundFile("epub"))) }, 1)
    }

    private suspend fun found() = books.all(history.bring()).associate { it.title to (it.finished to it.opened) }

    @Test
    fun `a server tells how far one is, and the phone what it knows of the others`() = runTest {
        connect("one", "server", "far", "never")
        connect("two", "a kind of another version", "read", "unread")
        val read = database.books().search("read").first { it.title == "Title read" }.id
        database.readings().put(Reading(read, 0.4))
        assertThat(found()).containsExactly("Title far", true to true, "Title read", false to true)
    }

    @Test
    fun `a server tells when a book was finished, however far its place is`() = runTest {
        connect("one", "server", "finished")
        val book = books.all(history.bring()).single()
        assertThat(book.finished).isTrue()
        assertThat(book.finishedAt).isEqualTo(Instant.parse("2023-11-14T12:00:00Z").toEpochMilli())
    }

    @Test
    fun `a free library isn't a place to bring reading from`() = runTest {
        connect("home", "server")
        assertThat(sources.connected.first().map { it.kind }).containsExactly("server", "free")
        assertThat(history.names.first()).hasSize(1)
    }

    @Test
    fun `without an answer the phone's own memory is enough`() = runTest {
        connect("one", "server", "far")
        answers = false
        assertThat(runCatching { history.bring() }.exceptionOrNull()).isInstanceOf(HistoryProblem.Empty::class.java)
        database.readings().put(Reading(database.books().search("far").first().id, 1.0, finishedAt = 5))
        assertThat(found()).containsExactly("Title far", true to true)
    }
}
