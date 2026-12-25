package org.bookduet.screen.discover

import com.google.common.truth.Truth.assertThat
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import org.bookduet.server.ScoreOf
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FreeShelfTest {

    private val phone = TestPhone()

    init {
        phone.library.books = listOf(found("Alice", "Carroll"), found("Emma", "Austen"))
    }

    @After
    fun close() = phone.database.close()

    private suspend fun loved() = phone.free.find("", emptyList(), null).last()

    @Test
    fun `free books have the scores the server knows, and do without`() = runTest {
        phone.server.scores = mapOf("Emma" to ScoreOf("k", 4.2, 900))
        assertThat(loved().books.map { it.score }).containsExactly(null, 4.2).inOrder()
        phone.server.silent = true
        assertThat(phone.free.find("Emma", emptyList(), null).last().books).hasSize(1)
    }

    @Test
    fun `what others love is still there when no library answers, with its age`() = runTest {
        val at = phone.clock.millis()
        loved()
        phone.clock.pass(Duration.ofDays(2))
        phone.library.books = null
        val found = loved()
        assertThat(found.books).hasSize(2)
        assertThat(found.failed to found.since).isEqualTo(true to at)
        assertThat(phone.free.find("Alice", emptyList(), null).last().books).isEmpty()
    }

    @Test
    fun `a search that found nothing is tried again once a day, until it is there`() = runTest {
        val later = phone.later(backgroundScope)
        later.remember("Dune")
        phone.server.found = listOf(known("Dune"))
        later.ask()
        assertThat(later.wishes.first().single().found).isFalse()
        phone.clock.pass(Duration.ofDays(1))
        later.ask()
        assertThat(later.wishes.first().single().found).isTrue()
    }

    @Test
    fun `when nobody can be asked, the search waits for the next start`() = runTest {
        val later = phone.later(backgroundScope)
        later.remember("Dune")
        val asked = later.wishes.first()
        phone.clock.pass(Duration.ofDays(1))
        phone.server.silent = true
        phone.library.books = null
        later.ask()
        assertThat(later.wishes.first()).isEqualTo(asked)
    }
}
