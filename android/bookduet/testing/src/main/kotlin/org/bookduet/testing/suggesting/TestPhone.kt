// It stands in for a whole phone, with the examples' own numbers.
@file:Suppress("MagicNumber", "TooManyFunctions")

package org.bookduet.testing.suggesting

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.bookduet.library.Country
import org.bookduet.library.FreeBooks
import org.bookduet.library.NextReads
import org.bookduet.library.RoomOpinions
import org.bookduet.library.RoomShelf
import org.bookduet.library.Settings
import org.bookduet.library.history.Histories
import org.bookduet.library.history.SaidOfOthers
import org.bookduet.ratings.AskedBy
import org.bookduet.ratings.Rating
import org.bookduet.ratings.Ratings
import org.bookduet.server.About
import org.bookduet.server.Advice
import org.bookduet.server.Asked
import org.bookduet.server.AuthorBooks
import org.bookduet.server.Authors
import org.bookduet.server.BestAsked
import org.bookduet.server.BookList
import org.bookduet.server.BookLists
import org.bookduet.server.BookName
import org.bookduet.server.Found
import org.bookduet.server.InfoSources
import org.bookduet.server.KnownBook
import org.bookduet.server.Matches
import org.bookduet.server.Offers
import org.bookduet.server.OffersAsked
import org.bookduet.server.ReadersTaste
import org.bookduet.server.ScoreDetails
import org.bookduet.server.ScoreOf
import org.bookduet.server.Scores
import org.bookduet.server.SeriesBooks
import org.bookduet.server.Sites
import org.bookduet.server.SourceChange
import org.bookduet.server.Suggestions
import org.bookduet.server.SuggestionsAsked
import org.bookduet.server.Told
import org.bookduet.sources.Catalogue
import org.bookduet.sources.Genre
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Other
import org.bookduet.store.Reading
import org.bookduet.suggestions.Bestsellers
import org.bookduet.suggestions.BooksAtHand
import org.bookduet.suggestions.Discoveries
import org.bookduet.suggestions.FreeShelf
import org.bookduet.suggestions.PhoneRows
import org.bookduet.suggestions.Rating
import org.bookduet.suggestions.ReadersWays
import org.bookduet.suggestions.SuggestionParts
import org.bookduet.suggestions.SuggestionSays

/** A phone with real parts of the app. What is outside of it, a test says. */
open class TestPhone {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    val clock = TestClock()
    val server = TestServer(clock)
    val library = TestLibrary()
    val ratings = TestRatings(server)

    val settings = Settings(database.settings())
    val next = NextReads(database.nexts(), database.tastes())
    val shelf = RoomShelf(database.books(), database.readings())
    val ways = ReadersWays(database.books(), database.nexts(), database.tastes(), Country(settings, context))
    val histories =
        Histories(emptySet(), database.imports(), database.pastBooks(), database.copying(), context, clock)
    val said = SaidOfOthers(database.imports(), database.pastBooks(), histories, clock)
    val hand = BooksAtHand(next, database.others(), said)
    val bestsellers = Bestsellers(server, ways, hand)
    val says = SuggestionSays(
        RoomOpinions(database.readings(), database.places(), clock) {},
        said,
        database.others(),
        database.pastBooks()
    )
    val free = FreeShelf(FreeBooks(library, database.books(), clock), ratings, hand, database.answers(), clock)

    fun discoveries(scope: CoroutineScope) = Discoveries(
        SuggestionParts(
            server,
            ReadersTaste(database.tastes(), database.pastBooks(), database.settings()),
            ways,
            hand,
            PhoneRows(next, shelf, ways),
            database.answers(),
            database.tastes()
        ),
        clock,
        scope
    )

    /** Puts books in the reader's library that share a genre, which other books don't. */
    suspend fun own(vararg titles: String, genre: String = "Sea") {
        val other = List(10) { found("Other $it", "Nobody $it").copy(genres = listOf("Air")) }
        database.books().add("s", titles.map { found(it, "$it's author").copy(genres = listOf(genre)) } + other, 1)
        titles.forEach { database.books().setScore(id(it), 4.0, 2_000) }
    }

    suspend fun id(title: String) = database.books().search(title).first { it.title == title }.id

    suspend fun finish(title: String) =
        database.readings().put(Reading(id(title), fraction = 1.0, finishedAt = clock.millis()))
}

fun found(title: String, author: String) = FoundBook(title, title, author, listOf(FoundFile("epub")))

fun other(book: KnownBook) = Other(key = book.key, title = book.title, author = book.author)

class TestClock : Clock() {
    private var now = Instant.parse("2026-12-24T20:00:00Z")

    fun pass(time: Duration) {
        now += time
    }

    override fun instant(): Instant = now
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
}

