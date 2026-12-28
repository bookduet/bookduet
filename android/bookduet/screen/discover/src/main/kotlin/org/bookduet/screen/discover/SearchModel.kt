package org.bookduet.screen.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dev.zacsweers.metro.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.library.Shown
import org.bookduet.library.Undo
import org.bookduet.ratings.KeptScores
import org.bookduet.server.Advice
import org.bookduet.server.Found
import org.bookduet.server.KnownAuthor
import org.bookduet.server.KnownBook
import org.bookduet.server.Suggestions
import org.bookduet.server.SuggestionsAsked
import org.bookduet.server.TasteSent
import org.bookduet.server.asked
import org.bookduet.store.PastBooks
import org.bookduet.store.plainText
import org.bookduet.suggestions.BooksAtHand
import org.bookduet.suggestions.FreeFound
import org.bookduet.suggestions.FreeShelf
import org.bookduet.suggestions.ReadersWays
import org.bookduet.suggestions.Suggestion

@Inject
class SearchParts(
    val shelf: Shelf,
    val past: PastBooks,
    val free: FreeShelf,
    val advice: Advice,
    val hand: BooksAtHand,
    val ways: ReadersWays,
    val later: Later,
    val scores: KeptScores
)

/** What there is for what was typed, beside the reader's own books. */
data class SearchState(
    /** What was looked for. It can be a moment behind what is typed. */
    val text: String = "",
    val free: List<Suggestion> = emptyList(),
    /** What our server knows and the reader doesn't have. */
    val other: List<Suggestion> = emptyList(),
    /** For words that say what one is in the mood for. */
    val mood: List<Suggestion> = emptyList(),
    val authors: List<AuthorAtHand> = emptyList(),
    /** Names close to what was typed. */
    val meant: List<KnownAuthor> = emptyList(),
    val genres: List<String> = emptyList(),
    /** How many of the reader's own. Null until they are counted. */
    val yours: Int? = null,
    val busy: Boolean = true,
    val there: Boolean = true,
    val failed: Boolean = false
) {
    val nothing: Boolean get() = !busy && yours == 0 &&
        free.isEmpty() && other.isEmpty() && mood.isEmpty() && authors.isEmpty() && genres.isEmpty()
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class SearchModel(private val parts: SearchParts, start: String) : ViewModel() {
    private val typed = MutableStateFlow(start)
    val text: StateFlow<String> = typed

    private val asked = typed.debounce { if (it.isBlank()) 0.milliseconds else TypingMillis.milliseconds }
        .map { it.trim() }.distinctUntilChanged()

    val yours: Flow<PagingData<ShelfBook>> = asked.flatMapLatest { text ->
        if (text.isEmpty()) return@flatMapLatest flowOf(PagingData.empty())
        // All that fit have to be sorted for it, which takes long for a word that most books have.
        val isQuick = parts.shelf.count(Shown(text = text)).first() <= QuicklySorted
        parts.shelf.books(Shown(text = text, closest = isQuick))
    }.cachedIn(viewModelScope)

    val state: StateFlow<SearchState> = asked.flatMapLatest { text ->
        if (text.isEmpty()) return@flatMapLatest flowOf(SearchState(busy = false))
        flow {
            emit(SearchState(text))
            emitAll(find(text))
        }
    }.stateIn(viewModelScope, whileShown, SearchState(busy = false))

    val genres: StateFlow<List<String>> = parts.ways.genres.stateIn(viewModelScope, whileShown, emptyList())
    val wishes: StateFlow<List<Wish>> = parts.later.wishes.stateIn(viewModelScope, whileShown, emptyList())

    /** Its rating is looked up when that is due. */
    fun seen(book: ShelfBook) = parts.scores.wanted(listOf(book.work))

    fun type(text: String) {
        typed.value = text
    }

    suspend fun remember(text: String): Undo = parts.later.remember(text)

    fun forget(text: String) {
        viewModelScope.launch { parts.later.forget(text) }
    }

    private fun find(text: String): Flow<SearchState> {
        val server = flow {
            emitAll(parts.advice.search(text, parts.ways.country.first(), parts.ways.languages.first()).asked())
        }
        val free = parts.free.find(text, emptyList(), null).onStart { emit(FreeFound()) }
        val rest = combine(mood(text), parts.hand.known, parts.advice.there, ::Triple)
        val own = combine(parts.shelf.count(Shown(text = text)), parts.ways.genres, ::Pair)
        return combine(free, server, rest, own) { free, asked, (mood, known, there), (yours, genres) ->
            val plain = plainText(text)
            val found = asked.what ?: Found(emptyList())
            val others = parts.hand.eachOnce(found.books).filter { it.yours == null }.filterNot(known::isRefused)
            val here = free.books.filterNot(known::isRefused)
            val named = (here + others).map { it.same }.toSet()
            SearchState(
                text = text,
                free = here,
                other = others.filter { one -> here.none { it.same == one.same } },
                mood = mood?.filter { it.same !in named && !known.isRefused(it) }.orEmpty(),
                authors = authors(plain, found.authors),
                meant = found.meant,
                genres = genres.filter { plain in plainText(it) },
                yours = yours,
                busy = free.busy || (there && asked.busy) || mood == null,
                there = there,
                failed = there && asked.failed
            )
        }
    }

    /** Null while more may come. A single word is a name far more often than a mood. */
    private fun mood(text: String): Flow<List<Suggestion>?> = flow {
        if (' ' !in text || !parts.advice.there.first()) return@flow emit(emptyList())
        emit(null)
        // It is a large question, for who has finished typing.
        delay(MoodMillis)
        val ways = parts.ways
        val question = SuggestionsAsked(TasteSent(words = text), ways.country.first(), ways.languages.first())
        parts.advice.suggestions(question).asked().collect { asked ->
            val books = asked.what?.asAsked().orEmpty().take(InMood)
            if (books.isNotEmpty() || !asked.busy) emit(parts.hand.eachOnce(books))
        }
    }

    /** The server's, and before them those only the reader has. */
    private suspend fun authors(plain: String, known: List<KnownAuthor>): List<AuthorAtHand> {
        val names = known.map { plainText(it.name) }.toSet()
        val own = parts.past.authorsWith(plain, MostAuthors).filter { plainText(it) !in names }
            .map { KnownAuthor(it, books = 0) }
        return (own + known).map { AuthorAtHand(it, parts.shelf.count(Shown(author = it.name)).first()) }
    }

    private companion object {
        const val MoodMillis = 700L
        const val InMood = 20
        const val MostAuthors = 5
        const val QuicklySorted = 3_000
    }
}

/**
 * The books of the genres named in the words, first those of most of them, and then in turn from each genre. None when
 * the words name no genre.
 */
internal fun Suggestions.asAsked(): List<KnownBook> =
    rows.filter { it.kind == Suggestions.Kind.Genre && it.id.substringAfter(':') in genres }
        .flatMap { it.books.withIndex() }.groupBy { it.value.key }.values
        .sortedWith(compareBy({ -it.size }, { it.first().index })).map { it.first().value }
