package org.bookduet.screen.book

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.bookduet.nav.BookRef
import org.bookduet.ratings.AskedBy
import org.bookduet.ratings.Rating
import org.bookduet.ratings.Ratings
import org.bookduet.server.Asked
import org.bookduet.server.BookName
import org.bookduet.server.ScoreDetails
import org.bookduet.server.Scores
import org.bookduet.server.Sites
import org.bookduet.server.Told
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Why a book has no rating, and what comes of asking again. */
@RunWith(RobolectricTestRunner::class)
class ScoresModelTest {

    private val server = SlowServer()
    private val phone = TestParts(server)

    // The test itself keeps the main thread busy.
    @Before
    fun elsewhere() = Dispatchers.setMain(Dispatchers.Default)

    @After
    fun close() {
        phone.close()
        Dispatchers.resetMain()
    }

    private fun model(work: Long) =
        ScoresModel(phone.parts, phone.more, phone.elsewhere, BookRef.Yours(work))

    private suspend fun ScoresModel.until(what: (ScoresState) -> Boolean) =
        withTimeout(15_000) { state.first { it != null && what(it) }!! }

    @Test
    fun `it says it is looking while a slow site is asked again, though the server has no details yet`() = runBlocking {
        val model = model(phone.emma())
        assertThat(model.until { it.why.sites != null }.isUnrated).isTrue()
        server.isLooking = true
        model.askAgain()
        val now = model.until { it.rating == Rating.Looking && it.failed }
        assertThat(now.isComing).isTrue()
        assertThat(now.isOld).isFalse()
    }

    @Test
    fun `a rating that a slow site gives later is shown with what is behind it`() = runBlocking {
        val emma = phone.emma()
        val model = model(emma)
        model.until { it.isUnrated }
        server.isLate = true
        server.details.value = ScoreDetails("k", 4.1, 90, 4.0, emptyList())
        phone.database.books().setScore(emma, 4.1, 90, null)
        assertThat(model.until { it.rating is Rating.Known && !it.isComing }.details?.score).isEqualTo(4.1)
    }

    @Test
    fun `a rating this page is told of is what the lists show from then on`() = runBlocking {
        val emma = phone.emma()
        val model = model(emma)
        model.until { it.isUnrated }
        server.details.value = ScoreDetails("k", 4.1, 90, 4.0, emptyList())
        assertThat(model.until { it.details != null }.isUnrated).isFalse()
        val work = withTimeout(15_000) { phone.database.books().work(emma).first { it?.score != null }!! }
        assertThat(work.ratings).isEqualTo(90)
    }
}

/** Has no rating of any book but in [details]. */
private class SlowServer : Ratings {
    var isLooking = false

    /** Whether it says nothing new to a question it has answered. */
    var isLate = false
    val details = MutableStateFlow<ScoreDetails?>(null)

    override val by = flowOf(AskedBy.Server)
    override val changes = emptyFlow<Unit>()
    override val back = emptyFlow<Unit>()
    override val shut = flowOf(null)

    override suspend fun scores(books: List<BookName>, look: Boolean): Scores {
        val all = books.indices.toList()
        val none = books.map { null }
        return if (isLooking) Scores(none, looking = all) else Scores(none, settled = all)
    }

    override fun of(book: BookName): Flow<Rating> = emptyFlow()

    override fun behind(book: BookName): Flow<Asked<ScoreDetails>> = flow {
        val now = details.value
        emit(Asked(now?.let { Told(it, 1) }, busy = false))
        emitAll(details.filter { !isLate && it != now }.map { Asked(it?.let { new -> Told(new, 1) }, busy = false) })
    }

    override suspend fun sites(book: BookName, again: Boolean) =
        Sites(listOf(Sites.Site("a", "A site", Sites.Reply.Missing, 1)))
}