/** Our server. What it doesn't know, or while it is [silent], it doesn't answer. */
class TestServer(private val clock: Clock) : Advice {
    override val there = MutableStateFlow(true)
    var silent = false

    var rows = emptyList<Suggestions.Row>()
    var suggestionsAsked = 0
    var best = emptyList<KnownBook>()
    var found = emptyList<KnownBook>()
    var shops = emptyList<BookList>()
    var scores = emptyMap<String, ScoreOf>()

    private fun <T> tell(what: () -> T): Flow<Told<T>> = flow {
        if (there.value && !silent) emit(Told(what(), clock.millis()))
    }

    override fun suggestions(ask: SuggestionsAsked) = tell {
        suggestionsAsked++
        Suggestions(rows)
    }

    override fun best(ask: BestAsked) = tell {
        BookList(ask.order.name, "", best.drop(ask.skip).take(ServersPage), count = best.size)
    }

    override fun search(text: String, country: String, languages: List<String>) = tell { Found(found) }

    override fun scores(books: List<BookName>) = tell { Scores(books.map { scores[it.title] }) }

    override fun score(book: BookName): Flow<Told<ScoreDetails>> = emptyFlow()
    override suspend fun scoresNow(books: List<BookName>, look: Boolean): Scores? = null
    override suspend fun sites(book: BookName, again: Boolean): Sites? = null
    override fun about(book: BookName): Flow<Told<About>> = emptyFlow()
    override fun authors(genre: String?): Flow<Told<Authors>> = emptyFlow()
    override fun author(name: String): Flow<Told<AuthorBooks>> = emptyFlow()
    override fun series(name: String, author: String): Flow<Told<SeriesBooks>> = emptyFlow()
    override fun bestsellers(country: String) = tell { BookLists(shops) }
    override fun offers(ask: OffersAsked): Flow<Told<Offers>> = emptyFlow()
    override fun sources(): Flow<Told<InfoSources>> = emptyFlow()
    override suspend fun match(books: List<BookName>): Matches? = null
    override suspend fun change(source: String, change: SourceChange) = false

    private companion object {
        const val ServersPage = 50
    }
}

/** Our server's scores, or those the phone's own sites have given so far. */
class TestRatings(private val server: TestServer) : Ratings {
    override val by = MutableStateFlow(AskedBy.Server)
    override val changes = emptyFlow<Unit>()
    override val back = emptyFlow<Unit>()
    override val shut = flowOf(null)

    /** What sites say the next times they are asked, by title. When it is empty they have all answered. */
    val answers = ArrayDeque<Map<String, ScoreOf>>()
    val asked = mutableListOf<List<String>>()

    override suspend fun scores(books: List<BookName>, look: Boolean): Scores? {
        if (server.silent || by.value == AskedBy.Nobody) return null
        if (look) asked += books.map { it.title }
        val known = answers.removeFirstOrNull() ?: server.scores
        return if (answers.isEmpty()) Scores(books.map { known[it.title] }, settled = books.indices.toList())
        else Scores(books.map { known[it.title] }, looking = listOf(0))
    }

    override fun of(book: BookName): Flow<Rating> = emptyFlow()
    override fun behind(book: BookName): Flow<Asked<ScoreDetails>> = emptyFlow()
    override suspend fun sites(book: BookName, again: Boolean): Sites? = null
}

/** One free library. */
class TestLibrary : Sources, SourceKind, Source, Catalogue {
    var books: List<FoundBook>? = emptyList()

    override val id = "free"
    override val shown = SourceKind.Shown(0, 0, 0, SourceKind.Group.Free)
    override val signIn = null
    override suspend fun connect(answers: SourceKind.Answers) = error("unused")
    override fun open(connected: Connected, secrets: Map<String, String>) = this

    override val kinds = setOf<SourceKind>(this)
    override val connected = MutableStateFlow(listOf(Connected("library", id, "Library", addedAt = 1)))
    override suspend fun source(id: String) = this
    override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("unused")
    override suspend fun check(id: String?) = Unit
    override suspend fun remove(id: String) = Unit

    override fun books(): Flow<List<FoundBook>> = emptyFlow()
    override suspend fun open(copy: Copy): Opened = error("unused")
    override val catalogue = this

    override suspend fun find(text: String, language: String?, audio: Boolean?, limit: Int): List<FoundBook> =
        books?.filter { text in it.title }?.take(limit) ?: throw SourceProblem.NotFound()

    override suspend fun ofGenre(genre: Genre, language: String?, audio: Boolean?, limit: Int): List<FoundBook> = find(
        "",
        language,
        audio,
        Int.MAX_VALUE
    ).filter { book -> book.genres.any { Genre.of(it) == genre } }.take(limit)
}
