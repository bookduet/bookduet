package org.bookduet.screen.discover

import androidx.paging.testing.asSnapshot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.bookduet.ratings.AskedBy
import org.bookduet.server.BestAsked.Order
import org.bookduet.server.ScoreOf
import org.bookduet.suggestions.Known
import org.bookduet.suggestions.Suggestion
import org.bookduet.testing.suggesting.avalon
import org.bookduet.testing.suggesting.courts
import org.bookduet.testing.suggesting.found
import org.bookduet.testing.suggesting.guard
import org.bookduet.testing.suggesting.known
import org.bookduet.testing.suggesting.magician
import org.bookduet.testing.suggesting.other
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BestListsTest {

    private val phone = DiscoverPhone()
    private val all = List(120) { known("Book $it", "Author $it", 4.0, 9_000 - it) }

    @After
    fun close() = phone.database.close()

    private fun ask(filter: BestFilter = BestFilter()) = BestAsk("Sea", Order.Loved, filter)

    private suspend fun titles(filter: BestFilter = BestFilter()) =
        phone.lists.wanted(phone.lists.books(ask(filter)), flowOf(filter)).asSnapshot { scrollTo(119) }
            .map { it.book.title }

    @Test
    fun `the server's list goes on to its end, each book once`() = runTest {
        // The list moved on between two pages: what was the last of one is the first of the next.
        phone.server.best = all.take(50) + all[49] + all.drop(50)
        assertThat(titles()).isEqualTo(all.map { it.title })
    }

    @Test
    fun `the reader's own book is theirs under a shop's name of it, and there once`() = runTest {
        database().add("s", listOf(found("Wool (Wool Trilogy Series)", "Hugh Howey")), 1)
        phone.server.best = listOf(
            known("Wool", "Hugh Howey", 4.2, 15),
            known("Wool (Silo, #1)", "Hugh Howey", 4.2, 15),
            known("Shift", "Hugh Howey", 4.1, 9)
        )
        val shown = phone.lists.books(ask()).asSnapshot()
        assertThat(shown.map { it.book.title to it.yours?.work?.title })
            .containsExactly("Wool" to "Wool (Wool Trilogy Series)", "Shift" to null).inOrder()
        assertThat(phone.hand.eachOnce(phone.server.best).map { it.key }).containsNoDuplicates()
    }

    private fun database() = phone.database.books()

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
    fun `it is counted only as far as the phone knows what stays in it`() = runTest {
        suspend fun count(filter: BestFilter = BestFilter()) = phone.lists.count(ask(filter)).first()
        phone.server.best = all
        assertThat(count()).isEqualTo(120)
        phone.own("Book 0")
        phone.finish("Book 0")
        assertThat(count()).isNull()
        assertThat(count(BestFilter(unread = false))).isEqualTo(120)
        // All of a short list is there at once.
        phone.server.best = listOf(known("Book 0", "Book 0's author", 4.0, 9)) + all.drop(1).take(9)
        assertThat(count()).isEqualTo(9)
    }

    private fun booksOf(vararg titles: String, genre: String = "Fantasy") =
        titles.map { found(it, "$it's author").copy(genres = listOf(genre)) }

    private suspend fun free(order: Order = Order.Loved, genre: String? = "Fantasy") =
        phone.lists.books(BestAsk(genre, order, BestFilter(free = true))).asSnapshot().map { it.book.title }

    @Test
    fun `the reader's own books of a genre are found by any name of it`() = runTest {
        phone.own("One", genre = "det_classic")
        suspend fun best(genre: String) =
            phone.lists.books(BestAsk(genre, Order.Loved, BestFilter(yours = true))).asSnapshot().map { it.book.title }
        listOf("Детектив", "crime", "Detective").forEach { assertThat(best(it)).containsExactly("One") }
        assertThat(best("Fantasy")).isEmpty()
    }

    @Test
    fun `free books are those the free libraries have in the genre`() = runTest {
        phone.library.books = booksOf("The Hobbit") + booksOf("A fantasy of love", genre = "Romance")
        assertThat(free()).containsExactly("The Hobbit")
        assertThat(free(genre = "фэнтези")).containsExactly("The Hobbit")
        assertThat(free(genre = "Heard of by nobody")).isEmpty()
        assertThat(free(genre = null)).hasSize(2)
        assertThat(phone.lists.count(ask(BestFilter(free = true))).first()).isNull()
    }

    @Test
    fun `free books are in the order that was asked for`() = runTest {
        phone.library.books = booksOf("Unknown", "Poor", "Gem", "Loved", "High", "Liked")
        phone.server.scores = mapOf(
            "Poor" to ScoreOf("1", 2.0, 90_000),
            "Gem" to ScoreOf("2", 4.9, 12),
            "High" to ScoreOf("5", 4.8, 150),
            "Loved" to ScoreOf("3", 4.5, 50_000),
            "Liked" to ScoreOf("4", 4.2, 60_000)
        )
        assertThat(free(Order.Loved)).containsExactly("Loved", "Liked", "High", "Gem", "Poor", "Unknown").inOrder()
        // A dozen ratings prove nothing.
        assertThat(free(Order.Highest)).containsExactly("High", "Loved", "Liked", "Poor").inOrder()
        assertThat(free(Order.Gems)).containsExactly("High", "Gem").inOrder()
        // Without scores there is no order but the libraries' own.
        phone.ratings.by.value = AskedBy.Nobody
        Order.entries.forEach {
            assertThat(free(it)).containsExactly("Unknown", "Poor", "Gem", "Loved", "High", "Liked").inOrder()
        }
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
