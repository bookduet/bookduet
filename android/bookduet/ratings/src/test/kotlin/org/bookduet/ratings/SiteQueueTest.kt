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

    private fun TestScope.queue() =
        SiteQueue(site, TestClock(), backgroundScope) { book, _ -> kept += book.title }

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
}
