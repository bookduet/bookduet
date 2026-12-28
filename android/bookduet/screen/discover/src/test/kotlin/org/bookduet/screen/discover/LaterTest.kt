package org.bookduet.screen.discover

import com.google.common.truth.Truth.assertThat
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.testing.suggesting.known
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LaterTest {
    private val phone = DiscoverPhone()

    @After
    fun close() = phone.database.close()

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
