package org.bookduet.ratings

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.server.ScoreOf
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryScoresTest {

    private val phone = TestPhone()
    private val sites = phone.ratings
    private val size = LibraryScores.PartSize + 20

    @After
    fun close() = phone.database.close()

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
    fun `what was interrupted goes on where it was`() = runTest {
        val books = library()
        phone.settings.set(LibraryScores.Way, LibraryScores.Way(books[LibraryScores.PartSize - 1].id, 0))
        scores().fetch()
        assertThat(sites.questions.single()).hasSize(20)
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
