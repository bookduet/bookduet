package org.bookduet.server

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.bookduet.store.Connected

/** An answer from the server, or the last one it gave when it can't be reached. */
data class Told<T>(val what: T, val at: Long, val old: Boolean = false)

/**
 * What our server knows about books. Every question first gives the last answer, then a new one when the server can be
 * reached. Without a server nothing comes at all, and the screens do without: see [there].
 */
@Suppress("TooManyFunctions") // One for each question.
interface Advice {
    /** Whether the reader has connected a server that can answer. */
    val there: Flow<Boolean>

    /** Our server, while it wants the reader to sign in again before it answers anything. */
    val shut: Flow<Connected?> get() = flowOf(null)

    fun scores(books: List<BookName>): Flow<Told<Scores>>

    /**
     * The same, but only what the server says now, or null when it can't be reached. With [look] it asks the sites
     * about books it knows no scores of, and says which those are.
     */
    suspend fun scoresNow(books: List<BookName>, look: Boolean): Scores?

    fun score(book: BookName): Flow<Told<ScoreDetails>>

    /**
     * What each site said about [book], or null when our server can't be reached. With [again] those that had no
     * rating are asked once more first, which takes a while.
     */
    suspend fun sites(book: BookName, again: Boolean = false): Sites?

    fun about(book: BookName): Flow<Told<About>>

    fun search(text: String, country: String, languages: List<String>): Flow<Told<Found>>

    fun best(ask: BestAsked): Flow<Told<BookList>>

    fun authors(genre: String?): Flow<Told<Authors>>

    fun author(name: String): Flow<Told<AuthorBooks>>

    fun series(name: String, author: String): Flow<Told<SeriesBooks>>

    fun bestsellers(country: String): Flow<Told<BookLists>>

    fun offers(ask: OffersAsked): Flow<Told<Offers>>

    fun suggestions(ask: SuggestionsAsked): Flow<Told<Suggestions>>

    suspend fun match(books: List<BookName>): Matches?

    fun sources(): Flow<Told<InfoSources>>

    suspend fun change(source: String, change: SourceChange): Boolean

    /** Comes when a [change] made it ask others from now on: it may know scores that it didn't before. */
    val changed: Flow<Unit> get() = emptyFlow()

    /**
     * How far our server is with looking up the ratings of all its books. Null for who isn't its owner, and when it
     * can't be reached.
     */
    suspend fun library(): Library? = null

    /** Whether it looks them up from now on. False when it didn't take it. */
    suspend fun rateLibrary(on: Boolean): Boolean = false
}

data class BestAsked(
    val genre: String? = null,
    val order: Order = Order.Loved,
    /** One rating site's own list, or all combined. */
    val from: String? = null,
    val languages: List<String> = emptyList(),
    val atLeast: Int = 0,
    val audio: Boolean = false,
    /** How many of the list were had already: the server gives it in pieces. */
    val skip: Int = 0
) {
    /** Many happy readers, the highest score whatever the number, or few readers and a high score. */
    enum class Order { Loved, Highest, Gems }
}
