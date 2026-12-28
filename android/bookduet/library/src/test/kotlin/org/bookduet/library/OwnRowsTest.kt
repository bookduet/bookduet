package org.bookduet.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.store.Connected
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Other
import org.bookduet.store.Reading
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OwnRowsTest {
    private val database =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DuetDatabase::class.java)
            .build()
    private val books = database.books()
    private val lists = OwnLists(database.lists(), Clock.systemUTC())
    private val rows = OwnRows(
        database.nexts(),
        RoomShelf(books, database.readings()),
        database.pastBooks(),
        database.lists(),
        lists
    )

    @After
    fun close() = database.close()

    private suspend fun add(vararg books: Pair<String, String>, at: Long = 1) = database.books().add(
        "home",
        books.map { (title, author) -> FoundBook(title, title, author, listOf(FoundFile("epub"))) },
        at
    )

    private suspend fun id(title: String) = books.search(title).first { it.title == title }.id

    private suspend fun Flow<List<ShelfBook>>.titles() = first().map { it.work.title }

    @Test
    fun `the books the reader is in, the last one first, without the finished and the refused`() = runTest {
        add("Emma" to "Austen", "Dune" to "Herbert", "Wool" to "Howey", "Shift" to "Howey", "Bought" to "Howey")
        database.readings().put(Reading(id("Emma"), fraction = 0.1))
        database.readings().put(Reading(id("Dune"), fraction = 0.2))
        database.readings().put(Reading(id("Wool"), fraction = 1.0, finishedAt = 9))
        database.readings().put(Reading(id("Shift"), fraction = 0.2, notMyTaste = true))
        listOf("Emma", "Dune", "Wool", "Shift", "Bought")
            .forEachIndexed { at, title -> books.setOpened(id(title), at + 1L) }
        assertThat(rows.openNow(5).titles()).containsExactly("Dune", "Emma").inOrder()
    }

    @Test
    fun `a library that was just connected is no news, what comes later is`() = runTest {
        val day = 86_400_000L
        database.connections().put(Connected("home", "calibre", "Home", addedAt = 10 * day))
        add("Emma" to "Austen", "Persuasion" to "Austen", "Sanditon" to "Austen", at = 10 * day + 5)
        assertThat(rows.justAdded(2).titles()).isEmpty()
        add("Emma" to "Austen", "Dune" to "Herbert", at = 12 * day)
        add("Wool" to "Howey", at = 13 * day)
        assertThat(rows.justAdded(2).titles()).containsExactly("Wool", "Dune").inOrder()
    }

    @Test
    fun `the first few books are all news`() = runTest {
        database.connections().put(Connected("home", "calibre", "Home", addedAt = 10))
        add("Emma" to "Austen", at = 11)
        add("Dune" to "Herbert", at = 12)
        assertThat(rows.justAdded(5).titles()).containsExactly("Dune", "Emma").inOrder()
    }

    @Test
    fun `the authors read most have unread books, the best of each first`() = runTest {
        add("Wool" to "Howey", "Shift" to "Howey", "Dust" to "Howey", "Emma" to "Austen", "Persuasion" to "Austen")
        add("Sand" to "Howey", "Dune" to "Herbert")
        listOf("Wool", "Sand", "Emma").forEach { database.readings().put(Reading(id(it), finishedAt = 1)) }
        books.setScore(id("Dust"), 4.2, 5_000)
        assertThat(rows.byAuthorsRead(9).titles()).containsExactly("Dust", "Persuasion", "Shift").inOrder()
    }

    @Test
    fun `wanted are own books that aren't finished, and others`() = runTest {
        add("Emma" to "Austen", "Dune" to "Herbert")
        database.readings().put(Reading(id("Emma"), finishedAt = 1))
        val other = database.others().remember(Other(key = "w1", title = "Wool", author = "Howey"))
        lists.add(lists.wanted(), Listable(listOf(id("Emma"), id("Dune")), listOf(other)))
        val wanted = rows.wanted.first()
        assertThat(wanted.yours.map { it.work.title }).containsExactly("Dune")
        assertThat(wanted.others.map { it.title }).containsExactly("Wool")
        assertThat(wanted.list).isEqualTo(lists.wanted())
    }

    @Test
    fun `saved are only those on the phone`() = runTest {
        add("Emma" to "Austen", "Dune" to "Herbert")
        books.setSaved(books.copies(id("Dune")).single().id, "/dune.epub")
        assertThat(rows.saved(5).titles()).containsExactly("Dune")
    }
}
