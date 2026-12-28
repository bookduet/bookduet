package org.bookduet.ratings

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import java.lang.reflect.Proxy
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.withContext
import org.bookduet.library.Settings
import org.bookduet.server.Advice
import org.bookduet.server.BookName
import org.bookduet.server.ScoreOf
import org.bookduet.server.Scores
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Work

/** A phone's database, and [ratings] that a test decides. */
internal class TestPhone {
    val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    val books = database.books()
    val settings = Settings(database.settings())
    val clock = TestClock()
    val ratings = TestRatings()

    fun keptScores(scope: CoroutineScope) = KeptScores(ratings, books, clock, scope)

    suspend fun add(vararg titles: String): List<Work> {
        books.add("s", titles.map { FoundBook(it, it, "Ann", listOf(FoundFile("epub"))) }, 1)
        return titles.map { title -> books.search(title).first { it.title == title } }
    }
}

internal class TestRatings : Ratings {
    override val by = MutableStateFlow(AskedBy.Undecided)
    val scores = mutableMapOf<String, ScoreOf>()

    /** The titles sites are still being asked about. */
    val looking = mutableSetOf<String>()

    /** The titles some site can't be asked about now. */
    val silent = mutableSetOf<String>()
    val questions = CopyOnWriteArrayList<List<BookName>>()
    var reachable = true

    /** What happens before the next question is answered. */
    var beforeAnswer: suspend () -> Unit = {}

    override suspend fun scores(books: List<BookName>, look: Boolean): Scores? {
        questions += books
        beforeAnswer()
        val busy = books.indices.filter { look && books[it].title in looking }
        val settled = books.indices.filter { books[it].title !in looking + silent }
        return Scores(books.map { scores[it.title] }, busy, settled).takeIf { reachable }
    }
}

/** A server that knows no scores. */
internal class TestAdvice : Advice by AsksNothing {
    override val there = MutableStateFlow(false)
    var asked = 0

    override suspend fun scoresNow(books: List<BookName>, look: Boolean): Scores {
        asked++
        return Scores(books.map { null })
    }
}

private val AsksNothing = Proxy.newProxyInstance(
    Advice::class.java.classLoader,
    arrayOf(Advice::class.java)
) { _, asked, _ ->
    error("${asked.name} isn't expected")
} as Advice

internal class TestClock : Clock() {
    private var now = Instant.parse("2026-12-28T10:00:00Z")

    fun pass(days: Long) {
        now += Duration.ofDays(days)
    }

    override fun instant(): Instant = now
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
}

/** The app's waiting takes no time here, but its database does. */
internal suspend fun TestScope.eventually(isSo: suspend () -> Boolean) {
    assertWithMessage("in the end").that(comes(isSo)).isTrue()
}

internal suspend fun TestScope.never(isSo: suspend () -> Boolean) {
    assertWithMessage("ever").that(comes(isSo, Moments / 10)).isFalse()
}

private suspend fun TestScope.comes(isSo: suspend () -> Boolean, moments: Int = Moments): Boolean {
    repeat(moments) {
        testScheduler.advanceTimeBy(1.seconds)
        withContext(Dispatchers.Default) { delay(5) }
        if (isSo()) return true
    }
    return false
}

private const val Moments = 1_000
