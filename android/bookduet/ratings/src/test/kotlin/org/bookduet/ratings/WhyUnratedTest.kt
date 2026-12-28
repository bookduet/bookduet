package org.bookduet.ratings

import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.bookduet.library.Score
import org.bookduet.server.Asked
import org.bookduet.server.BookName
import org.bookduet.server.ScoreDetails
import org.bookduet.server.ScoreOf
import org.bookduet.server.Scores
import org.bookduet.server.Sites
import org.bookduet.server.Sites.Reply
import org.bookduet.server.Told
import org.bookduet.store.Connected
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Where a book has no rating, the reader is told why. */
@RunWith(RobolectricTestRunner::class)
class WhyUnratedTest {

    private val phone = TestPhone()
    private val server = phone.advice
    private val stars = TestSite("stars", place = 1)
    private val moons = TestSite("moons", place = 2)
    private val emma = BookName("Emma", "Jane Austen")
    private val home = Connected("home", "bookduet", "Home", addedAt = 0)

    @After
    fun close() = phone.database.close()

    private fun <T> TestScope.all(flow: Flow<T>): List<T> = CopyOnWriteArrayList<T>().also { seen ->
        backgroundScope.launch { flow.collect { seen += it } }
    }

    private fun CoroutineScope.ratings() = ChosenRatings(server, phone.sites(this, stars, moons), phone.settings)

    private suspend fun wanted() = phone.settings.set(RatingChoices.Shown, RatingChoices.Show.Yes)

    private fun scores(score: ScoreOf?, isLooking: Boolean = false, isSettled: Boolean = false) = Scores(
        listOf(score),
        listOf(0).filter { isLooking },
        listOf(0).filter { isSettled }
    )

    // One of the reader's own books.

    @Test
    fun `one's own book tells how far it is`() = runTest {
        val war = phone.add("War").single()
        val scores = phone.keptScores(backgroundScope)
        phone.ratings.looking += "War"
        phone.ratings.by.value = AskedBy.Undecided
        val seen = all(scores.of(war.id))
        eventually { seen.isNotEmpty() }
        assertThat(seen.last()).isEqualTo(Rating.Off)
        phone.ratings.beforeAnswer = { if (phone.ratings.questions.size == 3) phone.ratings.looking.clear() }
        phone.ratings.by.value = AskedBy.Phone
        eventually { seen.last() == Rating.None }
        assertThat(seen).contains(Rating.Looking)
        phone.ratings.scores["War"] = ScoreOf("", 4.3, 100)
        assertThat(scores.askAgain(war.id)).isNotNull()
        eventually { seen.last() == Rating.Known(Score(4.3, 100)) }
        phone.ratings.by.value = AskedBy.Nobody
        eventually { seen.last() == Rating.Off }
    }

    @Test
    fun `without an answer it tells how old the score is, or that there is none yet`() = runTest {
        val (war, peace) = phone.add("War", "Peace")
        val then = phone.clock.millis()
        phone.books.setScore(war.id, 4.0, 5, at = then)
        phone.clock.pass(days = 2)
        phone.ratings.by.value = AskedBy.Server
        phone.ratings.reachable = false
        val scores = phone.keptScores(backgroundScope)
        val known = all(scores.of(war.id))
        val unknown = all(scores.of(peace.id))
        eventually { known.lastOrNull() == Rating.Known(Score(4.0, 5), since = then) }
        eventually { unknown.lastOrNull() == Rating.Silent }
        phone.ratings.shut.value = home
        eventually { unknown.last() == Rating.SignIn(home) }
        assertThat(known.last()).isEqualTo(Rating.Known(Score(4.0, 5), since = then))
    }

    // One of somebody else.

    @Test
    fun `of a book that isn't the reader's the server is asked, also later while sites are`() = runTest {
        server.there.value = true
        server.answers = listOf(Told(scores(null, isLooking = true), 5))
        server.now = scores(ScoreOf("k", 4.1, 9))
        val seen = all(backgroundScope.ratings().of(emma))
        eventually { seen.lastOrNull() == Rating.Known(Score(4.1, 9)) }
        assertThat(seen.first()).isEqualTo(Rating.Looking)
    }

