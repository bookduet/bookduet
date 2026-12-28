package org.bookduet.ratings

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.bookduet.server.BookName
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PhoneSitesTest {

    private val phone = TestPhone()
    private val stars = TestSite("stars", place = 1)
    private val moons = TestSite("moons", place = 2)
    private val emma = BookName("Emma", "Jane Austen")
    private val dracula = BookName("Dracula", "Bram Stoker")

    @After
    fun close() = phone.database.close()

    private fun CoroutineScope.sites() = phone.sites(this, moons, stars)

    private suspend fun TestScope.settled(sites: PhoneSites, vararg books: BookName) =
        eventually { sites.scores(books.toList(), look = true).settled.size == books.size }

    @Test
    fun `each site is asked once, and what they say is one score`() = runTest {
        stars.says["Emma"] = Rated(4.2, 159)
        moons.says["Emma"] = Rated(4.4, 10)
        val sites = backgroundScope.sites()
        val first = sites.scores(listOf(emma, dracula), look = true)
        assertThat(first.scores).containsExactly(null, null)
        assertThat(first.looking).containsExactly(0, 1)
        assertThat(first.settled).isEmpty()
        settled(sites, emma, dracula)
        val told = sites.scores(listOf(emma, dracula), look = true)
        assertThat(told.looking).isEmpty()
        assertThat(told.scores.map { it?.ratings }).containsExactly(169, null).inOrder()
        assertThat(told.scores.first()!!.score)
            .isEqualTo(scoreOf(listOf(Mark(stars.scale, 4.2, 159), Mark(moons.scale, 4.4, 10))))
        assertThat(stars.asked.map { it.title }).containsExactly("Emma", "Dracula").inOrder()
        assertThat(moons.asked).hasSize(2)
    }

    @Test
    fun `nobody is asked when only what is known is wanted`() = runTest {
        val told = backgroundScope.sites().scores(listOf(emma), look = false)
        assertThat(told.looking + told.settled).isEmpty()
        never { stars.asked.isNotEmpty() }
    }

    @Test
    fun `it is asked again after a month, and what it said shows until then`() = runTest {
        stars.says["Emma"] = Rated(4.2, 159)
        val sites = backgroundScope.sites()
        settled(sites, emma)
        phone.clock.pass(days = 29)
        assertThat(sites.scores(listOf(emma), look = true).settled).containsExactly(0)
        phone.clock.pass(days = 2)
        stars.says["Emma"] = Rated(4.0, 200)
        val old = sites.scores(listOf(emma), look = true)
        assertThat(old.scores.single()?.ratings to old.looking).isEqualTo(159 to listOf(0))
        settled(sites, emma)
        assertThat(sites.scores(listOf(emma), look = true).scores.single()?.ratings).isEqualTo(200)
    }

    @Test
    fun `one that is off or wants a login isn't asked, nor counted`() = runTest {
        stars.says["Emma"] = Rated(4.2, 159)
        moons.says["Emma"] = Rated(5.0, 900)
        val sites = backgroundScope.sites()
        settled(sites, emma)
        sites.turn("moons", false)
        assertThat(sites.scores(listOf(emma), look = true).scores.single()?.ratings).isEqualTo(159)
        assertThat(sites.sites.first().map { it.site.id to it.works })
            .containsExactly("stars" to true, "moons" to false).inOrder()
        stars.isReady.value = false
        val told = sites.scores(listOf(emma, dracula), look = true)
        // Nobody is left who could say that nobody rated them.
        assertThat(told.settled + told.looking).isEmpty()
        assertThat(stars.asked).hasSize(1)
    }

    @Test
    fun `a site without an answer is asked ever later, and takes no book for unrated`() = runTest {
        stars.isDown = true
        val sites = backgroundScope.sites()
        eventually { sites.scores(listOf(emma), look = true).looking.isEmpty() }
        assertThat(moons.asked).hasSize(1)
        assertThat(sites.scores(listOf(emma), look = true).settled).isEmpty()
        val asked = stars.asked.size
        assertThat(asked).isAtMost(6)
        never {
            sites.scores(listOf(emma), look = true)
            stars.asked.size > asked
        }
        stars.isDown = false
        phone.clock.pass(days = 1)
        settled(sites, emma)
    }

    @Test
    fun `who changes their mind isn't asked for any more, though books were waiting`() = runTest {
        val sites = backgroundScope.sites()
        val many = List(50) { BookName("Book $it", "Ann") }
        sites.scores(many, look = true)
        eventually { stars.asked.isNotEmpty() && moons.asked.isNotEmpty() }
        sites.turn("stars", false)
        val asked = stars.asked.size
        never { stars.asked.size > asked + 1 }
        assertThat(moons.asked.size).isGreaterThan(asked + 1)
        phone.settings.set(RatingChoices.Shown, RatingChoices.Show.No)
        val last = moons.asked.size
        never { moons.asked.size > last + 1 }
        phone.settings.set(RatingChoices.Shown, RatingChoices.Show.Yes)
        phone.advice.there.value = true
        sites.scores(many, look = true)
        never { moons.asked.size > last + 1 }
    }

    @Test
    fun `a book without an author can't be told from another, so its title is nobody's business`() = runTest {
        val file = BookName("Medical report 2024", "")
        val sites = backgroundScope.sites()
        val told = sites.scores(listOf(file), look = true)
        assertThat(told.settled to told.looking).isEqualTo(listOf(0) to emptyList<Int>())
        val _ = sites.said(file, again = true)
        never { stars.asked.isNotEmpty() }
    }

    @Test
    fun `votes without an average are no rating`() = runTest {
        stars.says["Emma"] = Rated(0.0, 40)
        moons.says["Emma"] = Rated(Double.NaN, 3)
        val sites = backgroundScope.sites()
        settled(sites, emma)
        assertThat(sites.scores(listOf(emma), look = true).scores).containsExactly(null)
    }
}
