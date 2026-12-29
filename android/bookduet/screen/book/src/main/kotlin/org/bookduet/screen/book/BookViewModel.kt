package org.bookduet.screen.book

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import java.time.Clock
import java.time.LocalDate
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import org.bookduet.library.Aloud
import org.bookduet.library.Country
import org.bookduet.library.FreeBooks
import org.bookduet.library.FreeEditions
import org.bookduet.library.Hearing
import org.bookduet.library.NextReads
import org.bookduet.library.Opinions
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.library.Undo
import org.bookduet.library.WhySilent
import org.bookduet.library.editionsOf
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.sync.Syncing
import org.bookduet.ratings.KeptScores
import org.bookduet.ratings.Rating
import org.bookduet.ratings.Ratings
import org.bookduet.server.Advice
import org.bookduet.server.bookName
import org.bookduet.shops.Shops
import org.bookduet.shops.ShopsWith
import org.bookduet.shops.cheapest
import org.bookduet.sources.Saver
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.Copy
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Places
import org.bookduet.store.Saving
import org.bookduet.store.Savings
import org.bookduet.store.Sittings

/** Where the page of a book gets it from. */
@Inject
class BookParts(
    val shelf: Shelf,
    val sources: Sources,
    val places: Places,
    val sittings: Sittings,
    val savings: Savings,
    val saver: Saver,
    val clock: Clock,
    val aloud: Aloud
)

/** What is known of a book beyond its copies. */
@Inject
@Suppress("LongParameterList") // One for each thing that is known.
class BookAdvice(
    val opinions: Opinions,
    val next: NextReads,
    val advice: Advice,
    val scores: KeptScores,
    val ratings: Ratings,
    val formats: Set<HistoryFormat>,
    val devices: Syncing,
    val country: Country,
    val shops: Shops,
    val free: FreeBooks
)

/** A recording that isn't the reader's. */
sealed interface Recorded {
    data object Free : Recorded

    /** The lowest price, as its shop writes it. [asOf] is when it was that, if it isn't sure that it still is. */
    data class For(val price: String, val asOf: Long? = null) : Recorded
}

data class BookState(
    val book: ShelfBook,
    /** The names of the sources, by their id. */
    val sources: Map<String, String> = emptyMap(),
    /** What is on its way to the phone, by its copy. */
    val saving: Map<Long, Saving> = emptyMap(),
    /** Whether the reader listened to it last, and didn't read. */
    val heardLast: Boolean = false,
    /** Null for the moment until it is known. */
    val rating: Rating? = null,
    /** Where a recording is to be had of a book that the reader only has to read. */
    val recorded: Recorded? = null,
    /** Why nobody can read it aloud, once that is known. */
    val silent: WhySilent? = null,
    /** When a server last said where the other devices are. */
    val checkedAt: Long? = null,
    /** The copies the app fetched, which it can take from the phone again. */
    val fetched: List<Copy> = emptyList(),
    val now: Long = 0,
    val today: LocalDate = LocalDate.EPOCH
)

/** One of the reader's books: its page and its menu. */
class BookViewModel(private val parts: BookParts, private val more: BookAdvice, private val work: Long) : ViewModel() {

    /** Null for the moment until the database has answered. */
    val state: StateFlow<BookState?> = combine(
        parts.shelf.book(work),
        parts.sources.connected,
        parts.savings.all(),
        parts.places.of(work),
        more.devices.checkedAt(work)
    ) { book, connected, saving, places, checkedAt ->
        // Not what is left of a source that was removed: its files can't be fetched again.
        val servers = connected.filter { source ->
            parts.sources.kinds.find { it.id == source.kind }?.shown?.group != SourceKind.Group.Phone
        }.map { it.id }
        book?.let {
            BookState(
                it,
                connected.associate { source -> source.id to source.name },
                saving.associateBy(Saving::copy),
                heardLast(places),
                checkedAt = checkedAt,
                fetched = it.copies.filter { copy -> copy.saved != null && copy.source in servers },
                now = parts.clock.millis(),
                today = LocalDate.now(parts.clock)
            )
        }
    }.combine(silence()) { state, silent -> state?.copy(silent = silent) }
        .combine(rating()) { state, rating -> state?.copy(rating = rating) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    /**
     * Only the page asks for it: the menu has no use for what costs shops and free libraries a question. What is known
     * stays when the page is opened again and nobody answers.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val recorded: StateFlow<Recorded?> = parts.shelf.book(work)
        .map { it?.work?.bookName()?.takeUnless { _ -> it.hasAudio } }.distinctUntilChanged()
        .flatMapLatest { name ->
            if (name == null) return@flatMapLatest flowOf(null)
            combine(
                more.shops.with(name).onStart { emit(ShopsWith()) },
                more.free.editionsOf(name.title, name.author, audio = true, language = name.language)
                    .onStart { emit(FreeEditions()) },
                ::recorded
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    private fun recorded(shops: ShopsWith, free: FreeEditions): Recorded? {
        val before = recorded.value
        return when {
            free.readings.isNotEmpty() || before == Recorded.Free && (free.busy || free.failed) -> Recorded.Free
            else -> shops.audiobooks.cheapest()?.let { Recorded.For(it, shops.asOf) }
                ?: before.takeIf { it is Recorded.For && shops.busy }
        }
    }

    private fun rating(): Flow<Rating?> = more.scores.of(work).onStart<Rating?> { emit(null) }

    /** The page doesn't wait for it. */
    private fun silence(): Flow<WhySilent?> =
        parts.aloud.of(work).map { (it as? Hearing.No)?.why }.onStart { emit(null) }

    private fun heardLast(places: List<Place>) =
        places.filter { it.device == Place.ThisDevice }.maxByOrNull { it.seenAt }?.kind == PlaceKind.Audio

    suspend fun save(copy: Copy) = parts.saver.save(listOf(copy))

    suspend fun finish(finished: Boolean): Undo =
        if (finished) more.opinions.finish(listOf(work)) else more.opinions.notFinished(listOf(work))

    suspend fun refuse(not: Boolean): Undo = more.opinions.notMyTaste(listOf(work), not)

    /** Undoing it fetches the files again. */
    suspend fun removeFromPhone(): Undo {
        val fetched = state.first { it != null }?.fetched.orEmpty()
        parts.saver.remove(fetched)
        return Undo { parts.saver.save(fetched.map { it.copy(saved = null) }) }
    }
}