    @Test
    fun `what the server said before shows with its day while it is silent`() = runTest {
        server.there.value = true
        server.answers = listOf(Told(scores(ScoreOf("k", 4.1, 9)), 5, old = true))
        val seen = all(backgroundScope.ratings().of(emma))
        eventually { seen.lastOrNull() == Rating.Known(Score(4.1, 9), since = 5) }
        assertThat(seen).containsExactly(
            Rating.Looking, Rating.Known(Score(4.1, 9)), Rating.Known(Score(4.1, 9), since = 5)
        ).inOrder()
    }

    @Test
    fun `a server that wants a login says so instead of nothing`() = runTest {
        server.there.value = true
        server.answers = listOf(Told(scores(null, isLooking = true), 5, old = true))
        val ratings = backgroundScope.ratings()
        val silent = all(ratings.of(emma))
        eventually { silent.lastOrNull() == Rating.Silent }
        server.shut.value = home
        val shut = all(ratings.of(emma))
        eventually { shut.lastOrNull() == Rating.SignIn(home) }
        assertThat(server.asked).isEqualTo(0)
    }

    @Test
    fun `without a server the phone looks, and says when nobody rated it`() = runTest {
        val ratings = backgroundScope.ratings()
        val undecided = all(ratings.of(emma))
        eventually { undecided.lastOrNull() == Rating.Off }
        wanted()
        eventually { undecided.last() == Rating.None }
        assertThat(undecided).containsExactly(Rating.Off, Rating.Looking, Rating.None).inOrder()
        val known = all(ratings.of(BookName("Dracula", "Bram Stoker")).also { stars.says["Dracula"] = Rated(4.0, 7) })
        eventually { (known.lastOrNull() as? Rating.Known)?.score?.ratings == 7 }
    }

    // What the sites said.

    @Test
    fun `the phone tells what each site said, and asks those without a rating again`() = runTest {
        wanted()
        stars.says["Emma"] = Rated(4.0, 0)
        val sites = phone.sites(backgroundScope, stars, moons)
        val ratings = ChosenRatings(server, sites, phone.settings)
        assertThat(ratings.sites(emma)!!.sites.map { it.reply }).containsExactly(Reply.NotYet, Reply.NotYet)
        val _ = all(ratings.of(emma))
        eventually { ratings.sites(emma)!!.sites.map { it.reply } == listOf(Reply.Unrated, Reply.Missing) }
        sites.turn("moons", false)
        assertThat(ratings.sites(emma)!!.sites.last().reply).isEqualTo(Reply.Off)
        phone.clock.pass(days = 1)
        stars.says["Emma"] = Rated(4.0, 30)
        val rated = Sites.Site("stars", "stars", Reply.Rated, phone.clock.millis())
        eventually { ratings.sites(emma, again = true)!!.sites.first() == rated }
        assertThat(moons.asked).hasSize(1)
        // One that has a rating is left alone.
        val asked = stars.asked.size
        val _ = ratings.sites(emma, again = true)
        never { stars.asked.size > asked }
        sites.turn("moons", true)
        stars.isReady.value = false
        assertThat(ratings.sites(emma)!!.sites.first().reply).isEqualTo(Reply.SignIn)
        stars.canBeReady = false
        assertThat(ratings.sites(emma)!!.sites.map { it.id }).containsExactly("moons")
    }

    @Test
    fun `a site that is down is silent, and nobody waits long for it`() = runTest {
        wanted()
        listOf(stars, moons).forEach { it.isDown = true }
        val ratings = backgroundScope.ratings()
        eventually { ratings.sites(emma, again = true)!!.sites.all { it.reply == Reply.Silent } }
    }

    @Test
    fun `what the phone's score is made of`() = runTest {
        wanted()
        stars.says["Emma"] = Rated(4.4, 90, "https://stars.example/emma")
        moons.says["Emma"] = Rated(0.0, 0)
        val seen = all(backgroundScope.ratings().behind(emma))
        eventually { seen.lastOrNull()?.run { !busy && what != null } == true }
        assertThat(seen.first()).isEqualTo(Asked<ScoreDetails>())
        val details = seen.last().what!!
        assertThat(details.ratings to details.typical).isEqualTo(90 to Typical)
        val ours = onOurScale(Mark(stars.scale, 4.4, 90))
        assertThat(details.sources).containsExactly(
            ScoreDetails.OfSource("stars", "stars", 4.4, 5, 90, ours, "https://stars.example/emma")
        )
        assertThat(seen.last().failed).isFalse()
    }
}
