package org.bookduet.suggestions

import dev.zacsweers.metro.Inject
import java.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.bookduet.library.FreeBook
import org.bookduet.library.FreeBooks
import org.bookduet.ratings.AskedBy
import org.bookduet.ratings.Ratings
import org.bookduet.server.BookName
import org.bookduet.server.KnownBook
import org.bookduet.server.Scores
import org.bookduet.sources.Genre
import org.bookduet.store.Answer
import org.bookduet.store.Answers

/** What the reader looks for among the free books. */
data class FreeAsk(
    val text: String = "",
    /** Only what is listened to, or only what isn't. Null for both. */
    val audio: Boolean? = null,
    val language: String? = null,
    val limit: Int = FreeShelf.Some
)

/** What the free libraries have, each book once. */
data class FreeFound(
    val books: List<Suggestion> = emptyList(),
    val busy: Boolean = true,
    /** At least one library didn't answer. */
    val failed: Boolean = false,
    /** At least one library has more of them. */
    val more: Boolean = false,
    /** When this was found, if none of them answers now. */
    val since: Long? = null
)

/** The books of all free libraries as one shelf, with the ratings that sites give them. */
@Inject
class FreeShelf(
    private val free: FreeBooks,
    private val ratings: Ratings,
    private val hand: BooksAtHand,
    private val kept: Answers,
    private val clock: Clock
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * What the reader looks for, as it changes. When they want more of the same, what is there stays before it: they
     * are at its end.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun search(asked: Flow<FreeAsk>): Flow<FreeFound> {
        var before = FreeAsk()
        var last = FreeFound(busy = false)
        return asked.flatMapLatest { ask ->
            val had = if (ask.copy(limit = before.limit) == before) last.books else emptyList()
            before = ask
            if (ask.text.isBlank()) return@flatMapLatest flowOf(FreeFound(busy = false))
            find(ask.text.trim(), listOfNotNull(ask.language), ask.audio, ask.limit)
                .map { found ->
                    // The place of before, with the rating of now as soon as there is one.
                    val rated = found.books.filter { it.book.score != null }.associateBy { it.same }
                    found.copy(books = (had + found.books).distinctBy { it.same }.map { rated[it.same] ?: it })
                }
        }.onEach { last = it }
    }

    /**
     * [text] empty asks for what others love, of one [genre] or of all. Then what was found the last time is there
     * until somebody answers. The ratings come later, as sites answer.
     */
    fun find(
        text: String,
        languages: List<String>,
        audio: Boolean?,
        limit: Int = Some,
        genre: Genre? = null
    ): Flow<FreeFound> = flow {
        val question = Question(text, languages, audio, limit, genre)
        var last = FreeFound()
        catalogued(question).collect {
            last = it
            emit(it)
        }
        if (last.books.isEmpty() || last.since != null) return@flow
        // The phone asks its sites one book after the other. A server has most scores, and may be asked about all.
        val asked = if (ratings.by.first() == AskedBy.Phone) last.books.take(limit) else last.books
        ratings.scoresAsTheyCome(asked.names()).collect { told ->
            last = last.with(told)
            emit(last)
            keep(question, last)
        }
    }

    /** The same at once, for a list in which the best come first: with the scores that are known now. */
    suspend fun all(languages: List<String>, audio: Boolean?, genre: Genre?): FreeFound {
        val question = Question("", languages, audio, ForAList, genre)
        val found = catalogued(question).last()
        val scores = ratings.scores(found.books.names(), look = ratings.by.first() == AskedBy.Server)
            ?: return found
        return found.with(scores).also { if (it.since == null) keep(question, it) }
    }

    /** Whether a free library has a book that is called [text]. Null when one of them didn't answer. */
    suspend fun has(text: String): Boolean? {
        val found = catalogued(Question(text)).last()
        return if (found.books.isEmpty() && found.failed) null else found.books.isNotEmpty()
    }

    private data class Question(
        val text: String,
        val languages: List<String> = emptyList(),
        val audio: Boolean? = null,
        val limit: Int = Some,
        val genre: Genre? = null
    ) {
        val key get() = listOfNotNull("free", languages.joinToString(","), audio, genre, limit).joinToString(" ")
    }

    /** What the libraries say, with the scores that were known the last time. */
    private fun catalogued(ask: Question): Flow<FreeFound> = flow {
        val old = if (ask.text.isEmpty()) kept.to(ask.key).first() else null
        val before = old?.let { read(it.body) }.orEmpty()
        if (before.isNotEmpty()) emit(FreeFound(hand.eachOnce(before), since = old?.at))
        val rated = before.associateBy { it.key }
        var last = FreeFound()
        answers(ask).collect { found ->
            val books = found.books.filter { ask.languages.isEmpty() || it.found.language in ask.languages + null }
                .map { it.toKnown() }
                .map { book -> rated[book.key]?.let { book.copy(score = it.score, ratings = it.ratings) } ?: book }
            val more = found.books.groupingBy { it.library.id }.eachCount().any { it.value >= ask.limit }
            last = FreeFound(hand.eachOnce(books), found.waiting > 0, found.failed > 0, more)
            // Nothing is no reason to take away what was there.
            if (books.isNotEmpty() || before.isEmpty()) emit(last)
        }
        when {
            last.books.isNotEmpty() -> keep(ask, last)
            before.isNotEmpty() -> emit(FreeFound(hand.eachOnce(before), false, last.failed, since = old?.at))
        }
    }

    private fun answers(ask: Question) = with(ask) {
        val language = languages.singleOrNull()
        if (genre == null) free.find(text, language, audio, limit) else free.ofGenre(genre, language, audio, limit)
    }

    private suspend fun keep(ask: Question, found: FreeFound) {
        if (ask.text.isNotEmpty()) return
        kept.put(Answer(ask.key, json.encodeToString(found.books.map { it.book }), clock.millis()))
    }

    /** What was [told] is of the first books. A rating goes only when all sites have answered, and none gives one. */
    private fun FreeFound.with(told: Scores): FreeFound {
        val settled = told.settled.toSet()
        return copy(
            books = books.mapIndexed { index, one ->
                val score = told.scores.getOrNull(index)
                if (score == null && index !in settled) one
                else one.copy(book = one.book.copy(score = score?.score, ratings = score?.ratings ?: 0))
            }
        )
    }

    /** Who wants no ratings any more sees none from before either. */
    private suspend fun read(kept: String): List<KnownBook> = try {
        val books = json.decodeFromString<List<KnownBook>>(kept)
        if (ratings.by.first() == AskedBy.Nobody) books.map { it.copy(score = null, ratings = 0) } else books
    } catch (_: SerializationException) {
        emptyList()
    }

    companion object {
        const val Some = FreeBooks.Some

        /** What one library is asked for when the best of them are to come first: what isn't here can't. */
        const val ForAList = 300
    }
}

private fun FreeBook.toKnown() = KnownBook(
    key, found.title, found.author, found.series, found.seriesNumber,
    found.language, found.year, found.cover, audio = audio, minutes = found.minutes
)

private fun List<Suggestion>.names() = map { BookName(it.book.title, it.book.author, language = it.book.language) }
