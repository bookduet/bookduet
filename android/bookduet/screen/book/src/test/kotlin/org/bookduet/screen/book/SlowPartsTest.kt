package org.bookduet.screen.book

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.bookduet.nav.BookRef
import org.bookduet.store.Reading
import org.bookduet.store.Taste
import org.bookduet.store.Tastes
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SlowPartsTest {

    /** Working out close books looks at the reader's tastes, and here it waits for them for ever. */
    private val phone = TestParts(tastes = { tastes ->
        object : Tastes by tastes {
            override fun all() = flow<List<Taste>> { awaitCancellation() }
        }
    })

    // The test itself keeps the main thread busy.
    @Before
    fun elsewhere() = Dispatchers.setMain(Dispatchers.Default)

    @After
    fun close() {
        phone.close()
        Dispatchers.resetMain()
    }

    private suspend fun emma() =
        phone.emma().also { phone.database.readings().put(Reading(it, fraction = 1.0, finishedAt = 1)) }

    @Test
    fun `what the phone knows of a book is there before the ones like it are worked out`() = runBlocking {
        val about = AboutViewModel(phone.parts, phone.more, phone.database.others(), BookRef.Yours(emma()))
        assertThat(withTimeout(5_000) { about.state.first { it != null } }?.title).isEqualTo("Emma")
    }

    @Test
    fun `a finished book is there before the next one is worked out`() = runBlocking {
        val finished = FinishedViewModel(phone.parts, phone.more, emma())
        assertThat(withTimeout(5_000) { finished.state.first { it != null } }?.book?.work?.title).isEqualTo("Emma")
    }
}
