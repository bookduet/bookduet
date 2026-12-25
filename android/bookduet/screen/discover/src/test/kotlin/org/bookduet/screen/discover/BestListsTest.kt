package org.bookduet.screen.discover

import androidx.paging.testing.asSnapshot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.server.BestAsked.Order
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BestListsTest {

    private val phone = TestPhone()
    private val all = List(120) { known("Book $it", "Author $it", 4.0, 9_000 - it) }

    @After
    fun close() = phone.database.close()

    private fun ask(filter: BestFilter = BestFilter()) = BestAsk("Sea", Order.Loved, filter)

    private suspend fun titles(filter: BestFilter = BestFilter()) =
        phone.lists.books(ask(filter)).asSnapshot { scrollTo(119) }.map { it.book.title }

    @Test
    fun `the server's list goes on to its end, each book once`() = runTest {
        // The list moved on between two pages: what was the last of one is the first of the next.
        phone.server.best = all.take(50) + all[49] + all.drop(50)
        assertThat(titles()).isEqualTo(all.map { it.title })
    }

    @Test
    fun `what was refused or read isn't in it`() = runTest {
        phone.server.best = all.take(3)
        phone.said.refuse(other(all[0]))
        phone.said.read(other(all[1]))
        assertThat(titles()).containsExactly("Book 2")
        assertThat(titles(BestFilter(unread = false))).containsExactly("Book 1", "Book 2")
    }

    @Test
    fun `without a server the list is of the reader's own books, and says so`() = runTest {
        phone.server.there.value = false
        phone.own("One", "Two")
        assertThat(titles()).containsExactly("One", "Two")
        assertThat(phone.lists.count(ask()).first()).isEqualTo(2)
        assertThat(phone.lists.isOnlyYours(ask()).first()).isTrue()
        assertThat(phone.lists.isOnlyYours(ask(BestFilter(yours = true))).first()).isFalse()
    }

    @Test
    fun `free books come from the free libraries`() = runTest {
        phone.library.books = List(70) { found("Sea $it", "Author $it") }
        assertThat(titles(BestFilter(free = true))).hasSize(70)
        assertThat(phone.lists.count(ask(BestFilter(free = true))).first()).isNull()
    }

    @Test
    fun `a list that comes whole is filtered on the phone`() {
        val heard = courts.copy(audio = true, language = "en")
        fun kept(filter: BestFilter, known: Known = Known()) = filter.keeps(Suggestion(heard), known)
        assertThat(kept(BestFilter(languages = listOf("en"), audio = true, atLeast = 10_000))).isTrue()
        assertThat(kept(BestFilter(languages = listOf("ru")))).isFalse()
        assertThat(kept(BestFilter(atLeast = 50_000))).isFalse()
        assertThat(kept(BestFilter(yours = true))).isFalse()
        assertThat(kept(BestFilter(unread = false), Known(refused = setOf(Suggestion(heard).same)))).isFalse()
    }

    @Test
    fun `the note stands under a book with the score of one above it and far fewer ratings`() {
        val books = listOf(avalon, courts, guard, magician).map { Suggestion(it) }
        assertThat(lowerDespiteScore(books)).isEqualTo(3)
        assertThat(lowerDespiteScore(books.take(3))).isNull()
    }
}
