package org.bookduet.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Other
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OwnListsTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val lists = OwnLists(database.lists(), Clock.systemUTC())

    @After
    fun close() = database.close()

    private suspend fun two() = database.books().add(
        "s",
        listOf("War", "Emma").map { FoundBook(it, it, "Ann", listOf(FoundFile("epub"))) },
        1
    )

    @Test
    fun `want to read is always there, once`() = runTest {
        repeat(2) { lists.wanted() }
        assertThat(lists.all.first().single().list.wanted).isTrue()
    }

    @Test
    fun `a book is on a list once, and can be taken from it`() = runTest {
        two()
        val list = lists.make(" Holiday ")
        repeat(2) { lists.add(list, Listable(listOf(1, 2))) }
        val counted = lists.all.first().last()
        assertThat(counted.list.name).isEqualTo("Holiday")
        assertThat(counted.yours).isEqualTo(2)
        assertThat(lists.with(Listable(listOf(1, 2))).first()).containsExactly(list)
        lists.take(list, Listable(listOf(1)))
        assertThat(lists.with(Listable(listOf(1, 2))).first()).isEmpty()
        assertThat(lists.with(Listable(listOf(2))).first()).containsExactly(list)
    }

    @Test
    fun `a deleted list comes back with its books`() = runTest {
        two()
        val list = lists.make("Holiday")
        lists.add(list, Listable(listOf(1)))
        val undo = lists.delete(list)
        assertThat(lists.all.first().map { it.list.wanted }).containsExactly(true)
        undo.undo()
        assertThat(lists.all.first().last().yours).isEqualTo(1)
        lists.delete(lists.wanted())
        assertThat(lists.all.first()).hasSize(2)
    }

    @Test
    fun `a book the reader got takes the place of the one they wanted, on every list`() = runTest {
        two()
        val other = database.others().remember(Other(key = "w", title = "War", author = "Ann"))
        val holiday = lists.make("Holiday")
        listOf(lists.wanted(), holiday).forEach { lists.add(it, Listable(others = listOf(other))) }
        lists.got(other, work = 1)
        assertThat(lists.with(Listable(listOf(1))).first()).containsExactly(lists.wanted(), holiday)
        assertThat(lists.with(Listable(others = listOf(other))).first()).isEmpty()
    }

    @Test
    fun `sorting and filters are kept, but not a source that is gone`() = runTest {
        val connected = Connected("one", "k", "One", addedAt = 1)
        database.connections().put(connected)
        val shown = ShownBooks(Settings(database.settings()), database.connections())
        assertThat(shown.shown.first()).isEqualTo(Shown())
        val chosen = Shown(Order.Score, saved = true, finished = true, sources = setOf("one"))
        shown.change { chosen }
        assertThat(shown.shown.first()).isEqualTo(chosen)
        database.connections().delete("one")
        assertThat(shown.shown.first()).isEqualTo(chosen.copy(sources = emptySet()))
    }

    @Test
    fun `one text and one audiobook are saved, the best and only what isn't there`() {
        fun copy(id: Long, format: String, saved: String? = null) = Copy(id, 1, "s", "k", format, saved = saved)
        val all = listOf(copy(1, "mobi"), copy(2, "pdf"), copy(3, "epub"), copy(4, "m4b"))
        assertThat(all.toSave.map { it.id }).containsExactly(3L, 4L)
        assertThat((all + copy(5, "mobi", "/there")).toSave.map { it.id }).containsExactly(4L)
    }
}
