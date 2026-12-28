package org.bookduet.screen.taste

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.Histories
import org.bookduet.server.Advice
import org.bookduet.server.BookName
import org.bookduet.server.KnownBook
import org.bookduet.server.Matches
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Import
import org.bookduet.store.Match
import org.bookduet.store.Past
import org.bookduet.store.PastMatch
import org.bookduet.store.Reading
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RecogniseTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val books = database.pastBooks()
    private val histories =
        Histories(emptySet(), database.imports(), books, database.copying(), context, Clock.systemUTC())
    private val asked = mutableListOf<List<BookName>>()

    /** Knows by [known] what a title is, and stops answering after [answers] questions. */
    private inner class Server(
        private val answers: Int = Int.MAX_VALUE,
        private val known: (BookName) -> Matches.Match = { Matches.Match() }
    ) : Advice by AsksNothing {
        override suspend fun match(books: List<BookName>): Matches? {
            if (asked.size == answers) return null
            asked += books
            return Matches(books.map(known))
        }
    }

    @After
    fun close() = database.close()

    private suspend fun brought(vararg past: Past): Long {
        val import = database.imports().start(Import(format = "csv", from = "books.csv", at = 1, done = true))
        books.keep(past.map { it.copy(import = import) })
        return import
    }

    private suspend fun TestScope.recognise(import: Long, server: Advice) {
        Recognise(books, database.others(), database.nexts(), server, histories, this).all(import)
    }

    private fun past(title: String, author: String = "Somebody", counts: Boolean = true) =
        Past(import = 0, title = title, author = author, finished = true, finishedAt = 9, counts = counts)

    @Test
    fun `only what counts and isn't known yet is sent`() = runTest {
        recognise(
            brought(
                past("Dracula", "Bram Stoker"),
                past("Not mine", counts = false),
                past("Known").copy(match = Match.Found)
            ),
            Server()
        )
        assertThat(asked.flatten()).containsExactly(BookName("Dracula", "Bram Stoker"))
    }

    @Test
    fun `what the server is sure of is found, and the rest is asked or stays`() = runTest {
        val import = brought(past("Sure"), past("Perhaps"), past("Never heard of"))
        val server = Server {
            when (it.title) {
                "Sure" -> Matches.Match(KnownBook("w1", "Surely", "Somebody"), sure = true)
                "Perhaps" -> Matches.Match(KnownBook("w2", "Maybe", "Somebody"))
                else -> Matches.Match()
            }
        }
        recognise(import, server)
        assertThat(books.all(import).associate { it.title to (it.match to it.key) }).containsExactly(
            "Sure",
            Match.Found to "w1",
            "Perhaps",
            Match.Unsure to "w2",
            "Never heard of",
            Match.None to null
        )
        assertThat(books.known("w2")?.title).isEqualTo("Maybe")
    }

    @Test
    fun `one's own book under another title learns when it was finished`() = runTest {
        database.books().add("phone", listOf(FoundBook("1", "Белая гвардия", "Булгаков", listOf(FoundFile("fb2")))), 1)
        val import = brought(past("The White Guard", "Bulgakov"))
        recognise(import, Server { Matches.Match(KnownBook("w1", "Белая гвардия", "Булгаков"), sure = true) })
        val work = books.all(import).single().work!!
        assertThat(database.readings().of(work).first()?.finishedAt).isEqualTo(9)
    }

    @Test
    fun `also one that no source has any more`() = runTest {
        val own = database.books()
        own.add("phone", listOf(FoundBook("1", "Белая гвардия", "Булгаков", listOf(FoundFile("fb2")))), 1)
        database.readings().put(Reading(own.search("гвардия").single().id, stars = 5))
        own.removeSource("phone", keepSaved = false)
        val import = brought(past("The White Guard", "Bulgakov"))
        recognise(import, Server { Matches.Match(KnownBook("w1", "Белая гвардия", "Булгаков"), sure = true) })
        val work = books.all(import).single().work
        assertThat(work).isNotNull()
        assertThat(database.readings().of(work!!).first()?.finishedAt).isEqualTo(9)
    }

    @Test
    fun `many are asked about a hundred at a time, until the server is gone`() = runTest {
        val import = brought(*Array(250) { past("Book $it") })
        recognise(import, Server(answers = 2) { Matches.Match(KnownBook(it.title, it.title, "Somebody"), true) })
        assertThat(asked.map { it.size }).containsExactly(100, 100)
        assertThat(books.all(import).count { it.match == Match.Found }).isEqualTo(200)
    }

    @Test
    fun `what the server is still looking up is asked about again, and only that`() = runTest {
        val import = brought(past("Emma"), past("Salt"), past("Unknown"))
        val slow = Server {
            when {
                it.title == "Emma" -> Matches.Match(KnownBook("w1", "Emma", "Somebody"), sure = true)
                it.title == "Unknown" -> Matches.Match()
                asked.size < 3 -> Matches.Match(waiting = true)
                else -> Matches.Match(KnownBook("w2", "Salt", "John Baker"), sure = true)
            }
        }
        recognise(import, slow)
        assertThat(asked.map { some -> some.map { it.title } })
            .containsExactly(listOf("Emma", "Salt", "Unknown"), listOf("Salt"), listOf("Salt")).inOrder()
        val works = database.copying().touched(0, 9)
        assertThat(works.map { it.title to it.author }).contains("Salt" to "John Baker")
        // The third is in the statistics too.
        assertThat(works).hasSize(3)
    }

    @Test
    fun `a server that is out of reach for a moment is asked again`() = runTest {
        val import = brought(past("Emma"), past("Salt"))
        var calls = 0
        val shaky = object : Advice by AsksNothing {
            override suspend fun match(books: List<BookName>): Matches? {
                calls++
                if (calls == 2) return null
                return Matches(
                    books.map {
                        if (calls == 1 && it.title == "Salt") Matches.Match(waiting = true)
                        else Matches.Match(KnownBook(it.title, it.title, it.author), sure = true)
                    }
                )
            }
        }
        recognise(import, shaky)
        assertThat(calls).isEqualTo(3)
        assertThat(books.all(import).map { it.match }.distinct()).containsExactly(Match.Found)
    }

    @Test
    fun `what the reader lets count meanwhile is asked about too`() = runTest {
        val import = brought(past("Emma"), past("Cat Boy", counts = false))
        val slow = object : Advice by AsksNothing {
            override suspend fun match(books: List<BookName>): Matches {
                asked += books
                val boy = this@RecogniseTest.books.all(import).first { it.title == "Cat Boy" }
                this@RecogniseTest.books.count(listOf(boy.id), true)
                return Matches(books.map { Matches.Match(waiting = asked.size == 1) })
            }
        }
        recognise(import, slow)
        assertThat(asked.map { some -> some.map { it.title } })
            .containsExactly(listOf("Emma"), listOf("Emma", "Cat Boy")).inOrder()
    }

    @Test
    fun `what was found before the app was closed gets into the statistics`() = runTest {
        database.books().add("phone", listOf(FoundBook("1", "Белая гвардия", "Булгаков", listOf(FoundFile("fb2")))), 1)
        val work = database.books().search("гвардия").single().id
        val import = brought(past("The White Guard", "Bulgakov"))
        histories.use(import)
        books.recognise(books.all(import).map { PastMatch(it.id, Match.Found, work, null) })
        recognise(import, Server())
        assertThat(database.readings().of(work).first()?.finishedAt).isEqualTo(9)
    }

    @Test
    fun `undo while the server is asked leaves nothing`() = runTest {
        val import = brought(past("Emma"))
        val slow = object : Advice by AsksNothing {
            override suspend fun match(books: List<BookName>): Matches {
                histories.remove(import)
                return Matches(books.map { Matches.Match(KnownBook("w1", it.title, it.author), sure = true) })
            }
        }
        recognise(import, slow)
        assertThat(database.copying().touched(0, 9)).isEmpty()
        assertThat(database.imports().all().first()).isEmpty()
    }

    @Test
    fun `a book taken out while the server is asked stays out`() = runTest {
        val import = brought(past("Emma"), past("Dracula"))
        val slow = object : Advice by AsksNothing {
            override suspend fun match(books: List<BookName>): Matches {
                val emma = this@RecogniseTest.books.all(import).first { it.title == "Emma" }
                this@RecogniseTest.books.count(listOf(emma.id), false)
                return Matches(
                    books.map { Matches.Match(KnownBook("w-${it.title}", it.title, it.author), sure = true) }
                )
            }
        }
        recognise(import, slow)
        assertThat(books.all(import).associate { it.title to it.counts })
            .containsExactly("Emma", false, "Dracula", true)
    }

    @Test
    fun `a match the reader said no to isn't asked about again`() = runTest {
        val import = brought(past("Emma"))
        val maybe = Server { Matches.Match(KnownBook("w1", "Emma's War", "Somebody")) }
        recognise(import, maybe)
        books.setMatches(books.all(import).map { PastMatch(it.id, Match.Refused, null, null) })
        repeat(2) { recognise(import, maybe) }
        histories.bring("csv", "books.csv", listOf(FoundPast("Emma", "Somebody", finished = true)))
        recognise(import, maybe)
        assertThat(asked).hasSize(1)
        assertThat(books.outcome(import).first().run { unsure to unknown }).isEqualTo(0 to 1)
    }
}
