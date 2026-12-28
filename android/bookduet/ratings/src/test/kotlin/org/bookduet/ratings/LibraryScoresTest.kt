package org.bookduet.ratings

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.server.ScoreOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryScoresTest {

    /** Its database stays open: what still runs when a test ends would break the next one. */
    private val phone = TestPhone()
    private val sites = phone.ratings
    private val size = LibraryScores.PartSize + 20

    private fun CoroutineScope.scores() = LibraryScores(sites, phone.books, phone.settings, phone.clock, this)

    private suspend fun library() = phone.add(*Array(size) { "Book $it" })

    @Test
    fun `every book gets the score that is known, whether or not it was ever seen`() = runTest {
        val books = library()
        sites.scores["Book 3"] = ScoreOf("a", 4.3, 100)
        sites.scores["Book ${size - 1}"] = ScoreOf("b", 3.9, 7)
        scores().fetch()
        assertThat(sites.questions.map { it.size }).containsExactly(LibraryScores.PartSize, 20).inOrder()
        assertThat(phone.books.work(books.last().id).first()!!.score).isEqualTo(3.9)
        val without = phone.books.work(books[4].id).first()!!
        // The server may not have asked anybody about it yet.
        assertThat(without.score to without.scoredAt).isEqualTo(null to null)
    }

    @Test
    fun `it is asked every few days, not each time the app starts`() = runTest {
        phone.add("One")
        scores().fetch()
        scores().fetch()
        assertThat(sites.questions).hasSize(1)
        phone.clock.pass(days = 4)
        scores().fetch()
        assertThat(sites.questions).hasSize(2)
    }

    @Test
    fun `a book that came since is asked about soon, also when there was none before`() = runTest {
        scores().fetch()
        phone.add("One")
        sites.scores["One"] = ScoreOf("a", 4.3, 100)
        scores().fetch()
        val two = phone.add("One", "Two").last()
        sites.scores["Two"] = ScoreOf("b", 3.9, 7)
        scores().fetch()
        assertThat(sites.questions.map { part -> part.map { it.title } }).containsExactly(listOf("One"), listOf("Two"))
        assertThat(phone.books.work(two.id).first()!!.score).isEqualTo(3.9)
    }

    @Test
    fun `what was interrupted keeps what it had, and goes on where it was`() = runTest {
        val books = library()
        sites.scores["Book 3"] = ScoreOf("a", 4.3, 100)
        sites.beforeAnswer = { sites.reachable = sites.questions.size != 2 }
        scores().fetch()
        assertThat(phone.books.work(books[3].id).first()!!.score).isEqualTo(4.3)
        scores().fetch()
        assertThat(sites.questions.map { it.size }).containsExactly(LibraryScores.PartSize, 20, 20).inOrder()
    }

    @Test
    fun `it doesn't take the place of what came in the meantime`() = runTest {
        val book = phone.add("One").single()
        sites.scores["One"] = ScoreOf("a", 4.0, 5)
        sites.beforeAnswer = { phone.books.setScore(book.id, 4.3, 100, at = 1) }
        scores().fetch()
        assertThat(phone.books.work(book.id).first()!!.score).isEqualTo(4.3)
    }

    @Test
    fun `another server is asked about all of them again`() = runTest {
        phone.add("One")
        LibraryScores(sites, phone.books, phone.settings, phone.clock, backgroundScope).start()
        sites.by.value = AskedBy.Server
        eventually { sites.questions.size == 1 }
        sites.by.value = AskedBy.Undecided
        never { sites.questions.size > 1 }
        sites.by.value = AskedBy.Server
        eventually { sites.questions.size == 2 }
    }

    @Test
    fun `it stops when nobody answers, and forgets nothing`() = runTest {
        val book = phone.add("One").single()
        phone.books.setScore(book.id, 4.0, 5)
        sites.reachable = false
        scores().fetch()
        assertThat(phone.books.work(book.id).first()!!.score).isEqualTo(4.0)
        sites.reachable = true
        scores().fetch()
        assertThat(sites.questions).hasSize(2)
    }

    @Test
    fun `only a server is asked about all books`() = runTest {
        phone.add("One")
        LibraryScores(sites, phone.books, phone.settings, phone.clock, backgroundScope).start()
        never { sites.questions.isNotEmpty() }
        sites.by.value = AskedBy.Server
        eventually { sites.questions.isNotEmpty() }
    }
}
