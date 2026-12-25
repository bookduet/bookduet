package org.bookduet.sources

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Refused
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
    private val secrets = MemorySecrets()
    private val one = Kind("one")
    private val two = Kind("two", at = "http://two")
    private val sources =
        ConnectedSources(setOf(one, two), database.connections(), database.books(), secrets, clock)

    @After
    fun close() = database.close()

    private fun answers(address: String = "http://one") =
        SourceKind.Answers(SourceKind.Way.Password, address, user = "me", password = "secret")

    @Test
    fun `a password is kept apart from the database, and the source gets it`() = runTest {
        val connected = sources.connect("one", answers())
        assertThat(connected.toString()).doesNotContain("secret")
        assertThat(secrets.of(connected.id)).containsExactly("password", "secret")
        sources.source(connected.id)
        assertThat(one.opened.single().second).containsExactly("password", "secret")
    }

    @Test
    fun `a check adds what is new and drops what is gone`() = runTest {
        val id = sources.connect("one", answers()).id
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
        sources.connect("one", answers())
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
            kotlinx.coroutines.runBlocking { sources.connect("one", answers("http://two")) }
        }
        assertThat(problem.kind).isEqualTo("two")
        assertThat(sources.connected.first()).isEmpty()
    }

    @Test
    fun `a changed password opens the source anew under the same name`() = runTest {
        val id = sources.connect("one", answers()).id
        sources.source(id)
        sources.connect("one", answers().copy(password = "other"), change = id)
        sources.source(id)
        assertThat(one.opened.last().second).containsExactly("password", "other")
        assertThat(sources.connected.first()).hasSize(1)
    }

    @Test
    fun `a source that is removed takes its books, files and password`() = runTest {
        val id = sources.connect("one", answers()).id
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
    fun `what the reader changes while a source is asked stays changed`() = runTest {
        val id = sources.connect("one", answers()).id
        one.has = listOf(book("1", "War"))
        one.meanwhile = { database.connections().setOptions(id, "new") }
        sources.check(id)
        assertThat(connected().options).isEqualTo("new")
        assertThat(connected().checkedAt).isEqualTo(now)

        one.meanwhile = { sources.remove(id) }
        sources.check(id)
        assertThat(sources.connected.first()).isEmpty()
        assertThat(database.books().count()).isEqualTo(0)
    }

    @Test
    fun `a source is asked once at a time, and says while it is`() = runTest {
        val id = sources.connect("one", answers()).id
        val seen = mutableListOf<Set<String>>()
        var asked = 0
        var most = 0
        one.meanwhile = {
            most = maxOf(most, ++asked)
            seen += sources.checking.first()
            kotlinx.coroutines.yield()
            asked--
        }
        val both = List(2) { launch { sources.check(id) } }
        both.joinAll()
        assertThat(most).isEqualTo(1)
        assertThat(seen).containsExactly(setOf(id), setOf(id))
        assertThat(sources.checking.first()).isEmpty()
    }

    @Test
    fun `what can't be opened stays listed during a check`() = runTest {
        val id = sources.connect("one", answers()).id
        one.refused = listOf(Refused(id, "x", "x.azw", Refused.Why.ProtectedByAmazon))
        sources.check()
        var listed = 0
        one.atRefused = { listed = database.connections().refused().first().size }
        sources.check()
        assertThat(listed).isEqualTo(1)
    }

    private suspend fun connected() = sources.connected.first().single()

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

    private class Kind(override val id: String, val at: String? = null) : SourceKind {
        override val shown = SourceKind.Shown(0, 0, 0)
        override val signIn = null
        val opened = mutableListOf<Pair<Connected, Map<String, String>>>()
        var has = emptyList<FoundBook>()
        var refused = emptyList<Refused>()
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

        override suspend fun isAt(address: String) = address == at

        override fun open(connected: Connected, secrets: Map<String, String>): Source {
            opened += connected to secrets
            return object : Source {
                override fun books(): Flow<List<FoundBook>> = flow {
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
