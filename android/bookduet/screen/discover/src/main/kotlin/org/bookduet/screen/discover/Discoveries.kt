package org.bookduet.screen.discover

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.bookduet.server.Advice
import org.bookduet.server.Asked
import org.bookduet.server.ReadersTaste
import org.bookduet.server.Suggestions
import org.bookduet.server.Suggestions.Kind
import org.bookduet.server.Told
import org.bookduet.server.settled
import org.bookduet.store.Answer
import org.bookduet.store.Answers
import org.bookduet.store.Hidden
import org.bookduet.store.Tastes

/** The rows of one part of Discover, and how it stands with the server. */
data class Board(
    val rows: List<SuggestionRow> = emptyList(),
    val busy: Boolean = true,
    /** Whether the reader has a server that can be asked. */
    val there: Boolean = true,
    /** The server was asked and didn't answer. */
    val failed: Boolean = false,
    /** When it said what is shown, if that wasn't now. */
    val since: Long? = null
) {
    fun row(id: String): SuggestionRow? = rows.find { it.id == id }
}

/** Where the suggestions come from. */
@Inject
class SuggestionParts(
    val advice: Advice,
    val taste: ReadersTaste,
    val ways: ReadersWays,
    val hand: BooksAtHand,
    val phone: PhoneRows,
    val answers: Answers,
    val tastes: Tastes
)

/**
 * The rows that are the same on every screen that shows them. A row that was hidden and a book that was refused leave
 * them at once; what the server says of it comes the next time it is asked.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@SingleIn(AppScope::class)
@Inject
class Discoveries(private val parts: SuggestionParts, private val clock: Clock, private val scope: CoroutineScope) {
    private val json = Json { ignoreUnknownKeys = true }
    private val tries = MutableStateFlow(0)

    /** Among the reader's own books. */
    val mine: StateFlow<Board> = board(Name.Mine, parts.phone.rows, ::ownRows)

    /** Among all books there are. */
    val all: StateFlow<Board> = board(Name.All, flow { emit(emptyList()) }) { server, _ ->
        server.filter { it.kind != Kind.Pick && it.kind != Kind.FromListInShops }.sortedBy {
            when (it.kind) {
                Kind.LovedInGenres -> 0
                Kind.NowAsAudio -> 1
                else -> 2
            }
        }
    }

    /** The row that is shown as [id], with the reader's own books only when it is [yours]. */
    fun row(id: String, yours: Boolean): Flow<SuggestionRow?> = (if (yours) mine else all).map { it.row(id) }

    /** Asks the server again. */
    fun again() = tries.update { it + 1 }

    suspend fun hide(row: String) = parts.tastes.hide(Hidden(Hidden.Row, row, clock.millis()))

    suspend fun show(row: String) = parts.tastes.show(Hidden(Hidden.Row, row, 0))

    private fun board(
        name: Name,
        phone: Flow<List<SuggestionRow>>,
        order: (server: List<SuggestionRow>, phone: List<SuggestionRow>) -> List<SuggestionRow>
    ): StateFlow<Board> {
        val server = combine(parts.advice.there, tries, ::Pair).flatMapLatest { (there, _) ->
            told(name, there).map { asked ->
                Board(
                    asked.what?.rows.orEmpty().map { it.toRow() },
                    asked.busy,
                    there,
                    there && asked.failed,
                    asked.told?.at?.takeIf { asked.told?.old == true }
                )
            }
        }.settled { it.busy && it.rows.isEmpty() }
        val hidden = parts.tastes.hidden().map { all -> all.filter { it.kind == Hidden.Row }.map { it.key }.toSet() }
            .distinctUntilChanged()
        return combine(server, phone, hidden, parts.hand.known) { server, own, hidden, known ->
            val rows = order(server.rows, own).mapNotNull { it.without(known) }.filter { it.id !in hidden }
            server.copy(rows = rows.distinctBy { it.id })
        }.stateIn(scope, SharingStarted.WhileSubscribed(5.seconds), Board())
    }

    private suspend fun Suggestions.Row.toRow() = SuggestionRow(
        kind,
        about,
        parts.hand.eachOnce(books),
        reading = kind == Kind.BecauseOf && about?.let { parts.phone.isReading(it) } == true
    )

    private fun ownRows(server: List<SuggestionRow>, phone: List<SuggestionRow>): List<SuggestionRow> {
        val own = server.filter { it.kind in OfOwnBooks }
            .map { row -> row.copy(books = row.books.filter { it.yours != null }) }.filter { it.books.isNotEmpty() }
        // What the server has nothing for, the phone may.
        return (own + phone.filter { row -> own.none { it.kind == row.kind } }).sortedBy { OfOwnBooks.indexOf(it.kind) }
    }

    private fun SuggestionRow.without(known: Known): SuggestionRow? {
        // A book the reader has read can still be news as an audiobook.
        val left = books.filter { !known.isRefused(it) && (kind == Kind.NowAsAudio || !known.isRead(it)) }
        return copy(books = left).takeIf { left.isNotEmpty() }
    }

    /**
     * What the server suggests, kept under a name of its own: the question has the reader's whole taste in it, so the
     * last answer to it is nearly always the answer to another one.
     */
    private fun told(name: Name, there: Boolean): Flow<Asked<Suggestions>> = flow {
        val kept = parts.answers.to(name.key).first()
        val before = kept?.let { read(it.body) }?.let { Told(it, kept.at, old = true) }
        if (!there) return@flow emit(Asked(before, busy = false))
        emit(Asked(before))
        val question = parts.taste.asked(
            parts.ways.country.first(),
            parts.ways.languages.first(),
            if (name == Name.Mine) parts.phone.unread() else null
        )
        val asked = question.hashCode().toString()
        val isFresh = kept != null && kept.body.substringBefore('\n') == asked &&
            clock.millis() - kept.at < Fresh.inWholeMilliseconds
        if (isFresh && before != null) return@flow emit(Asked(before.copy(old = false), busy = false))
        val now = parts.advice.suggestions(question).firstOrNull { !it.old }
        if (now != null) {
            parts.answers.put(Answer(name.key, "$asked\n${json.encodeToString(now.what)}", now.at))
            // The server's client keeps each answer with its long question, and this one is kept here.
            parts.answers.forget("suggestions?", now.at + 1)
        }
        emit(Asked(now ?: before, busy = false))
    }

    /** Null for what an older version of the app kept. */
    private fun read(kept: String): Suggestions? = try {
        json.decodeFromString<Suggestions>(kept.substringAfter('\n'))
    } catch (_: SerializationException) {
        null
    }

    private enum class Name(val key: String) { Mine("discover mine"), All("discover all") }

    private companion object {
        val OfOwnBooks = listOf(Kind.Pick, Kind.LovedInGenres, Kind.BecauseOf, Kind.Short, Kind.Genre)

        /** The world's taste doesn't change by the hour, and the reader's own is part of the question. */
        val Fresh = 12.hours
    }
}
