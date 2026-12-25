package org.bookduet.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.bookduet.sources.Catalogue
import org.bookduet.sources.Genre
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FreeBooksTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val alice = FoundBook("a", "Alice in Wonderland", "Lewis Carroll", listOf(FoundFile("epub")))
    private val heard = alice.copy(key = "h", files = listOf(FoundFile("mp3")))
    private val answers = mutableMapOf<String, () -> List<FoundBook>>(
        "text" to { listOf(alice) },
        "sound" to { listOf(heard) }
    )
    private val free = FreeBooks(All(), database.books(), Clock.systemUTC())

    @After
    fun close() = database.close()

    @Test
    fun `all free libraries are asked, and one that can't answer doesn't hold up the others`() = runTest {
        answers["sound"] = { throw SourceProblem.NotFound() }
        val all = free.find("alice").toList()
        assertThat(all.map { it.waiting }).containsExactly(2, 1, 0).inOrder()
        assertThat(all.last().books.map { it.found }).containsExactly(alice)
        assertThat(all.last().failed).isEqualTo(1)
    }

    @Test
    fun `a library that can't be asked for a genre has none of it`() = runTest {
        assertThat(free.ofGenre(Genre.Fantasy, null, null, 30).last()).isEqualTo(FoundFree())
    }

    @Test
    fun `the copies of all libraries become one book, and leave again when it was only looked at`() = runTest {
        val books = free.find("alice").last().books
        assertThat(books.map { it.same }.distinct()).hasSize(1)
        val copies = free.add(books)
        assertThat(copies.map { it.work }.distinct()).hasSize(1)
        assertThat(copies.map { it.format }).containsExactly("epub", "mp3")
        database.books().setSaved(copies.first { it.format == "epub" }.id, "/alice.epub")
        free.leave(books)
        assertThat(database.books().copies(copies[0].work).map { it.format }).containsExactly("epub")
        database.books().setSaved(copies.first { it.format == "epub" }.id, null)
        free.leave(books)
        assertThat(database.books().count()).isEqualTo(0)
    }

    private inner class All : Sources {
        override val kinds = setOf(Kind(SourceKind.Group.Free), Kind(SourceKind.Group.Server))
        override val connected = flowOf(
            listOf("text" to "Free", "sound" to "Free", "home" to "Server")
                .map { (id, kind) -> Connected(id, kind, id, addedAt = 1) }
        )

        override suspend fun source(id: String) = object : Source {
            override fun books(): Flow<List<FoundBook>> = emptyFlow()
            override suspend fun open(copy: Copy): Opened = error("unused")
            override val catalogue = object : Catalogue {
                override suspend fun find(text: String, language: String?, audio: Boolean?, limit: Int) =
                    answers.getValue(id)()
            }
        }

        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("unused")
        override suspend fun check(id: String?) = Unit
        override suspend fun remove(id: String) = Unit
    }

    private class Kind(group: SourceKind.Group) : SourceKind {
        override val id = group.name
        override val shown = SourceKind.Shown(0, 0, 0, group)
        override val signIn = null
        override suspend fun connect(answers: SourceKind.Answers) = error("unused")
        override fun open(connected: Connected, secrets: Map<String, String>) = error("unused")
    }
}
