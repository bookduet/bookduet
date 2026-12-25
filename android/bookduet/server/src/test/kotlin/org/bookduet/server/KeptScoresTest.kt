package org.bookduet.server

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Work
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KeptScoresTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val books = database.books()
    private val questions = mutableListOf<List<BookName>>()
    private var answer: (BookName) -> ScoreOf? = { ScoreOf("k", 4.3, 100) }
    private var reachable = true

    private val advice = object : Advice by unused() {
        override fun scores(books: List<BookName>): Flow<Told<Scores>> {
            questions += books
            return if (reachable) flowOf(Told(Scores(books.map(answer)), at = 1)) else emptyFlow()
        }
    }

    private val scope = CoroutineScope(Dispatchers.Default)

    @After
    fun close() {
        scope.cancel()
        database.close()
    }

    @Test
    fun `books on the screen are asked about once, together, and their scores kept`() = runBlocking<Unit> {
        val (war, emma) = two()
        answer = { if (it.title == "War") ScoreOf("k", 4.3, 100) else null }
        val scores = KeptScores(advice, books, scope)
        scores.wanted(listOf(war))
        scores.wanted(listOf(war, emma))
        settle()
        scores.wanted(listOf(war, emma))
        settle()
        assertThat(questions.single().map { it.title }).containsExactly("War", "Emma")
        assertThat(books.work(war.id).first()!!.score).isEqualTo(4.3)
        assertThat(books.work(war.id).first()!!.ratings).isEqualTo(100)
        assertThat(books.work(emma.id).first()!!.score).isNull()
    }

    @Test
    fun `without an answer the old score stays, and it is asked again later`() = runBlocking<Unit> {
        val war = two().first()
        books.setScore(war.id, 4.0, 5)
        reachable = false
        val scores = KeptScores(advice, books, scope)
        scores.wanted(listOf(war))
        settle()
        assertThat(books.work(war.id).first()!!.score).isEqualTo(4.0)
        reachable = true
        scores.wanted(listOf(war))
        settle()
        assertThat(books.work(war.id).first()!!.score).isEqualTo(4.3)
    }

    private suspend fun two(): List<Work> {
        books.add("s", listOf("War", "Emma").map { FoundBook(it, it, "Ann", listOf(FoundFile("epub"))) }, 1)
        return listOf(1L, 2L).map { books.work(it).first()!! }
    }

    /** Until a pause and an answer are over, on the threads the app uses. */
    private suspend fun settle() = withContext(Dispatchers.Default) { delay(700) }

    private fun unused(): Advice = Proxy.newProxyInstance(
        Advice::class.java.classLoader,
        arrayOf(Advice::class.java)
    ) { _, _, _ -> error("unused") }
        as Advice
}
