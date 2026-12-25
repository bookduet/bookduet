package org.bookduet.player

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.time.Clock
import kotlinx.coroutines.flow.flowOf
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import okio.Buffer
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RecordingsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private var opened: Opened = Opened.Here("")
    private var asked = 0
    private val source = object : Source {
        override fun books() = flowOf(emptyList<org.bookduet.store.FoundBook>())
        override suspend fun open(copy: Copy) = opened.also { asked++ }
    }
    private val sources = object : Sources {
        override val kinds = emptySet<SourceKind>()
        override val connected = flowOf(emptyList<Connected>())
        override suspend fun source(id: String) = source
        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("")
        override suspend fun check(id: String?) = Unit
        override suspend fun remove(id: String) = Unit
    }
    private val recordings =
        Recordings(context, OkHttpClient(), sources, database.answers(), Clock.systemUTC())

    @After
    fun close() = database.close()

    private fun open(what: Opened, copy: Copy = Copy(1, 1, "s", "k", "m4b")): Recording {
        opened = what
        return waitFor { recordings.open(copy) }
    }

    private fun Recording.told() = line.chapters.map { it.title to it.at }

    @Test
    fun `every format tells its length and its chapters`() {
        val three = listOf("Начало" to 0L, "Середина" to 10_000L, "Конец" to 20_000L)
        listOf("m4a", "mp3", "opus", "flac").forEach { format ->
            val book = open(
                Opened.Here(audio("short.$format").path),
                Copy(format.hashCode().toLong(), 1, "s", "k", format)
            )
            assertThat(book.told()).isEqualTo(three)
            assertThat(book.line.total / 100.0).isWithin(3.0).of(300.0)
        }
    }

    @Test
    fun `a bare AAC has a length and one chapter`() {
        val book = open(Opened.Here(audio("short.aac").path))
        assertThat(book.line.chapters).hasSize(1)
        assertThat(book.line.total / 1000.0).isWithin(1.0).of(30.0)
    }

    @Test
    fun `a long M4B has all its chapters`() {
        val book = open(Opened.Here(audio("book.m4b").path))
        assertThat(book.line.total).isEqualTo(40_800_000)
        assertThat(book.line.chapters).hasSize(40)
        assertThat(book.line.chapters[30]).isEqualTo(Line.Chapter("Глава 31", 13_027_000))
    }

    @Test
    fun `a folder of files is one book, in order`() {
        val folder = File(context.cacheDir, "saved.audio").apply { mkdirs() }
        listOf("0000" to "short.aac", "0001" to "short.aac").forEach { (name, from) ->
            audio(from).copyTo(File(folder, name), overwrite = true)
        }
        val book = open(Opened.Here(folder.path))
        assertThat(book.line.pieces).isEqualTo(2)
        assertThat(book.line.chapters.map { it.title }).containsExactly(null, null)
        assertThat(book.line.chapters[1].at).isEqualTo(book.line.startOf(1))
    }

    @Test
    fun `parts a source knows need no measuring`() {
        val nowhere = Opened.Here("/none")
        val book = open(Opened.Parts(listOf(Opened.Part(nowhere, "One", 5_000), Opened.Part(nowhere, "Two", 7_000))))
        assertThat(book.told()).containsExactly("One" to 0L, "Two" to 5_000L).inOrder()
        assertThat(book.line.total).isEqualTo(12_000)
    }

    @Test
    fun `a server gets its headers, and is asked once`() {
        MockWebServer().use { server ->
            server.start()
            val body = Buffer().write(audio("short.mp3").readBytes())
            repeat(3) { server.enqueue(MockResponse.Builder().body(body.clone()).build()) }
            val there = Opened.There(server.url("/a.mp3"), headersOf("Authorization", "secret"))
            assertThat(open(there).line.chapters).hasSize(3)
            assertThat(server.takeRequest().headers["Authorization"]).isEqualTo("secret")
            val times = server.requestCount
            assertThat(open(there).line.chapters).hasSize(3)
            assertThat(server.requestCount).isEqualTo(times)
        }
    }

    @Test
    fun `parts with the title of the book each are numbered, not named`() {
        val same = lineOf(List(3) { Measured(10, "Emma") }, 0)
        assertThat(same.chapters.map { it.title }).containsExactly(null, null, null)
        val inside = lineOf(
            listOf(Measured(10, "a", listOf(Measured.Chapter("x", 0), Measured.Chapter("y", 5))), Measured(10, "b")),
            0
        )
        assertThat(
            inside.chapters.map { it.title to it.at }
        ).containsExactly("x" to 0L, "y" to 5L, "b" to 10L).inOrder()
    }
}
