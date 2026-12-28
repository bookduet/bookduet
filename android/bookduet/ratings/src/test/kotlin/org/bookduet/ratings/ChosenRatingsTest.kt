package org.bookduet.ratings

import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.bookduet.server.BookName
import org.bookduet.server.Sites
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChosenRatingsTest {

    private val phone = TestPhone()
    private val server = phone.advice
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
    fun `others are asked once the server took a change of its sites`() = runTest {
        server.there.value = true
        var times = 0
        backgroundScope.launch { backgroundScope.ratings().changes.collect { times++ } }
        eventually { server.changed.subscriptionCount.value == 1 }
        server.changed.emit(Unit)
        eventually { times == 1 }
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

    @Test
    fun `without a network nobody is said to be looking, and once there is one it looks`() = runTest {
        phone.settings.set(RatingChoices.Shown, RatingChoices.Show.Yes)
        phone.online.value = false
        stars.says["Emma"] = Rated(4.3, 100)
        val ratings = backgroundScope.ratings()
        val seen = CopyOnWriteArrayList<Rating>()
        backgroundScope.launch { ratings.of(book.single()).collect { seen += it } }
        eventually { seen.isNotEmpty() }
        assertThat(seen).containsExactly(Rating.Silent)
        assertThat(stars.asked).isEmpty()
        assertThat(ratings.sites(book.single(), again = true)!!.sites.single().reply).isEqualTo(Sites.Reply.Silent)
        phone.online.value = true
        eventually { seen.last() is Rating.Known }
    }
}
