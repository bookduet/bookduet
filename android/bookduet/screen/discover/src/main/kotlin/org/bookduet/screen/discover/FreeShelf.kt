package org.bookduet.screen.discover

import dev.zacsweers.metro.Inject
import java.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.bookduet.library.FreeBook
import org.bookduet.library.FreeBooks
import org.bookduet.server.Advice
import org.bookduet.server.BookName
import org.bookduet.server.KnownBook
import org.bookduet.sources.Genre
import org.bookduet.store.Answer
import org.bookduet.store.Answers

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

/** The books of all free libraries as one shelf, with our scores where the server knows them. */
@Inject
class FreeShelf(
    private val free: FreeBooks,
    private val advice: Advice,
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
                .map { found -> found.copy(books = (had + found.books).distinctBy { it.same }) }
        }.onEach { last = it }
    }

    /**
     * [text] empty asks for what others love, of one [genre] or of all. Then what was found the last time is there
     * until somebody answers.
     */
    fun find(
        text: String,
        languages: List<String>,
        audio: Boolean?,
        limit: Int = Some,
        genre: Genre? = null
    ): Flow<FreeFound> = flow {
        val question = listOfNotNull("free", languages.joinToString(","), audio, genre, limit).joinToString(" ")
        val old = if (text.isEmpty()) kept.to(question).first() else null
        val before = old?.let { read(it.body) }.orEmpty()
        if (before.isNotEmpty()) emit(FreeFound(hand.eachOnce(before), since = old?.at))
        var last = FreeFound()
        val language = languages.singleOrNull()
        val answers = if (genre == null) free.find(text, language, audio, limit)
        else free.ofGenre(genre, language, audio, limit)
        answers.collect { found ->
            val books = found.books.filter { languages.isEmpty() || it.found.language in languages + null }
                .map { it.toKnown() }
            val more = found.books.groupingBy { it.library.id }.eachCount().any { it.value >= limit }
            last = FreeFound(hand.eachOnce(books), found.waiting > 0, found.failed > 0, more)
            // Nothing is no reason to take away what was there.
            if (books.isNotEmpty() || before.isEmpty()) emit(last)
        }
        if (last.books.isEmpty()) {
            if (before.isNotEmpty()) emit(FreeFound(hand.eachOnce(before), false, last.failed, since = old?.at))
            return@flow
        }
        val scored = scored(last.books)
        emit(last.copy(books = scored))
        if (text.isEmpty()) {
            kept.put(Answer(question, json.encodeToString(scored.map { it.book }), clock.millis()))
        }
    }

    private suspend fun scored(books: List<Suggestion>): List<Suggestion> {
        val names = books.map { BookName(it.book.title, it.book.author, language = it.book.language) }
        val scores = advice.scores(names).lastOrNull()?.what?.scores ?: return books
        return books.zip(scores) { one, score ->
            if (score == null) one else one.copy(book = one.book.copy(score = score.score, ratings = score.ratings))
        }
    }

    private fun FreeBook.toKnown() = KnownBook(
        key, found.title, found.author, found.series, found.seriesNumber,
        found.language, found.year, found.cover, audio = audio, minutes = found.minutes
    )

    private fun read(kept: String): List<KnownBook> = try {
        json.decodeFromString(kept)
    } catch (_: SerializationException) {
        emptyList()
    }

    companion object {
        const val Some = FreeBooks.Some

        /** What one library is asked for when the best of them are to come first: what isn't here can't. */
        const val ForAList = 300
    }
}
