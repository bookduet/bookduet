package org.bookduet.screen.book

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.bookduet.library.FreeBook
import org.bookduet.library.FreeBooks
import org.bookduet.sources.Catalogue
import org.bookduet.sources.Opened
import org.bookduet.sources.Saver
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Other
import org.bookduet.store.Saving
import org.bookduet.store.SavingState
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * How a free book is found in the libraries and becomes the reader's. Where it waits, the time is real, as that of the
 * database is.
 */
@RunWith(RobolectricTestRunner::class)
class GettingTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val libraries = Libraries()
    private val free = FreeBooks(libraries, database.books(), Clock.systemUTC())
    private val saver = TestSaver()
    private val getting = Getting(free, database.books(), database.savings(), saver)
    private val alice = FreeBook(libraries.one, book("1", "epub"))

    @After
    fun close() = database.close()

    private fun book(key: String, format: String, title: String = "Alice", edition: String? = null) =
        FoundBook(key, title, "Lewis Carroll", listOf(FoundFile(format, edition = edition)))

    @Test
    fun `texts and readings of the same book are found, the best made first, and nothing else`() = runTest {
        libraries.books = listOf(
            book("1", "epub"),
            book("2", "epub", edition = "Best typesetting"),
            book("3", "mp3"),
            book("4", "epub", "Alice for children")
        )
        val found = free.editionsOf(Other(key = "w", title = "Alice", author = "Lewis Carroll")).last()
        assertThat(found.texts.map { it.found.key }).containsExactly("2", "1").inOrder()
        assertThat(found.readings.map { it.found.key }).containsExactly("3")
        assertThat(found.busy).isFalse()
    }

    @Test
    fun `it is the reader's once its file is here`() = runBlocking {
        val parts = mutableListOf<Double?>()
        saver.saves = { put(it, SavingState.Running, 40) }
        val work = getting.untilHere(alice) { part ->
            parts += part
            launch {
                val copy = database.books().copiesNamed("one", "1").single().id
                database.books().setSaved(copy, "/alice.epub")
                database.savings().delete(copy)
            }
        }
        assertThat(work).isEqualTo(database.books().search("Alice").single().id)
        assertThat(parts).contains(0.4)
    }

    @Test
    fun `it can be opened all the same while the phone waits to fetch it, and not when that failed`() = runBlocking {
        saver.saves = { put(it, SavingState.Waiting, 0) }
        assertThat(getting.untilHere(alice) {}).isNotNull()
        saver.saves = { put(it, SavingState.Failed, 0) }
        assertThat(getting.untilHere(alice) {}).isNull()
    }

    @Test
    fun `the shops the phone knows by itself are those of the reader's country`() {
        val book = Other(key = "w", title = "Alice", author = "Lewis Carroll")
        val french = waysInto(book, "FR")
        assertThat(french.there).isFalse()
        assertThat(french.audiobooks.map { it.name }).containsExactly("Audible")
        assertThat(french.books.first { it.name == "Amazon" }.address).startsWith("https://www.amazon.fr/")
        assertThat((french.books + french.audiobooks).map { it.price }.toSet()).containsExactly(null)
    }

    private suspend fun put(copy: Long, state: SavingState, bytes: Long) =
        database.savings().put(Saving(copy, state, bytes, 100, askedAt = 0))

    private inner class TestSaver : Saver {
        var saves: suspend (Long) -> Unit = {}

        override suspend fun save(copies: List<Copy>) = copies.forEach { saves(it.id) }
        override suspend fun stop(copy: Long) = Unit
        override suspend fun remove(copies: List<Copy>) = Unit
        override suspend fun here(copy: Copy): Opened = error("unused")
    }

    private class Libraries : Sources, SourceKind, Source, Catalogue {
        var books = emptyList<FoundBook>()
        val one = Connected("one", "free", "One library", addedAt = 1)

        override val id = "free"
        override val shown = SourceKind.Shown(0, 0, 0, SourceKind.Group.Free)
        override val signIn = null
        override suspend fun connect(answers: SourceKind.Answers) = error("unused")
        override fun open(connected: Connected, secrets: Map<String, String>) = this

        override val kinds = setOf<SourceKind>(this)
        override val connected = flowOf(listOf(one))
        override suspend fun source(id: String) = this
        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("unused")
        override suspend fun check(id: String?) = Unit
        override suspend fun remove(id: String) = Unit

        override fun books(): Flow<List<FoundBook>> = emptyFlow()
        override suspend fun open(copy: Copy): Opened = error("unused")
        override val catalogue = this
        override suspend fun find(text: String, language: String?, audio: Boolean?, limit: Int) = books
    }
}
