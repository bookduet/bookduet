package org.bookduet.store

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Works that came with a copy from another phone, before or after their books. */
@RunWith(RobolectricTestRunner::class)
class WaitingTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val books = database.books()
    private val copying = database.copying()
    private val epub = listOf(FoundFile("epub"))

    @After
    fun close() = database.close()

    private suspend fun waitsFor(named: Named): Long = copying.worksOf(listOf(named), now = 5).single().also {
        database.readings().put(Reading(it, fraction = 0.5))
    }

    @Test
    fun `a waiting book isn't in the library until a source brings it`() = runTest {
        val id = waitsFor(Named("Emma", "Jane Austen"))
        assertThat(books.count()).isEqualTo(0)
        books.add("s", listOf(FoundBook("1", "Emma", "Austen, Jane", epub, pages = 400)), 10)
        val work = books.search("emma").single()
        assertThat(work.id).isEqualTo(id)
        assertThat(work.pages).isEqualTo(400)
        assertThat(database.readings().of(id).first()!!.fraction).isEqualTo(0.5)
    }

    @Test
    fun `ten and thirteen digits of one ISBN are the same book under another title`() = runTest {
        val id = waitsFor(Named("Emma. A novel", "Jane Austen", isbn = "0-14-143958-0"))
        books.add("s", listOf(FoundBook("1", "Emma", "Jane Austen", epub, isbn = "9780141439587")), 10)
        assertThat(books.search("emma").single().id).isEqualTo(id)
    }

    @Test
    fun `a book without an author is found by its title, once`() = runTest {
        val id = waitsFor(Named("Poems", ""))
        assertThat(waitsFor(Named("Poems", ""))).isEqualTo(id)
        books.add("s", listOf(FoundBook("1", "Poems", "", epub), FoundBook("2", "Poems", "John Keats", epub)), 10)
        assertThat(books.copies(id).map { it.key }).containsExactly("1")
    }

    @Test
    fun `a book that is there is found by name or by ISBN`() = runTest {
        books.add(
            "s",
            listOf(
                FoundBook("1", "Emma", "Jane Austen", epub),
                FoundBook("2", "Persuasion", "Jane Austen", epub, isbn = "9780141439686")
            ),
            1
        )
        val found = copying.worksOf(
            listOf(Named("Emma", "Austen Jane"), Named("Persuasion. A novel", "J. Austen", "9780141439686")),
            now = 5
        )
        assertThat(found).containsExactly(1L, 2L).inOrder()
    }

    @Test
    fun `an ISBN is found however it is written`() = runTest {
        books.add("s", listOf(FoundBook("1", "Nine Princes", "Roger Zelazny", epub, isbn = "978-0-380-01430-0")), 1)
        val found = copying.worksOf(listOf(Named("Nine Princes", "R. Zelazny", isbn = "0380014300")), now = 5)
        assertThat(found).containsExactly(1L)
    }

    @Test
    fun `an ISBN that another copy brought later is found too`() = runTest {
        books.add("s", listOf(FoundBook("1", "Emma", "Jane Austen", epub)), 1)
        books.add("t", listOf(FoundBook("1", "Emma", "Jane Austen", epub, isbn = "9780141439587")), 1)
        val found = copying.worksOf(listOf(Named("Emma", "J. Austen", isbn = "0-14-143958-0")), now = 5)
        assertThat(found).containsExactly(1L)
    }

    @Test
    fun `volumes that share an ISBN stay apart`() = runTest {
        val isbn = "9780140444179"
        books.add("s", listOf(FoundBook("1", "War and Peace. Volume 1", "Leo Tolstoy", epub, isbn = isbn)), 1)
        val named = listOf(
            Named("War and Peace. Volume 1", "Leo Tolstoy", isbn),
            // The first is named itself, so the one ISBN can't be a sign for the other.
            Named("War and Peace. Second half", "Leo Tolstoy", isbn),
            Named("War and Peace. Volume 2", "Leo Tolstoy", isbn),
            Named("War and Peace. Volume III", "Leo Tolstoy", isbn)
        )
        assertThat(copying.worksOf(named, now = 5).distinct()).hasSize(4)
        // Nor when it comes alone, with a number of its own.
        assertThat(copying.worksOf(listOf(Named("War and Peace. Vol. 4", "L. Tolstoy", isbn)), now = 5))
            .containsNoneOf(1L, 2L, 3L, 4L)
    }

    @Test
    fun `books of a set with one ISBN don't become one book`() = runTest {
        val isbn = "9780261103252"
        books.add("s", listOf(FoundBook("1", "The Lord of the Rings", "J. R. R. Tolkien", epub, isbn = isbn)), 1)
        fun volume(title: String) = Named(title, "J. R. R. Tolkien", isbn)
        // The same book twice is one, whatever the order of its author's names.
        val twice = listOf(Named("The One Ring", "Tolkien, John", isbn), Named("The One Ring", "John Tolkien", isbn))
        assertThat(copying.worksOf(twice, now = 5)).containsExactly(1L, 1L)
        val both = listOf(volume("The Two Towers"), volume("The Return of the King"))
        val found = copying.worksOf(both, now = 5)
        assertThat(found.distinct()).hasSize(2)
        assertThat(found).doesNotContain(1L)
    }

    @Test
    fun `nor when they come in two pieces of the copy`() = runTest {
        val isbn = "9780261103252"
        books.add("s", listOf(FoundBook("1", "The Lord of the Rings", "J. R. R. Tolkien", epub, isbn = isbn)), 1)
        val (one, other) = listOf("The Two Towers", "The Return of the King").map { Named(it, "J. Tolkien", isbn) }
        val first = copying.worksOf(listOf(one), now = 5).single()
        assertThat(copying.worksOf(listOf(other), now = 5, mapOf(one to first)).single()).isNotEqualTo(first)
    }

    @Test
    fun `a waiting volume isn't taken for another one with its ISBN`() = runTest {
        val isbn = "9780140444179"
        val second = waitsFor(Named("War and Peace. Volume 2", "Leo Tolstoy", isbn))
        fun volume(number: Int) = FoundBook("$number", "War and Peace. Volume $number", "Tolstoy", epub, isbn = isbn)
        books.add("s", listOf(volume(1), volume(2).copy(author = "Leo Tolstoy")), 10)
        assertThat(books.copies(second).map { it.key }).containsExactly("2")
    }

    @Test
    fun `two books with the ISBN of one that waits leave it waiting`() = runTest {
        val id = waitsFor(Named("War and Peace", "L. Tolstoy", "9780140444179"))
        val halves = listOf("First half", "Second half").map {
            FoundBook(it, "War and Peace. $it", "Leo Tolstoy", epub, isbn = "9780140444179")
        }
        books.add("s", halves, 10)
        assertThat(books.copies(id)).isEmpty()
        assertThat(books.count()).isEqualTo(2)
    }

    @Test
    fun `the same new book twice in one copy waits once`() = runTest {
        val twice = copying.worksOf(listOf(Named("Emma", "Jane Austen"), Named("Emma", "Austen, Jane")), now = 5)
        assertThat(twice.distinct()).hasSize(1)
    }

    @Test
    fun `an ISBN that isn't one is nothing`() {
        assertThat(isbnKey("978-0-14-143958-7")).isEqualTo("014143958")
        assertThat(isbnKey("0-14-143958-0")).isEqualTo("014143958")
        assertThat(isbnKey("12")).isNull()
        assertThat(isbnKey(null)).isNull()
    }
}
