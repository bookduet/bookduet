package org.bookduet.ratings

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import org.bookduet.library.Score
import org.bookduet.library.Settings
import org.bookduet.library.choice
import org.bookduet.server.Advice
import org.bookduet.server.Asked
import org.bookduet.server.BookName
import org.bookduet.server.ScoreDetails
import org.bookduet.server.ScoreOf
import org.bookduet.server.Scores
import org.bookduet.server.Sites
import org.bookduet.server.asked
import org.bookduet.store.Connected

/** Who says what readers think of a book. */
enum class AskedBy {
    /** The reader wants no ratings. */
    Nobody,

    /** The reader hasn't been asked yet whether the phone may ask. */
    Undecided,

    /** The phone asks a few sites itself. */
    Phone,
    Server;

    /** Whether anybody is asked at all. */
    internal val asks get() = this == Phone || this == Server
}

/** What readers think of books. No screen needs to know who was asked. */
interface Ratings {
    val by: Flow<AskedBy>

    /** Comes when others are asked from now on, who may know what those before didn't. */
    val changes: Flow<Unit>

    /** Comes when there is a network again after there was none, so that those who couldn't be asked can be. */
    val back: Flow<Unit>

    /**
     * The scores that are known now, in the order of [books], or null when nobody answers. With [look] the sites are
     * asked about the rest, and asking again later gives what they said.
     */
    suspend fun scores(books: List<BookName>, look: Boolean = true): Scores?

    /** The scores of [books] in their order, once more whenever a site has said something new. Ends when all have. */
    fun scoresAsTheyCome(books: List<BookName>): Flow<List<ScoreOf?>> = flow {
        for (wait in by.first().waits) {
            delay(wait)
            val told = scores(books)
            if (told != null) emit(told.scores)
            if (told?.looking.isNullOrEmpty()) break
        }
    }.distinctUntilChanged()

    /** Our server, while it wants the reader to sign in again. */
    val shut: Flow<Connected?>

    /** The rating of a book that isn't the reader's. Of their own [KeptScores] knows it. */
    fun of(book: BookName): Flow<Rating>

    /** What the score of [book] is made of. */
    fun behind(book: BookName): Flow<Asked<ScoreDetails>>

    /**
     * What each site said of [book], or null when nobody can tell. With [again] those that had no rating are asked
     * once more first.
     */
    suspend fun sites(book: BookName, again: Boolean = false): Sites?
}

/** What is waited each time before looking whether sites have answered. */
internal val AskedBy.waits: List<Duration>
    get() = when (this) {
        AskedBy.Nobody, AskedBy.Undecided -> emptyList()
        // A question to the phone's own sites costs nothing but a look at what they said.
        AskedBy.Phone -> listOf(Duration.ZERO) + List(30) { 2.seconds } + List(30) { 10.seconds }
        AskedBy.Server -> listOf(Duration.ZERO, 10.seconds, 30.seconds, 2.minutes, 10.minutes)
    }

object RatingChoices {
    enum class Show { Undecided, Yes, No }

    val Shown = choice("ratings.show", Show.Undecided)
}

/** Our server when there is one: it asks more sites than a phone may, and shares what they say. Else the phone. */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class ChosenRatings(private val advice: Advice, private val phone: PhoneSites, settings: Settings) : Ratings {
    private val working = phone.sites.map { all -> all.filter { it.works }.map { it.site.id } }.distinctUntilChanged()

    override val by: Flow<AskedBy> =
        combine(settings.of(RatingChoices.Shown), advice.there, working) { show, isServer, sites ->
            when {
                show == RatingChoices.Show.No -> AskedBy.Nobody
                isServer -> AskedBy.Server
                show == RatingChoices.Show.Undecided -> AskedBy.Undecided
                sites.isEmpty() -> AskedBy.Nobody
                else -> AskedBy.Phone
            }
        }.distinctUntilChanged()

    override val back: Flow<Unit> = phone.connection.back

    override val changes: Flow<Unit> = merge(
        combine(by, working) { by, sites -> by to sites.takeIf { by == AskedBy.Phone } }
            .distinctUntilChanged().drop(1).map {},
        advice.changed
    )

    override suspend fun scores(books: List<BookName>, look: Boolean): Scores? = when (by.first()) {
        AskedBy.Nobody, AskedBy.Undecided -> null
        AskedBy.Phone -> phone.scores(books, look)
        AskedBy.Server -> advice.scoresNow(books, look)
    }

    override val shut: Flow<Connected?> =
        combine(by, advice.shut) { by, server -> server.takeIf { by == AskedBy.Server } }

    /** Who is asked now, once more whenever there is a network again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val turns = back.onStart { emit(Unit) }.flatMapLatest { by }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun of(book: BookName): Flow<Rating> = turns.flatMapLatest { by ->
        when (by) {
            AskedBy.Nobody, AskedBy.Undecided -> flowOf(Rating.Off)
            AskedBy.Phone -> looked(book, by.waits)
            AskedBy.Server -> flow {
                var last = Asked<Scores>()
                advice.scores(listOf(book)).asked().collect { asked ->
                    last = asked
                    emit(asked.rating())
                }
                val isOpen = last.what?.run { looking.isNotEmpty() && scores.firstOrNull() == null } == true
                if (isOpen && !last.failed) emitAll(looked(book, by.waits.drop(1)))
            }
        }
    }.distinctUntilChanged()

    private fun looked(book: BookName, waits: List<Duration>): Flow<Rating> = flow {
        for (wait in waits) {
            delay(wait)
            val told = scores(listOf(book))
            emit(told.rating())
            if (told?.looking.isNullOrEmpty()) return@flow
        }
        // It has had time enough.
        if (scores(listOf(book), look = false)?.scores?.firstOrNull() == null) emit(Rating.Silent)
    }

    /** The answer from before shows also without a connection. */
    private suspend fun Asked<Scores>.rating(): Rating {
        val now = if (failed) what?.copy(looking = emptyList()) else what
        val rating = now.rating(since = told?.at.takeIf { failed })
        return if (busy && rating !is Rating.Known) Rating.Looking else rating
    }

    /** Of the one book that was asked about. */
    private suspend fun Scores?.rating(since: Long? = null): Rating {
        val score = this?.scores?.firstOrNull()
        return when {
            score != null -> Rating.Known(Score(score.score, score.ratings), since)
            this != null && settled.isNotEmpty() -> Rating.None
            this != null && looking.isNotEmpty() -> Rating.Looking
            else -> shut.first()?.let(Rating::SignIn) ?: Rating.Silent
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun behind(book: BookName): Flow<Asked<ScoreDetails>> = by.flatMapLatest { by ->
        when (by) {
            AskedBy.Nobody, AskedBy.Undecided -> flowOf(Asked(busy = false))
            AskedBy.Phone -> flow {
                emit(phone.behind(book))
                looked(book, by.waits).collect { rating -> emit(phone.behind(book, isBusy = rating == Rating.Looking)) }
            }
            AskedBy.Server -> advice.score(book).asked()
        }
    }

    override suspend fun sites(book: BookName, again: Boolean): Sites? = when (by.first()) {
        AskedBy.Nobody, AskedBy.Undecided -> null
        AskedBy.Phone -> phone.said(book, again)
        AskedBy.Server -> advice.sites(book, again)
    }
}
