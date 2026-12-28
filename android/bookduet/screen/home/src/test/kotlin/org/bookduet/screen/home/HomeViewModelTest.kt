package org.bookduet.screen.home

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.lang.reflect.Proxy
import java.time.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.bookduet.library.Aloud
import org.bookduet.library.Hearing
import org.bookduet.library.NextReads
import org.bookduet.library.Progress
import org.bookduet.library.RoomShelf
import org.bookduet.library.Settings
import org.bookduet.library.WhySilent
import org.bookduet.library.sync.SyncParts
import org.bookduet.library.sync.Syncing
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
class HomeViewModelTest {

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
        Progress(database.books(), database.readings(), database.places(), database.sittings(), Clock.systemUTC()),
        Settings(database.settings()),
        {},
        Clock.systemUTC(),
        scope
    )

    private var hears: (Long) -> Flow<Hearing> = { emptyFlow() }
    private val aloud = object : Aloud {
        override fun silence(work: Long) = emptyFlow<WhySilent?>()
        override fun of(work: Long, open: Long?) = hears(work)
    }

    private fun home(next: NextReads = this.next) = HomeViewModel(
        HomeParts(
            RoomShelf(database.books(), database.readings()),
            next,
            silent(),
            syncing(),
            KeptScores(silent(), database.books(), Clock.systemUTC(), scope),
            aloud
        ),
        flowOf(true)
    )

    @Test
    fun `the book to go on with is there before the close ones are worked out`() = runBlocking {
        database.books().add("s", listOf(FoundBook("1", "Emma", "Jane Austen", listOf(FoundFile("epub")))), now = 1)
        val emma = database.books().search("Emma").single()
        database.readings().put(Reading(emma.id, fraction = 0.3, openedAt = 1))
        database.books().setOpened(emma.id, 1)
        val shown = withTimeout(5_000) { home().state.first { it != null } }
        assertThat(shown?.last?.work?.title).isEqualTo("Emma")
    }

    @Test
    fun `the book to go on with says why it can't be heard, once that is known`() = runBlocking {
        database.books().add("s", listOf(FoundBook("1", "Emma", "Jane Austen", listOf(FoundFile("cbz")))), now = 1)
        val emma = database.books().search("Emma").single()
        database.readings().put(Reading(emma.id, fraction = 0.3, openedAt = 1))
        database.books().setOpened(emma.id, 1)
        val known = CompletableDeferred<Hearing>()
        hears = { work -> flow { if (work == emma.id) emit(known.await()) } }
        val state = home().state
        assertThat(withTimeout(5_000) { state.first { it?.last != null } }?.hearing).isNull()
        val why = Hearing.No(WhySilent.Pictures)
        known.complete(why)
        assertThat(withTimeout(5_000) { state.first { it?.hearing != null } }?.hearing).isEqualTo(why)
    }

    @Test
    fun `before anything is read there are books to begin with, and none afterwards`() = runBlocking<Unit> {
        val books = listOf("Emma" to "Jane Austen", "Dune" to "Frank Herbert")
            .map { (title, author) -> FoundBook(title, title, author, listOf(FoundFile("epub"))) }
        database.books().add("s", books, now = 1)
        val dune = database.books().search("Dune").single()
        database.books().setScore(dune.id, 4.3, 100)
        val real = NextReads(database.nexts(), database.tastes())
        val before = withTimeout(5_000) { home(real).state.first { it?.unread.orEmpty().isNotEmpty() } }
        assertThat(before!!.unread.map { it.work.title }).containsExactly("Dune", "Emma").inOrder()
        database.readings().put(Reading(dune.id, fraction = 0.3, openedAt = 1))
        database.books().setOpened(dune.id, 1)
        val after = withTimeout(5_000) { home(real).state.first { it?.last != null } }
        assertThat(after!!.unread).isEmpty()
    }

    @Test
    fun `while close books are being worked out no others take their place`() = runBlocking<Unit> {
        val books = listOf("Emma", "Dune").map { FoundBook(it, it, "Jane Austen", listOf(FoundFile("epub"))) }
        database.books().add("s", books, now = 1)
        val emma = database.books().search("Emma").single()
        database.readings().put(Reading(emma.id, fraction = 1.0, finishedAt = 1))
        val home = home()
        withTimeout(5_000) { home.state.first { it != null } }
        assertThat(withTimeoutOrNull(500) { home.state.first { it!!.unread.isNotEmpty() } }).isNull()
    }
}
