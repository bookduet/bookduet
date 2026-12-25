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
