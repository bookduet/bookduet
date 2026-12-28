package org.bookduet.ratings

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.bookduet.server.BookName
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PhoneSweepTest {

    /** Its database stays open: what still runs when a test ends would break the next one. */
    private val phone = TestPhone()
    private val stars = TestSite("stars", place = 1)
    private val moons = TestSite("moons", place = 2)
    private val isOpen = MutableStateFlow(true)

    private inner class Sweeping(scope: CoroutineScope) {
        val sites = phone.sites(scope, stars, moons)
        private val ratings = ChosenRatings(phone.advice, sites, phone.settings)
        private val kept = KeptScores(ratings, phone.books, phone.clock, scope)
        private val open = object : AppIsOpen {
            override val now = isOpen
        }
        val sweep = PhoneSweep(ratings, kept, sites, phone.books, phone.settings, phone.clock, open, scope)
    }

    private suspend fun TestScope.sweeping(): Sweeping {
        phone.settings.set(RatingChoices.Shown, RatingChoices.Show.Yes)
        return Sweeping(backgroundScope)
    }

    private suspend fun swept() = phone.settings.of(PhoneSweep.Today).first().books

    @Test
    fun `it looks up the books nobody has seen, one by one`() = runTest {
        val (one, two) = phone.add("One", "Two", "Three")
        phone.books.setScore(two.id, 4.0, 5, at = phone.clock.millis())
        stars.says["One"] = Rated(4.3, 100)
        sweeping().sweep.sweep()
        assertThat(stars.asked.map { it.title }).containsExactly("Three", "One").inOrder()
        assertThat(phone.books.work(one.id).first()!!.ratings).isEqualTo(100)
        assertThat(swept()).isEqualTo(2)
    }

    @Test
    fun `one a site has no answer about doesn't stop the others, and isn't tried twice`() = runTest {
        phone.add("One", "Two", "Three")
        stars.chokesOn += "Two"
        val sweep = sweeping().sweep
        sweep.sweep()
        sweep.sweep()
        assertThat(stars.asked.map { it.title }).containsExactly("Three", "Two", "One").inOrder()
    }

    @Test
    fun `it has enough after a few hundred, and goes on the next day where it was`() = runTest {
        phone.add(*Array(PhoneSweep.PerDay + 5) { "Book $it" })
        // As long as this one is down, no book is looked up for good.
        moons.isDown = true
        val sweep = sweeping().sweep
        sweep.sweep()
        sweep.sweep()
        assertThat(stars.asked).hasSize(PhoneSweep.PerDay)
        phone.clock.pass(days = 1)
        sweep.sweep()
        assertThat(stars.asked).hasSize(PhoneSweep.PerDay + 5)
    }

    @Test
    fun `without a connection nothing is counted, and it goes on later the same day`() = runTest {
        phone.add(*Array(30) { "Book $it" })
        listOf(stars, moons).forEach { it.isOffline = true }
        val sweep = sweeping().sweep
        sweep.sweep()
        assertThat(swept()).isAtMost(2)
        listOf(stars, moons).forEach { it.isOffline = false }
        phone.clock.pass(minutes = 10)
        sweep.sweep()
        assertThat(stars.asked.map { it.title }.distinct().size).isAtLeast(29)
    }

    @Test
    fun `it waits until nobody wants anything for the screen`() = runTest {
        phone.add("One")
        val sweeping = sweeping()
        sweeping.sites.scores(List(20) { BookName("Seen $it", "Ann") }, look = true)
        sweeping.sweep.sweep()
        assertThat(stars.asked.last().title).isEqualTo("One")
        assertThat(stars.asked).hasSize(21)
    }

    @Test
    fun `it only does so when the phone is what asks, while the app is open`() = runTest {
        phone.add("One")
        phone.advice.there.value = true
        isOpen.value = false
        sweeping().sweep.start()
        never { stars.asked.isNotEmpty() }
        phone.advice.there.value = false
        never { stars.asked.isNotEmpty() }
        isOpen.value = true
        eventually { stars.asked.isNotEmpty() }
    }
}
