package org.bookduet.store

import android.content.Context
import androidx.paging.PagingSource.LoadParams
import androidx.paging.PagingSource.LoadResult
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NextsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val books = database.books()
    private val nexts = database.nexts()

    @After
    fun close() = database.close()

    private fun book(title: String, vararg genres: String, author: String = "Ann") =
        FoundBook(title, title, author, listOf(FoundFile("epub")), genres = genres.toList())

    private suspend fun add(vararg found: FoundBook) = books.add("phone", found.toList(), now = 1)

    private suspend fun id(title: String) = books.search(title).first { it.title == title }.id

    private suspend fun titles(ids: List<Long>) = ids.map { books.work(it).first()!!.title }

    @Test
    fun `books are found by whole genres, the most shared first`() = runTest {
        add(book("One", "Роман"), book("Two", "Исторический роман"), book("Both", "Роман", "Sea"), book("None"))
        assertThat(titles(nexts.nearest(mapOf("Роман" to 1.0, "Sea" to 0.5), 10))).containsExactly("Both", "One")
            .inOrder()
        assertThat(nexts.countGenres(listOf("Роман", "Sea", "Air"))).containsExactly(2, 1, 0, 3).inOrder()
    }

    @Test
    fun `what was begun, finished or refused isn't found again`() = runTest {
        add(book("Begun", "Sea"), book("Finished", "Sea"), book("Refused", "Sea"), book("New", "Sea"))
        database.readings().putAll(
            listOf(
                Reading(id("Begun"), fraction = 0.1),
                Reading(id("Finished"), finishedAt = 1),
                Reading(id("Refused"), notMyTaste = true)
            )
        )
        assertThat(titles(nexts.nearest(mapOf("Sea" to 1.0), 10))).containsExactly("New")
        assertThat(titles(nexts.unreadOf("ann", 10))).containsExactly("New")
    }

    @Test
    fun `the reader's own books are known by title and author`() = runTest {
        add(book("Чапаев и Пустота", author = "Виктор Пелевин"))
        val yours = nexts.yours(
            listOf("Омон Ра" to "Виктор Пелевин", "Чапаев и пустота" to "Пелевин, Виктор", "No author" to "")
        )
        assertThat(yours).containsExactly(1, id("Чапаев и Пустота"))
    }

    @Test
    fun `a book is the reader's own though a shop wrote more in its title`() = runTest {
        add(
            book("Wool (Wool Trilogy Series)", author = "Hugh Howey"),
            book("Naruto [Vol. 3]", author = "Masashi Kishimoto"),
            book("Dune (The Graphic Novel)", author = "Frank Herbert")
        )
        val yours = nexts.yours(
            listOf(
                "Wool" to "Hugh Howey",
                "Wool" to "Somebody Else",
                "Wool: A Novel" to "Howey, Hugh",
                "Naruto [Vol. 4]" to "Masashi Kishimoto",
                "Dune" to "Frank Herbert"
            )
        )
        assertThat(yours).containsExactly(0, id("Wool (Wool Trilogy Series)"), 2, id("Wool (Wool Trilogy Series)"))
    }

    @Test
    fun `a book is the reader's own by any of its names`() = runTest {
        add(book("The Hobbit", author = "J. R. R. Tolkien"), book("Emma", author = "Jane Austen"))
        val yours = nexts.yoursOfAny(
            listOf(
                listOf("Dracula" to "Bram Stoker"),
                listOf("The Hobbit or There and Back Again", "The Hobbit").map { it to "J.R.R. Tolkien" },
                listOf("The Hobbit" to "Jude Fisher")
            )
        )
        assertThat(yours).containsExactly(1, id("The Hobbit"))
    }

    @Test
    fun `the one that is written the same goes first`() = runTest {
        add(book("Wool (Silo, #1)", author = "Hugh Howey"), book("Wool", author = "Hugh Howey"))
        assertThat(nexts.yours(listOf("Wool" to "Hugh Howey"))).containsExactly(0, id("Wool"))
    }

    @Test
    fun `the next part of a series is the first unfinished one`() = runTest {
        fun part(number: Int) = book("Part $number").copy(series = "Amber", seriesNumber = number.toDouble())
        add(part(1), part(2), part(3))
        database.readings().put(Reading(id("Part 1"), finishedAt = 1))
        assertThat(nexts.nextPart("Amber", "Ann", after = 1.0)?.work?.title).isEqualTo("Part 2")
        assertThat(nexts.nextPart("Amber", "Ann", after = 3.0)).isNull()
        assertThat(books.faceOf("Amber", "Ann")?.title).isEqualTo("Part 2")
    }

    @Test
    fun `a list says how many of its books aren't the reader's`() = runTest {
        add(book("One"), book("Two"))
        val list = database.lists().make(BookList(name = "Holiday", madeAt = 1))
        val other = database.others().remember(Other(key = "a", title = "Far", author = "Ann"))
        val works = listOf(id("One"), id("Two"))
        database.lists().put(works.map { Listed(list = list, work = it, addedAt = 1) })
        database.lists().put(listOf(Listed(list = list, other = other, addedAt = 1)))
        val counted = database.lists().counted().first().single()
        assertThat(counted.yours to counted.notYours).isEqualTo(2 to 1)
        assertThat(database.lists().withWorks(works).first()).containsExactly(list)
        database.lists().take(list, listOf(works[0]), emptyList())
        assertThat(database.lists().withWorks(works).first()).isEmpty()
    }

    @Test
    fun `a series is found by its name in any letters`() = runTest {
        add(book("Дневной дозор").copy(series = "Дозоры"), book("Part").copy(series = "Amber"))
        val page = books.series(
            ShelfQuery.wordsOf("дозоры")
        ).load(LoadParams.Refresh(null, 10, false)) as LoadResult.Page
        assertThat(page.data.map { it.series }).containsExactly("Дозоры")
    }
}
