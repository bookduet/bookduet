package org.bookduet.screen.book

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.lang.reflect.Proxy
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.bookduet.library.Country
import org.bookduet.library.NextReads
import org.bookduet.library.Progress
import org.bookduet.library.RoomShelf
import org.bookduet.library.Settings
import org.bookduet.library.sync.SyncParts
import org.bookduet.library.sync.Syncing
import org.bookduet.nav.BookRef
import org.bookduet.ratings.KeptScores
import org.bookduet.sources.ServerClocks
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Reading
import org.bookduet.store.Taste
import org.bookduet.store.Tastes
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SlowPartsTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val scope = CoroutineScope(SupervisorJob())

    // The test itself keeps the main thread busy.
    @Before
    fun elsewhere() = Dispatchers.setMain(Dispatchers.Default)

    @After
    fun close() {
        scope.cancel()
        database.close()
        Dispatchers.resetMain()
    }

    /** Working out close books looks at the reader's tastes, and here it waits for them for ever. */
    private val next = NextReads(
        database.nexts(),
        object : Tastes by database.tastes() {
            override fun all() = flow<List<Taste>> { awaitCancellation() }
        }
    )

    /** A server and sources that say nothing. */
    private inline fun <reified T : Any> silent(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> emptyFlow<Any>() } as T

    private val clock = Clock.systemUTC()
    private val parts = BookParts(
        RoomShelf(database.books(), database.readings()),
        silent(),
        database.places(),
        database.sittings(),
        database.savings(),
        silent(),
        clock,
        silent()
    )
    private fun syncing() = Syncing(
        SyncParts(
            silent(),
            silent(),
            ServerClocks(),
            silent(),
            database.books(),
            database.nexts(),
            database.answers(),
            database.exchanges()
        ),
        Progress(database.books(), database.readings(), database.places(), database.sittings(), clock),
        Settings(database.settings()),
        {},
        clock,
        scope
    )

    private val more = BookAdvice(
        silent(),
        next,
        silent(),
        KeptScores(silent(), database.books(), clock, scope),
        silent(),
        emptySet(),
        syncing(),
        Country(Settings(database.settings()), ApplicationProvider.getApplicationContext())
    )

    private suspend fun emma(): Long {
        database.books().add("s", listOf(FoundBook("1", "Emma", "Jane Austen", listOf(FoundFile("epub")))), now = 1)
        return database.books().search("Emma").single().id.also {
            database.readings().put(Reading(it, fraction = 1.0, finishedAt = 1))
        }
    }

    @Test
    fun `what the phone knows of a book is there before the ones like it are worked out`() = runBlocking {
        val about = AboutViewModel(parts, more, database.others(), BookRef.Yours(emma()))
        assertThat(withTimeout(5_000) { about.state.first { it != null } }?.title).isEqualTo("Emma")
    }

    @Test
    fun `a finished book is there before the next one is worked out`() = runBlocking {
        val finished = FinishedViewModel(parts, more, emma())
        assertThat(withTimeout(5_000) { finished.state.first { it != null } }?.book?.work?.title).isEqualTo("Emma")
    }
}
