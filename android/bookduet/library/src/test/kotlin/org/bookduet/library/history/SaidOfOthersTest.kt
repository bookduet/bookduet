package org.bookduet.library.history

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.store.DuetDatabase
import org.bookduet.store.Other
import org.bookduet.store.PastGroup
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SaidOfOthersTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val books = database.pastBooks()
    private val histories =
        Histories(emptySet(), database.imports(), books, database.copying(), context, Clock.systemUTC())
    private val said = SaidOfOthers(database.imports(), books, histories, Clock.systemUTC())
    private val chaos = Other(key = "w7", title = "The Courts of Chaos", author = "Roger Zelazny")

    @After
    fun close() = database.close()

    @Test
    fun `a refused book is in "not my taste", and can come back from there`() = runTest {
        said.refuse(chaos)
        assertThat(said.refused.first()).hasSize(1)
        assertThat(books.keptOutKeys()).containsExactly("w7")
        val out = books.keptOutIn(PastGroup.Started).single()
        KeptOutBooks(books, histories).bringBack(out)
        assertThat(said.refused.first()).isEmpty()
        // That it was once refused is no sign that it was read.
        assertThat(books.pastSignals()).isEmpty()
    }

    @Test
    fun `a book read elsewhere shapes suggestions, with its stars`() = runTest {
        said.read(chaos)
        said.rate(chaos, 4)
        val signal = books.pastSignals().single()
        assertThat(signal.finished to signal.stars).isEqualTo(true to 4.0)
        assertThat(said.read.first()).hasSize(1)
    }

    @Test
    fun `each can be undone, to what it was before`() = runTest {
        val first = said.read(chaos)
        val second = said.refuse(chaos)
        assertThat(said.of(chaos).first()!!.counts).isFalse()
        second.undo()
        assertThat(said.of(chaos).first()!!.counts).isTrue()
        first.undo()
        assertThat(said.of(chaos).first()).isNull()
    }

    @Test
    fun `it is no history to show among those the reader brought`() = runTest {
        said.read(chaos)
        assertThat(books.imports().first()).isEmpty()
    }
}
