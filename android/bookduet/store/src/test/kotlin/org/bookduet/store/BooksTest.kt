package org.bookduet.store

import android.content.Context
import androidx.paging.PagingSource
import androidx.paging.PagingSource.LoadParams
import androidx.paging.PagingSource.LoadResult
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BooksTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val books = database.books()

    @After
    fun close() = database.close()

    private val epub = listOf(FoundFile("epub"))
    private val fb2 = listOf(FoundFile("fb2"))
    private val war = FoundBook("1", "Война и мир", "Лев Толстой", epub, language = "ru")
    private val about = FoundBook("2", "О книге «Война и мир»", "Борис Эйхенбаум", fb2)
    private val tree = FoundBook("3", "Ёлка", "Михаил Зощенко", fb2, series = "Лёля и Минька", seriesNumber = 1.0)

    @Test
    fun `books are found by title, author and series`() = runTest {
        books.add("calibre", listOf(war, about, tree), now = 1)
        assertThat(titles("толст вой")).containsExactly(war.title)
        assertThat(titles("елка")).containsExactly(tree.title)
        assertThat(titles("Леля")).containsExactly(tree.title)
        assertThat(titles("нет такой")).isEmpty()
        assertThat(titles("  ")).isEmpty()
    }

    @Test
    fun `titles that start with the search come first`() = runTest {
        books.add("calibre", listOf(about, war), now = 1)
        assertThat(titles("война и")).containsExactly(war.title, about.title).inOrder()
    }

    @Test
    fun `adding again adds only what is new`() = runTest {
        books.add("calibre", listOf(war, war), now = 1)
        books.add("calibre", listOf(war, tree), now = 2)
        books.add("phone", listOf(war, about.copy(files = emptyList())), now = 3)
        assertThat(books.count()).isEqualTo(3)
    }

    @Test
    fun `the formats of one book are copies of one work, also when one comes later`() = runTest {
        books.add("calibre", listOf(war.copy(files = epub + fb2)), now = 1)
        books.add("calibre", listOf(war.copy(files = epub + FoundFile("m4b"))), now = 2)
        val work = books.search("война").single()
        assertThat(books.copies(work.id).map { it.format }).containsExactly("epub", "fb2", "m4b")
        assertThat(work.addedAt).isEqualTo(1)
    }

    @Test
    fun `a book is found however its apostrophe is written`() = runTest {
        books.add("calibre", listOf(tree.copy(title = "Об\u02BCєкт"), war.copy(author = "O'Brien")), now = 1)
        assertThat(titles("об'єкт")).hasSize(1)
        assertThat(titles("obrien")).hasSize(1)
    }

    @Test
    fun `removing a source leaves the books of the others`() = runTest {
        books.add("calibre", listOf(war, tree), now = 1)
        books.add("phone", listOf(about), now = 1)
        books.removeSource("calibre")
        assertThat(titles("война")).containsExactly(about.title)
        assertThat(books.count()).isEqualTo(1)
    }

    @Test
    fun `lists are sorted without regard to letter marks`() = runTest {
        books.add("calibre", listOf(tree, war), now = 1)
        books.add("calibre", listOf(about), now = 2)
        assertThat(first(books.byTitle())).containsExactly(war.title, tree.title, about.title).inOrder()
        assertThat(first(books.byAuthor())).containsExactly(about.title, war.title, tree.title).inOrder()
        assertThat(first(books.byAdded()).first()).isEqualTo(about.title)
    }

    private suspend fun titles(text: String) = books.search(text).map { it.title }

    private suspend fun first(list: PagingSource<Int, Work>): List<String> {
        val page = list.load(LoadParams.Refresh(null, 10, false)) as LoadResult.Page
        return page.data.map { it.title }
    }
}
