package org.bookduet.screen.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import java.time.Clock
import java.time.LocalDate
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import org.bookduet.library.FreeBooks
import org.bookduet.library.Shelf
import org.bookduet.library.Shown
import org.bookduet.nav.BookRef
import org.bookduet.ratings.KeptScores
import org.bookduet.server.Suggestions.Kind
import org.bookduet.store.Other
import org.bookduet.suggestions.Board
import org.bookduet.suggestions.BooksAtHand
import org.bookduet.suggestions.Discoveries
import org.bookduet.suggestions.FreeAsk
import org.bookduet.suggestions.FreeFound
import org.bookduet.suggestions.FreeShelf
import org.bookduet.suggestions.Known
import org.bookduet.suggestions.ReadersWays
import org.bookduet.suggestions.Suggestion
import org.bookduet.suggestions.SuggestionRow
import org.bookduet.suggestions.SuggestionSays

internal val whileShown = SharingStarted.WhileSubscribed(5.seconds)

/** Where the four parts of Discover get it from. */
@Inject
@Suppress("LongParameterList") // One for each thing Discover shows.
class DiscoverParts(
    val discoveries: Discoveries,
    val shops: ShopFinds,
    val free: FreeShelf,
    val libraries: FreeBooks,
    val hand: BooksAtHand,
    val ways: ReadersWays,
    val later: Later,
    val says: SuggestionSays,
    val shelf: Shelf,
    val scores: KeptScores,
    val clock: Clock,
    /** For what goes on when the screen it was asked on is gone. */
    val scope: CoroutineScope
)

/** The free books: what others love while nothing is typed, else [found]. */
data class FreeState(
    val ask: FreeAsk = FreeAsk(),
    val languages: List<String> = emptyList(),
    val libraries: Int? = null,
    val loved: FreeFound = FreeFound(),
    val heard: FreeFound = FreeFound(),
    val found: FreeFound = FreeFound()
)

/** What there is to read next among the reader's own books. */
data class MineState(
    val board: Board,
    /** Searches that found nothing once, and would now. */
    val arrived: List<String> = emptyList(),
    val likedBy: Map<String, Int> = emptyMap(),
    /** Whether there is any book here at all. */
    val hasBooks: Boolean = true,
    /** Those the reader likes, for the lists of the best. */
    val genres: List<String> = emptyList()
)

/** What the shops have for this reader. */
data class ShopsState(
    val country: String = "",
    val new: SuggestionRow? = null,
    val listed: List<InShop> = emptyList(),
    val board: Board = Board()
) {
    val isEmpty: Boolean get() = board.there && !board.busy && new == null && listed.isEmpty()
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class DiscoverModel(private val parts: DiscoverParts) : ViewModel() {
    val today: LocalDate get() = LocalDate.now(parts.clock)
    val mine: StateFlow<Board> = parts.discoveries.mine
    val all: StateFlow<Board> = parts.discoveries.all
    val genres: StateFlow<List<String>> = parts.ways.genres.stateIn(viewModelScope, whileShown, emptyList())
    val arrived: StateFlow<List<String>> = parts.later.wishes.map { all -> all.filter { it.found }.map { it.text } }
        .stateIn(viewModelScope, whileShown, emptyList())

    /** How many of the books they liked are by whom, by plain name. */
    val likedBy: StateFlow<Map<String, Int>> = flow { emit(parts.says.likedBy()) }
        .stateIn(viewModelScope, whileShown, emptyMap())

    /** Null until they are counted. */
    val hasBooks: StateFlow<Boolean?> = parts.shelf.count(Shown()).map { it > 0 }
        .stateIn(viewModelScope, whileShown, null)

    private val asked = MutableStateFlow(FreeAsk())

    val free: StateFlow<FreeState> = combine(
        asked,
        parts.ways.languages,
        parts.libraries.libraries.map { it.size },
        loved(audio = false),
        loved(audio = true)
    ) { ask, languages, libraries, loved, heard -> FreeState(ask, languages, libraries, loved, heard) }
        .let { state ->
            combine(
                state,
                search(),
                parts.hand.known
            ) { free, found, known -> free.copy(found = found) - known }
        }
        .stateIn(viewModelScope, whileShown, FreeState())

    val shops: StateFlow<ShopsState> =
        combine(parts.ways.country, parts.shops.listed, parts.discoveries.all) { country, listed, board ->
            ShopsState(country, board.rows.find { it.kind == Kind.NewByAuthors }, listed, board)
        }.stateIn(viewModelScope, whileShown, ShopsState())

    fun ask(how: (FreeAsk) -> FreeAsk) = asked.update(how)

    /** Asks for more of what was typed, unless there is no more. */
    fun more() = asked.update { ask ->
        val found = free.value.found
        if (found.busy || !found.more) ask else ask.copy(limit = ask.limit + FreeShelf.Some)
    }

    fun again() = parts.discoveries.again()

    suspend fun open(one: Suggestion): BookRef = parts.hand.open(one)

    /** Looks up the ratings of the reader's own books in [rows], those that come first. */
    fun seen(rows: List<SuggestionRow>) = parts.scores.wanted(
        rows.flatMap { it.books.take(AtFirst) }.mapNotNull { it.yours?.work }.distinctBy { it.id }
    )

    /** Those of the first page stay while other ones are typed for. */
    private fun loved(audio: Boolean): Flow<FreeFound> = asked.map { it.language }.distinctUntilChanged()
        .flatMapLatest { language -> parts.free.find("", listOfNotNull(language), audio) }

    private fun search(): Flow<FreeFound> = parts.free.search(
        asked.debounce { if (it.text.isBlank()) 0.milliseconds else TypingMillis.milliseconds }.distinctUntilChanged()
    )

    private operator fun FreeState.minus(known: Known): FreeState {
        fun FreeFound.wanted() = copy(books = books.filterNot(known::isRefused))
        return copy(loved = loved.wanted(), heard = heard.wanted(), found = found.wanted())
    }
}

internal const val TypingMillis = 300L

/** How many books of a row one sees without much scrolling. */
private const val AtFirst = 8

/** A book on the reader's list that a shop has. */
data class InShop(val book: Other, val shop: String, val price: String?)
