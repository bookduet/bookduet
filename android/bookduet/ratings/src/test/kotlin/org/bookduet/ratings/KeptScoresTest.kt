package org.bookduet.ratings

import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.bookduet.library.Score
import org.bookduet.server.ScoreOf
import org.bookduet.store.Work
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KeptScoresTest {

    private val phone = TestPhone()
    private val books = phone.books
    private val sites = phone.ratings

    @After
    fun close() = phone.database.close()

    private suspend fun two(): List<Work> = phone.add("War", "Emma")

    private suspend fun Work.now() = books.work(id).first()!!

    @Test
    fun `books on the screen are asked about once, together, and their scores kept`() = runTest {
        val (war, emma) = two()
        sites.scores["War"] = ScoreOf("k", 4.3, 100)
        val scores = phone.keptScores(backgroundScope)
        scores.wanted(listOf(war))
        scores.wanted(listOf(war, emma))
        eventually { emma.now().scoredAt != null }
        scores.wanted(listOf(war.now(), emma.now()))
        never { sites.questions.size > 1 }
        assertThat(sites.questions.single().map { it.title }).containsExactly("War", "Emma")
        assertThat(war.now().run { Triple(score, ratings, scoredAt) }).isEqualTo(Triple(4.3, 100, phone.clock.millis()))
        assertThat(emma.now().score).isNull()
    }

    @Test
    fun `it asks again while sites are being asked, and only then is a book without ratings`() = runTest {
        val (war, emma) = two()
        sites.looking += listOf("War", "Emma")
        sites.scores["War"] = ScoreOf("k", 4.0, 5)
        val meanwhile = mutableListOf<Work>()
        sites.beforeAnswer = {
            if (sites.questions.size == 2) {
                meanwhile += listOf(war.now(), emma.now())
                sites.looking.clear()
                sites.scores["War"] = ScoreOf("k", 4.3, 100)
            }
        }
        phone.keptScores(backgroundScope).wanted(listOf(war, emma))
        eventually { emma.now().scoredAt != null }
        assertThat(meanwhile.map { it.score to it.scoredAt }).containsExactly(4.0 to null, null to null).inOrder()
        assertThat(war.now().score).isEqualTo(4.3)
        assertThat(sites.questions).hasSize(2)
    }

    @Test
    fun `what is known of one book shows while sites are still asked about another`() = runTest {
        val (war, emma) = two()
        sites.looking += "Emma"
        val scores = phone.keptScores(backgroundScope)
        val seen = CopyOnWriteArrayList<Rating>()
        // The sites are through before a slow database has answered, or there would be nothing to see.
        sites.beforeAnswer = { withContext(Dispatchers.Default) { while (seen.isEmpty()) delay(5) } }
        backgroundScope.launch { scores.of(emma.id).collect { seen += it } }
        scores.wanted(listOf(war, emma))
        // It may be told that the sites were asked a moment before what they said.
        scores.of(war.id).first { it == Rating.None }
        assertThat(seen.first()).isEqualTo(Rating.Looking)
        assertThat(seen).doesNotContain(Rating.None)
    }

    @Test
    fun `when there is a network again, the books on the screen are asked about that nobody could answer`() = runTest {
        val war = two().first()
        sites.reachable = false
        val scores = phone.keptScores(backgroundScope)
        assertThat(scores.of(war.id).first { it != Rating.Looking }).isEqualTo(Rating.Silent)
        sites.reachable = true
        eventually { sites.back.subscriptionCount.value > 0 }
        sites.back.emit(Unit)
        eventually { war.now().scoredAt != null }
        val asked = sites.questions.size
        sites.back.emit(Unit)
        never { sites.questions.size > asked }
    }

    @Test
    fun `a rating that only the page of a book was told of shows in the lists too`() = runTest {
        val war = two().first()
        val scores = phone.keptScores(backgroundScope)
        scores.told(war.id, Score(4.1, 90))
        assertThat(war.now().run { score to ratings }).isEqualTo(4.1 to 90)
        // The other sites may still have to answer.
        assertThat(war.now().scoredAt).isNull()
        scores.wanted(listOf(war))
        eventually { war.now().scoredAt != null }
        scores.told(war.id, Score(4.1, 90))
        sites.by.value = AskedBy.Nobody
        eventually { war.now().score == null }
        scores.told(war.id, Score(4.1, 90))
        assertThat(war.now().score).isNull()
    }

    @Test
    fun `a book isn't without ratings when a site could not be asked`() = runTest {
        val war = two().first()
        sites.silent += "War"
        val scores = phone.keptScores(backgroundScope)
        scores.wanted(listOf(war))
        never { sites.questions.size > 1 || war.now().scoredAt != null }
        sites.silent.clear()
        eventually {
            scores.wanted(listOf(war))
            war.now().scoredAt != null
        }
    }

    @Test
    fun `what a book had already isn't written again, which would make every list read its books again`() = runTest {
        val war = two().first()
        sites.scores["War"] = ScoreOf("k", 4.3, 100)
        sites.looking += "War"
        val seen = mutableListOf<Work?>()
        backgroundScope.launch { books.work(war.id).collect { seen += it } }
        eventually { seen.isNotEmpty() }
        sites.by.value = AskedBy.Server
        phone.keptScores(backgroundScope).wanted(listOf(war))
        eventually { sites.questions.size == 5 && seen.last()?.score != null }
        assertThat(seen.map { it?.score }).containsExactly(null, 4.3).inOrder()
    }

    @Test
    fun `the books that were seen last are asked about anew, though they were seen before`() = runTest {
        val works = phone.add(*Array(45) { "Book $it" })
        val scores = phone.keptScores(backgroundScope)
        scores.wanted(works)
        eventually { works.last().now().scoredAt != null }
        // Back at the top.
        scores.wanted(works.take(3).map { it.now() })
        sites.scores["Book 1"] = ScoreOf("k", 4.3, 100)
        sites.by.value = AskedBy.Server
        eventually { works[1].now().score == 4.3 }
    }

    @Test
    fun `a book that lost its ratings loses its score`() = runTest {
        val war = two().first()
        books.setScore(war.id, 4.0, 5)
        phone.keptScores(backgroundScope).wanted(listOf(war))
        eventually { war.now().scoredAt != null }
        assertThat(war.now().score).isNull()
    }

    @Test
    fun `without an answer the old score stays, and it is asked again when it is next seen`() = runTest {
        val war = two().first()
        books.setScore(war.id, 4.0, 5)
        sites.scores["War"] = ScoreOf("k", 4.3, 100)
        sites.reachable = false
        val scores = phone.keptScores(backgroundScope)
        scores.wanted(listOf(war))
        eventually { sites.questions.size == 1 }
        assertThat(war.now().run { score to scoredAt }).isEqualTo(4.0 to null)
        sites.reachable = true
        eventually {
            scores.wanted(listOf(war))
            war.now().score == 4.3
        }
    }

    @Test
    fun `when the reader wants no ratings any more, there are none`() = runTest {
        val (war, emma) = two()
        books.setScore(war.id, 4.0, 5, at = 1)
        phone.keptScores(backgroundScope)
        never { war.now().score == null }
        sites.by.value = AskedBy.Nobody
        eventually { war.now().run { score == null && ratings == 0 && scoredAt == null } }
        assertThat(emma.now().score).isNull()
        assertThat(sites.questions).isEmpty()
    }

    @Test
    fun `after the server is gone, what it said isn't shown to a reader who is asked whether to show ratings`() =
        runTest {
            val war = two().first()
            sites.by.value = AskedBy.Server
            books.setScore(war.id, 4.0, 5, at = 1)
            phone.keptScores(backgroundScope)
            never { war.now().score == null }
            sites.by.value = AskedBy.Undecided
            eventually { war.now().score == null }
        }

    @Test
    fun `an answer that comes after the reader wanted no ratings any more is dropped`() = runTest {
        val war = two().first()
        sites.scores["War"] = ScoreOf("k", 4.3, 100)
        sites.beforeAnswer = { sites.by.value = AskedBy.Nobody }
        phone.keptScores(backgroundScope).wanted(listOf(war))
        eventually { sites.questions.size == 1 }
        never { war.now().score != null }
    }

    @Test
    fun `a day later it is asked again`() = runTest {
        val war = two().first()
        val scores = phone.keptScores(backgroundScope)
        scores.wanted(listOf(war))
        eventually { war.now().scoredAt != null }
        phone.clock.pass(days = 2)
        sites.scores["War"] = ScoreOf("k", 4.3, 100)
        eventually {
            scores.wanted(listOf(war.now()))
            war.now().score == 4.3
        }
    }

    @Test
    fun `when others are asked from now on, the books on the screen are asked about anew`() = runTest {
        val war = two().first()
        val scores = phone.keptScores(backgroundScope)
        scores.wanted(listOf(war))
        eventually { war.now().scoredAt != null }
        sites.scores["War"] = ScoreOf("k", 4.3, 100)
        sites.by.value = AskedBy.Server
        eventually { war.now().score == 4.3 }
    }
}
