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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.withContext
import org.bookduet.library.Settings
import org.bookduet.server.Advice
import org.bookduet.server.Asked
import org.bookduet.server.BookName
import org.bookduet.server.ScoreDetails
import org.bookduet.server.ScoreOf
import org.bookduet.server.Scores
import org.bookduet.server.Sites
import org.bookduet.server.Told
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Connected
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
    val advice = TestAdvice()
    val online = MutableStateFlow(true)
    val connection = object : Connection {
        override val online = this@TestPhone.online
    }

    fun sites(scope: CoroutineScope, vararg sites: RatingSite) =
        PhoneSites(sites.toSet(), database.answers(), settings, clock, advice, connection, scope)

    fun keptScores(scope: CoroutineScope) = KeptScores(ratings, books, clock, scope)

    suspend fun add(vararg titles: String): List<Work> {
        books.add("s", titles.map { FoundBook(it, it, "Ann", listOf(FoundFile("epub"))) }, 1)
        return titles.map { title -> books.search(title).first { it.title == title } }
    }
}

internal class TestRatings : Ratings {
    override val by = MutableStateFlow(AskedBy.Phone)
    override val changes = by.drop(1).map {}
    override val back = MutableSharedFlow<Unit>()
    val scores = mutableMapOf<String, ScoreOf>()

    /** The titles sites are still being asked about. */
    val looking = mutableSetOf<String>()

    /** The titles some site can't be asked about now. */
    val silent = mutableSetOf<String>()
    val questions = CopyOnWriteArrayList<List<BookName>>()
    var reachable = true

    /** What happens before the next question is answered. */
    var beforeAnswer: suspend () -> Unit = {}

    override val shut = MutableStateFlow<Connected?>(null)

    override fun of(book: BookName): Flow<Rating> = error("only for books of others")

    override fun behind(book: BookName): Flow<Asked<ScoreDetails>> = error("only a screen asks")

    override suspend fun sites(book: BookName, again: Boolean): Sites? = Sites(emptyList())

    override suspend fun scores(books: List<BookName>, look: Boolean): Scores? {
        questions += books
        beforeAnswer()
        val busy = books.indices.filter { look && books[it].title in looking }
        val settled = books.indices.filter { books[it].title !in looking + silent }
        return Scores(books.map { scores[it.title] }, busy, settled).takeIf { reachable }
    }
}

/** Knows what a test [says], and is asked in no time. */
internal class TestSite(override val id: String, override val place: Int) : RatingSite {
    override val name = id
    override val about = 0
    override val outOf = 5
    override val scale = Scale(usual = 4.0, apart = 0.3, voters = 1.1, floor = 0.1, trust = 0.8)
    override val pause = 1.seconds
    override val isReady = MutableStateFlow(true)
    override var canBeReady = true
    val says = mutableMapOf<String, Rated>()
    val asked = CopyOnWriteArrayList<BookName>()
    var isDown = false
    var isOffline = false

    /** The titles it has no answer about. */
    val chokesOn = mutableSetOf<String>()
    var takes = 0.seconds

    override suspend fun find(book: BookName): Rated? {
        asked += book
        delay(takes)
        if (isDown || book.title in chokesOn) throw SourceProblem.Broken("down")
        if (isOffline) throw SourceProblem.Unreachable(id, null)
        return says[book.title]
    }
}

/** A server that knows no scores. */
internal class TestAdvice : Advice by AsksNothing {
    override val there = MutableStateFlow(false)
    override val shut = MutableStateFlow<Connected?>(null)
    override val changed = MutableSharedFlow<Unit>()
    var asked = 0

    /** What it says when it is asked for no more than that. */
    var now: Scores? = null

    /** What it answers one after the other, however often it is asked. */
    var answers = emptyList<Told<Scores>>()

    override fun scores(books: List<BookName>): Flow<Told<Scores>> = answers.asFlow()

    override suspend fun scoresNow(books: List<BookName>, look: Boolean): Scores {
        asked++
        return now ?: Scores(books.map { null })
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

    fun pass(days: Long = 0, minutes: Long = 0) {
        now += Duration.ofDays(days).plusMinutes(minutes)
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
