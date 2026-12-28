package org.bookduet.screen.book

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bookduet.library.Score
import org.bookduet.nav.BookRef
import org.bookduet.ratings.AskedBy
import org.bookduet.ratings.Rating
import org.bookduet.server.Asked
import org.bookduet.server.BookName
import org.bookduet.server.ScoreDetails
import org.bookduet.server.Sites
import org.bookduet.server.bookName
import org.bookduet.server.settled

data class ScoresState(
    val details: ScoreDetails? = null,
    val rating: Rating = Rating.Looking,
    /** The reader's own. */
    val stars: Int? = null,
    val failed: Boolean = false,
    val why: WhyUnrated = WhyUnrated()
) {
    /** Whether there is only to say why. */
    val isUnrated get() = details == null && (rating == Rating.None || rating == Rating.Silent)

    /** Of a book that nobody rated yet a server has no details, which looks as if it had failed. */
    val isComing get() = details == null && (rating == Rating.Looking || rating is Rating.Known && !failed)

    /** Whether nobody answers, and what there is is from before. */
    val isOld get() = failed && (details != null || rating is Rating.Known)
}

/** Why a book has no score: what each of the sites said. */
data class WhyUnrated(
    /** Null until they are known, or when the server doesn't answer. */
    val sites: List<Sites.Site>? = null,
    /** Whether the phone asked them itself. */
    val byPhone: Boolean = false,
    /** The services with a page of their own to sign in on, and whether one can. */
    val accounts: Map<String, Boolean> = emptyMap(),
    val hasAuthor: Boolean = true,
    /** While they are asked once more. */
    val isAsking: Boolean = false
) {
    /** A site finds a book by its author. Our server may also know its ISBN. */
    val isFindable get() = hasAuthor || !byPhone
    val canAsk get() = sites != null && isFindable
}

@OptIn(ExperimentalCoroutinesApi::class)
class ScoresModel(
    private val parts: BookParts,
    private val more: BookAdvice,
    private val elsewhere: ElsewhereParts,
    private val book: BookRef
) : ViewModel() {
    private val tries = MutableStateFlow(0)
    private val isAsking = MutableStateFlow(false)
    private val accounts =
        more.formats.mapNotNull { format -> format.account?.let { format.id to it.signIn.possible } }.toMap()

    /** Null for the moment most answers take. */
    val state: StateFlow<ScoresState?> = flow {
        val name = nameOf() ?: return@flow
        val scores = tries.flatMapLatest { scores(name) }
            .settled { (_, rating) -> rating == Rating.Looking }
        emitAll(
            combine(scores, stars(), isAsking) { (asked, rating, why), stars, isAsking ->
                ScoresState(asked.what, rating, stars, asked.failed, why.copy(isAsking = isAsking))
            }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    private fun scores(name: BookName): Flow<Scores> = flow {
        val times = MutableStateFlow(0)
        var sought: Score? = null
        combine(
            times.flatMapLatest { more.ratings.behind(name) }.onEach(::keep),
            rating(name).distinctUntilChanged().flatMapLatest { rating -> why(name, rating).map { rating to it } }
        ) { asked, (rating, why) -> Scores(asked, rating, why) }.collect { now ->
            val found = (now.rating as? Rating.Known)?.score
            // One that was there before has been asked about.
            if (now.asked.busy) sought = found
            if (now.asked.isNothing && found != null && found != sought) {
                // There was no rating yet when the server was asked what is behind it.
                sought = found
                times.update { it + 1 }
            } else {
                emit(now)
            }
        }
    }

    private val Asked<*>.isNothing get() = failed && what == null

    /** The lists show what this page does. */
    private suspend fun keep(asked: Asked<ScoreDetails>) {
        val now = asked.told?.takeIf { !it.old }?.what ?: return
        if (book is BookRef.Yours) more.scores.told(book.work, Score(now.score, now.ratings))
    }

    private data class Scores(val asked: Asked<ScoreDetails>, val rating: Rating, val why: WhyUnrated)

    private fun rating(name: BookName): Flow<Rating> =
        if (book is BookRef.Yours) more.scores.of(book.work) else more.ratings.of(name)

    /** Asked for only where it is shown. */
    private fun why(name: BookName, rating: Rating): Flow<WhyUnrated> = flow {
        val by = more.ratings.by.first()
        val why = WhyUnrated(null, by == AskedBy.Phone, accounts, name.author.isNotBlank())
        emit(if (rating == Rating.None || rating == Rating.Silent) why.copy(more.ratings.sites(name)?.sites) else why)
    }

    fun again() = tries.update { it + 1 }

    /** Asks the sites that had no rating once more. */
    fun askAgain() {
        if (!isAsking.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            val _ = when (book) {
                is BookRef.Yours -> more.scores.askAgain(book.work)
                is BookRef.Elsewhere -> nameOf()?.let { more.ratings.sites(it, again = true) }
            }
            isAsking.value = false
            again()
        }
    }

    /** The screen may be left right after a tap, which counts all the same. */
    fun rate(stars: Int?) {
        viewModelScope.launch(NonCancellable) {
            when (book) {
                is BookRef.Yours -> more.opinions.rate(book.work, stars)
                is BookRef.Elsewhere -> elsewhere.others.of(book.id).first()?.let { elsewhere.said.rate(it, stars) }
            }
        }
    }

    private suspend fun nameOf(): BookName? = when (book) {
        is BookRef.Yours -> parts.shelf.book(book.work).first()?.work?.bookName()
        is BookRef.Elsewhere -> elsewhere.others.of(book.id).first()?.bookName()
    }

    private fun stars(): Flow<Int?> = when (book) {
        is BookRef.Yours -> parts.shelf.book(book.work).map { it?.reading?.stars }
        is BookRef.Elsewhere -> flow {
            val other = elsewhere.others.of(book.id).first() ?: return@flow emit(null)
            emitAll(elsewhere.said.of(other).map { it?.stars?.toInt() })
        }
    }
}
