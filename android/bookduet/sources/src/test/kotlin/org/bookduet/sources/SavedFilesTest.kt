package org.bookduet.sources

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.SavingState
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SavedFilesTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val server = MockWebServer()
    private var opened: (Copy) -> Opened = { there("/${it.key}") }
    private val saver = SavedFiles(
        context,
        OneSource(),
        database.books(),
        database.savings(),
        OkHttpClient(),
        Clock.systemUTC(),
        CoroutineScope(Dispatchers.Default)
    )

    @Before
    fun start() = server.start()

    @After
    fun close() {
        server.close()
        database.close()
    }

    private fun there(path: String, headers: Headers = Headers.EMPTY) = Opened.There(server.url(path), headers)

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse(code, body = body))

    @Test
    fun `a book is fetched with its source's key and is on the phone afterwards`() = runBlocking<Unit> {
        opened = { there("/book", headersOf("Authorization", "Bearer x")) }
        answer("the book")
        val copy = copy()
        saver.save(listOf(copy))
        val saved = until { copy().saved }
        assertThat(File(saved).readText()).isEqualTo("the book")
        assertThat(server.takeRequest().headers["Authorization"]).isEqualTo("Bearer x")
        until<Any> { true.takeIf { database.savings().all().first().isEmpty() } }
    }

    @Test
    fun `an audiobook in parts is a folder with its parts in order`() = runBlocking<Unit> {
        opened = { Opened.Parts(listOf("/a", "/b").map { Opened.Part(there(it), null, null) }) }
        answer("one")
        answer("two")
        saver.save(listOf(copy()))
        val saved = until { copy().saved }
        assertThat(File(saved).listFiles()!!.sorted().map { it.readText() }).containsExactly("one", "two").inOrder()
    }

    @Test
    fun `one that fails says so, and can be asked for again`() = runBlocking<Unit> {
        answer("", code = 500)
        saver.save(listOf(copy()))
        until<Any> { true.takeIf { database.savings().all().first().singleOrNull()?.state == SavingState.Failed } }
        assertThat(copy().saved).isNull()
        answer("the book")
        saver.save(listOf(copy()))
        until<Any> { copy().saved }
    }

    @Test
    fun `removing takes the file, but never one in the reader's own folder`() = runBlocking<Unit> {
        answer("the book")
        saver.save(listOf(copy()))
        val saved = File(until { copy().saved })
        saver.remove(listOf(copy()))
        assertThat(saved.exists()).isFalse()
        assertThat(copy().saved).isNull()

        val own = File.createTempFile("own", ".epub")
        database.books().setSaved(copy().id, own.path)
        saver.remove(listOf(copy()))
        assertThat(own.exists()).isTrue()
    }

    @Test
    fun `a book that is only read is fetched once and doesn't count as saved`() = runBlocking<Unit> {
        answer("the book")
        val first = saver.here(copy()) as Opened.Here
        val second = saver.here(copy())
        assertThat(File(first.address).readText()).isEqualTo("the book")
        assertThat(second).isEqualTo(first)
        assertThat(copy().saved).isNull()
        File(first.address).delete()
    }

    @Test
    fun `a file in the reader's own folder is copied, whoever keeps it`() = runBlocking<Unit> {
        val own = "content://keeper/war.epub"
        shadowOf(context.contentResolver).registerInputStreamSupplier(Uri.parse(own)) { "the book".byteInputStream() }
        opened = { Opened.Here(own) }
        saver.save(listOf(copy()))
        val saved = until { copy().saved }
        assertThat(File(saved).readText()).isEqualTo("the book")
        saver.remove(listOf(copy()))

        opened =
            {
                Opened.Parts(
                    List(2) { Opened.Part(Opened.Here(own), null, null) } + Opened.Part(there("/c"), null, null)
                )
            }
        answer("last")
        saver.save(listOf(copy()))
        val parts = File(until { copy().saved }).listFiles()!!.sorted().map { it.readText() }
        assertThat(parts).containsExactly("the book", "the book", "last").inOrder()
        saver.remove(listOf(copy()))
    }

    @Test
    fun `one that Android doesn't let us read any more fails like any other`() = runBlocking<Unit> {
        opened = { Opened.Here("content://keeper/gone.epub") }
        shadowOf(context.contentResolver)
            .registerInputStreamSupplier(Uri.parse("content://keeper/gone.epub")) { throw SecurityException("no") }
        saver.save(listOf(copy()))
        until<Any> { true.takeIf { database.savings().all().first().singleOrNull()?.state == SavingState.Failed } }
    }

    @Test
    fun `what is in the reader's own folder is opened there, and never deleted`() = runBlocking<Unit> {
        val own = "content://keeper/war.epub"
        opened = { Opened.Here(own) }
        database.books().setSaved(copy().id, own)
        assertThat(saver.here(copy())).isEqualTo(Opened.Here(own))
        saver.remove(listOf(copy()))
        assertThat(copy().saved).isEqualTo(own)

        val parts = Opened.Parts(List(2) { Opened.Part(Opened.Here("content://keeper/$it.mp3"), null, null) })
        opened = { parts }
        assertThat(saver.here(copy())).isEqualTo(parts)
    }

    private suspend fun copy(): Copy {
        val book = FoundBook("1", "War", "Tolstoy", listOf(FoundFile("epub", bytes = 8)))
        if (database.books().count() == 0) database.books().add("s", listOf(book), 1)
        return database.books().copies(1).single()
    }

    private suspend fun <T : Any> until(what: suspend () -> T?): T = withTimeout(5_000) {
        var found = what()
        while (found == null) {
            kotlinx.coroutines.delay(10)
            found = what()
        }
        found
    }

    private inner class OneSource : Sources {
        override val kinds = emptySet<SourceKind>()
        override val connected: Flow<List<Connected>> = flowOf(emptyList())
        override suspend fun source(id: String) = object : Source {
            override fun books(): Flow<List<FoundBook>> = flowOf(emptyList())
            override suspend fun open(copy: Copy) = opened(copy)
        }

        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("unused")
        override suspend fun check(id: String?) = Unit
        override suspend fun remove(id: String) = Unit
    }
}
