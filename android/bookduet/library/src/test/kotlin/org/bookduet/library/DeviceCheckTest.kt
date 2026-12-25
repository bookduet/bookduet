package org.bookduet.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.sources.Opened
import org.bookduet.sources.RemotePlace
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.sources.Sync
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DeviceCheckTest {
    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val books = database.books()
    private var answer: () -> List<RemotePlace> = { emptyList() }

    private val server = object : Source {
        override fun books(): Flow<List<FoundBook>> = emptyFlow()

        override suspend fun open(copy: Copy): Opened = throw SourceProblem.NotFound()

        override val sync = object : Sync {
            override suspend fun places(key: String) = answer()

            override suspend fun send(key: String, place: Place) = Unit
        }
    }
    private val sources = object : Sources {
        override val kinds = emptySet<SourceKind>()
        override val connected = emptyFlow<List<Connected>>()

        override suspend fun source(id: String) = server.takeIf { id == "server" }

        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("not asked")

        override suspend fun check(id: String?) = Unit

        override suspend fun remove(id: String) = Unit
    }
    private val devices = DeviceCheck(
        sources,
        books,
        database.places(),
        database.answers(),
        database.nexts(),
        Clock.fixed(Instant.ofEpochMilli(5_000), ZoneOffset.UTC)
    )

    @After
    fun close() = database.close()

    private suspend fun add(source: String) =
        books.add(source, listOf(FoundBook("1", "War", "Leo", listOf(FoundFile("epub")))), now = 1)

    @Test
    fun `where the other devices are is kept, and when it was asked`() = runTest {
        add("server")
        answer = { listOf(RemotePlace("tablet", "Tablet", PlaceKind.Text, 0.4, "x", 12, 3_000)) }
        assertThat(devices.check(1)).isTrue()
        val place = database.places().of(1).first().single()
        assertThat(place.deviceName to place.fraction).isEqualTo("Tablet" to 0.4)
        assertThat(devices.checkedAt(1).first()).isEqualTo(5_000)
    }

    @Test
    fun `this phone's own place isn't taken from the server`() = runTest {
        add("server")
        answer = { listOf(RemotePlace(Place.ThisDevice, null, PlaceKind.Text, 0.1, "x", 1, 3_000)) }
        devices.check(1)
        assertThat(database.places().of(1).first()).isEmpty()
    }

    @Test
    fun `without an answer nothing says it was checked`() = runTest {
        add("server")
        answer = { throw SourceProblem.NotFound() }
        assertThat(devices.check(1)).isFalse()
        assertThat(devices.checkedAt(1).first()).isNull()
    }

    @Test
    fun `a book that no server has isn't asked about`() = runTest {
        add("folder")
        assertThat(devices.check(1)).isFalse()
    }
}
