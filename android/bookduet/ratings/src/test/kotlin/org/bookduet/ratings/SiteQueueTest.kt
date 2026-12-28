package org.bookduet.ratings

import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.bookduet.server.BookName
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SiteQueueTest {

    private val site = TestSite("stars", place = 1)
    private val kept = mutableListOf<String>()

    private val clock = TestClock()
    private var isOnline = true
    private var whenKept: () -> Unit = {}

    private fun TestScope.queue() = SiteQueue(site, clock, backgroundScope, { true }, { isOnline }) { book, _ ->
        whenKept()
        kept += book.title
    }

    private fun books(name: String, many: Int) = List(many) { BookName("$name $it", "Ann") }

    @Test
    fun `what was wanted last is asked first, from the top`() = runTest {
        val queue = queue()
        queue.want(books("Old", 2))
        queue.want(books("New", 2) + books("Old", 1))
        advanceTimeBy(5.seconds)
        assertThat(kept).containsExactly("New 0", "New 1", "Old 0", "Old 1").inOrder()
    }

    @Test
    fun `it is never asked faster than it allows`() = runTest {
        val queue = queue()
        queue.want(books("Book", 3))
        runCurrent()
        assertThat(kept).hasSize(1)
        advanceTimeBy(site.pause - 1.milliseconds)
        assertThat(kept).hasSize(1)
        advanceTimeBy(2.milliseconds)
        assertThat(kept).hasSize(2)
    }

    @Test
    fun `the oldest of too many are left out`() = runTest {
        val queue = queue()
        queue.want(books("Old", 150))
        queue.want(books("New", 150))
        advanceTimeBy(400.seconds)
        assertThat(kept).hasSize(200)
        assertThat(kept.last()).isEqualTo("Old 49")
    }

    @Test
    fun `one book the site chokes on doesn't keep the others waiting`() = runTest {
        site.chokesOn += "Book 0"
        val queue = queue()
        val all = books("Book", 20)
        queue.want(all)
        advanceTimeBy(60.seconds)
        assertThat(kept).containsExactlyElementsIn(all.drop(1).map { it.title }).inOrder()
        assertThat(queue.mayAnswer(all.first()) to queue.mayAnswer(all.last())).isEqualTo(false to true)
        queue.want(all.take(1))
        advanceTimeBy(60.seconds)
        assertThat(site.asked.count { it.title == "Book 0" }).isEqualTo(1)
        // Later it may have an answer.
        site.chokesOn.clear()
        clock.pass(days = 1)
        queue.want(all.take(1))
        advanceTimeBy(60.seconds)
        assertThat(kept).contains("Book 0")
    }

    @Test
    fun `whatever goes wrong with one book, the next is asked about`() = runTest {
        whenKept = {
            whenKept = {}
            error("the disk is full")
        }
        queue().want(books("Book", 2))
        advanceTimeBy(60.seconds)
        assertThat(kept).containsExactly("Book 1")
    }

    @Test
    fun `a book that is being asked about isn't asked about twice`() = runTest {
        site.takes = 5.seconds
        val queue = queue()
        queue.want(books("Book", 2))
        repeat(20) {
            advanceTimeBy(2.seconds)
            queue.want(books("Book", 2).filter { it.title !in kept })
        }
        assertThat(site.asked).hasSize(2)
        assertThat(queue.isIdle).isTrue()
    }

    @Test
    fun `it asks as soon as there is a connection again, but a silent site keeps its rest`() = runTest {
        site.isOffline = true
        isOnline = false
        val queue = queue()
        queue.want(books("Book", 2))
        advanceTimeBy(1_000.seconds)
        assertThat(queue.isAway).isTrue()
        site.isOffline = false
        isOnline = true
        queue.connected()
        assertThat(queue.isAway).isFalse()
        queue.want(books("Book", 2))
        advanceTimeBy(5.seconds)
        assertThat(kept).containsExactly("Book 0", "Book 1")
        // The site itself gives no answer, in either way.
        queue.connected()
        site.isDown = true
        queue.want(books("Refused", 2))
        runCurrent()
        val asked = site.asked.size
        queue.connected()
        advanceTimeBy(20.seconds)
        assertThat(site.asked).hasSize(asked)
        site.isDown = false
        site.isOffline = true
        advanceTimeBy(1_000.seconds)
        assertThat(queue.isAway).isTrue()
        queue.connected()
        assertThat(queue.isAway).isTrue()
    }

    @Test
    fun `a rest that has just begun ends with the connection`() = runTest {
        site.isOffline = true
        isOnline = false
        val queue = queue()
        queue.want(books("Book", 1))
        runCurrent()
        site.isOffline = false
        queue.connected()
        advanceTimeBy(2.seconds)
        assertThat(kept).containsExactly("Book 0")
    }

    @Test
    fun `without a connection it tries again before long, however long that was`() = runTest {
        site.isOffline = true
        val queue = queue()
        queue.want(books("Book", 2))
        advanceTimeBy(1_000.seconds)
        assertThat(queue.isAway).isTrue()
        assertThat(site.asked.map { it.title }.distinct()).hasSize(2)
        site.isOffline = false
        clock.pass(minutes = 2)
        queue.want(books("Book", 2))
        advanceTimeBy(10.seconds)
        assertThat(kept).containsExactly("Book 0", "Book 1")
    }

    @Test
    fun `a clock that is set back doesn't stop it`() = runTest {
        site.chokesOn += "Book 0"
        val queue = queue()
        queue.want(books("Book", 1))
        runCurrent()
        clock.pass(days = -1)
        queue.want(books("New", 1))
        advanceTimeBy(60.seconds)
        assertThat(kept).containsExactly("New 0")
    }
}
