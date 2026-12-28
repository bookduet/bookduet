package org.bookduet.ratings

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.server.BookName
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChosenRatingsTest {

    private val phone = TestPhone()
    private val server = TestAdvice()
    private val stars = TestSite("stars", 1)
    private val book = listOf(BookName("Emma", "Jane Austen"))

    @After
    fun close() = phone.database.close()

    private fun CoroutineScope.ratings() = ChosenRatings(server, phone.sites(this, stars), phone.settings)

    @Test
    fun `a server is asked unless the reader wants no ratings`() = runTest {
        val ratings = backgroundScope.ratings()
        server.there.value = true
        assertThat(ratings.by.first()).isEqualTo(AskedBy.Server)
        assertThat(ratings.scores(book)).isNotNull()
        phone.settings.set(RatingChoices.Shown, RatingChoices.Show.No)
        assertThat(ratings.by.first()).isEqualTo(AskedBy.Nobody)
        assertThat(ratings.scores(book)).isNull()
        assertThat(server.asked).isEqualTo(1)
        assertThat(stars.asked).isEmpty()
    }

    @Test
    fun `without a server the phone asks, but not before the reader said yes`() = runTest {
        val ratings = backgroundScope.ratings()
        assertThat(ratings.by.first()).isEqualTo(AskedBy.Undecided)
        assertThat(ratings.scores(book)).isNull()
        never { stars.asked.isNotEmpty() }
        phone.settings.set(RatingChoices.Shown, RatingChoices.Show.Yes)
        assertThat(ratings.by.first()).isEqualTo(AskedBy.Phone)
        assertThat(ratings.scores(book)!!.looking).containsExactly(0)
        eventually { stars.asked.isNotEmpty() }
        // With no site left there are no ratings.
        stars.isReady.value = false
        assertThat(ratings.by.first()).isEqualTo(AskedBy.Nobody)
    }
}
