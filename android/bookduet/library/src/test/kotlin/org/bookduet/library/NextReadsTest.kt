package org.bookduet.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Reading
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NextReadsTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val books = database.books()
    private val next = NextReads(database.nexts(), database.tastes())

    @After
    fun close() = database.close()

    private fun book(title: String, author: String, vararg genres: String) =
        FoundBook(title, title, author, listOf(FoundFile("epub")), genres = genres.toList())

    private fun FoundBook.part(series: String, number: Double) = copy(series = series, seriesNumber = number)

    /** So that sharing a genre says something. */
    private val others = Array(10) { book("Other $it", "Fred $it", "Air") }

    private suspend fun add(vararg found: FoundBook) = books.add("s", found.toList(), now = 1)

    private suspend fun id(title: String) = books.search(title).first { it.title == title }.id

    private suspend fun finish(title: String, at: Long, stars: Int? = null) =
        database.readings().put(Reading(id(title), fraction = 1.0, finishedAt = at, stars = stars))

    private suspend fun close(title: String) =
        next.closeTo(books.work(id(title)).first()!!, 10).map { it.book.work.title }

    @Test
    fun `the next part follows the furthest one read`() = runTest {
        add(
            book("Amber 1", "Roger").part("Amber", 1.0),
            book("Amber 2", "Roger").part("Amber", 2.0),
            book("Amber 3", "Roger").part("Amber", 3.0),
            book("Watch 1", "Terry").part("Watch", 1.0),
            book("Watch 3", "Terry").part("Watch", 3.0)
        )
        finish("Amber 2", at = 1)
        finish("Amber 1", at = 2)
        finish("Watch 1", at = 3)
        val parts = next.nextParts(5).first()
        // Part 3 of the other series is no use while part 2 isn't there.
        assertThat(parts.map { it.book.work.title to it.last.title }).containsExactly("Amber 3" to "Amber 2")
    }

    @Test
    fun `a part that was begun is something to go on with, not what comes next`() = runTest {
        add(book("Amber 1", "Roger").part("Amber", 1.0), book("Amber 2", "Roger").part("Amber", 2.0))
        finish("Amber 1", at = 1)
        database.readings().put(Reading(id("Amber 2"), fraction = 0.1))
        assertThat(next.nextParts(5).first()).isEmpty()
    }

    @Test
    fun `a part the reader refused isn't offered again`() = runTest {
        add(book("Amber 1", "Roger").part("Amber", 1.0), book("Amber 2", "Roger").part("Amber", 2.0))
        finish("Amber 1", at = 1)
        database.readings().put(Reading(id("Amber 2"), notMyTaste = true))
        assertThat(next.nextParts(5).first()).isEmpty()
        assertThat(next.after(books.work(id("Amber 1")).first()!!)).isNull()
    }

    @Test
    fun `close books share an author or a rare genre, and later parts wait`() = runTest {
        add(
            book("Last", "Ann", "Sea"),
            book("Same author", "Ann", "Sea"),
            book("Same genre", "Ben", "Sea"),
            book("Part 1", "Cid", "Sea").part("Ships", 1.0),
            book("Part 2", "Cid", "Sea").part("Ships", 2.0),
            *others,
            book("Begun", "Eve", "Sea")
        )
        finish("Last", at = 1)
        database.readings().put(Reading(id("Begun"), fraction = 0.1))
        assertThat(close("Last").first()).isEqualTo("Same author")
        assertThat(close("Last")).containsExactly("Same author", "Same genre", "Part 1")
    }

    @Test
    fun `one author doesn't fill the whole row`() = runTest {
        add(*Array(6) { book("Ann's $it", "Ann", "Sea") }, book("Ben's", "Ben", "Sea"), *others)
        finish("Ann's 0", at = 1)
        assertThat(close("Ann's 0")).hasSize(4)
        assertThat(close("Ann's 0")).contains("Ben's")
    }

    @Test
    fun `the row is about the last book that has enough close ones`() = runTest {
        add(
            book("Lonely", "Zed", "Sky"),
            book("Good", "Ann", "Sea"),
            book("Bad", "Eve", "Sea"),
            *Array(3) { book("Sea $it", "Ben $it", "Sea") }
        )
        finish("Good", at = 1)
        finish("Lonely", at = 2)
        finish("Bad", at = 3, stars = 1)
        val row = next.closeToLast(10, flowOf(Unit)).first()!!
        assertThat(row.to.title).isEqualTo("Good")
        assertThat(row.books).hasSize(3)
    }

    @Test
    fun `without anything read there is no row, and after the last part comes a close book`() = runTest {
        add(book("Amber 1", "Roger", "Sea").part("Amber", 1.0), book("Other", "Ann", "Sea"), book("Far", "D", "Sky"))
        assertThat(next.closeToLast(10, flowOf(Unit)).first()).isNull()
        finish("Amber 1", at = 1)
        val after = next.after(books.work(id("Amber 1")).first()!!) as ReadNext.Close
        assertThat(after.book.work.title).isEqualTo("Other")
        assertThat(after.common).isEqualTo(Common.Genre("Sea"))
    }

    @Test
    fun `the best unread books, and those for one evening, without what was read`() = runTest {
        add(
            book("Long", "A").copy(pages = 900),
            book("Short", "B").copy(pages = 90),
            book("Heard", "C").copy(minutes = 100),
            book("Read", "D").copy(pages = 80)
        )
        books.setScore(id("Short"), 4.1, 5)
        books.setScore(id("Long"), 4.5, 5)
        finish("Read", at = 1)
        assertThat(next.bestUnread(2).map { it.work.title }).containsExactly("Long", "Short").inOrder()
        assertThat(next.short(9).map { it.work.title }).containsExactly("Short", "Heard").inOrder()
    }

    @Test
    fun `finds the reader's own among books named by title and author`() = runTest {
        add(book("Emma", "Jane Austen"))
        val found = next.yoursOnShelf(listOf(listOf("Dracula" to "Bram Stoker"), listOf("EMMA" to "Austen, Jane")))
        assertThat(found.mapValues { it.value.work.title }).containsExactly(1, "Emma")
    }
}
