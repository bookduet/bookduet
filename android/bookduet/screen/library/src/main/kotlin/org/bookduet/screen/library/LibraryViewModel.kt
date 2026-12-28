package org.bookduet.screen.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dev.zacsweers.metro.Inject
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bookduet.library.AuthorOnShelf
import org.bookduet.library.Opinions
import org.bookduet.library.OwnLists
import org.bookduet.library.SeriesOnShelf
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.library.Shown
import org.bookduet.library.ShownBooks
import org.bookduet.library.Undo
import org.bookduet.library.toSave
import org.bookduet.ratings.AskedBy
import org.bookduet.ratings.KeptScores
import org.bookduet.ratings.PhoneSites
import org.bookduet.ratings.RatingChoices
import org.bookduet.ratings.RatingSite
import org.bookduet.ratings.Ratings
import org.bookduet.server.Advice
import org.bookduet.sources.Saver
import org.bookduet.store.Books
import org.bookduet.store.CountedList
import org.bookduet.store.Readings
import org.bookduet.store.Work
import org.bookduet.store.isAudio

/** What saving the ticked books takes. */
data class ToSave(val bytes: Long = 0, val books: Boolean = false, val audio: Boolean = false)

data class ListsState(val lists: List<CountedList> = emptyList(), val notMyTaste: Int = 0)

/** Where the library gets it from. */
@Inject
@Suppress("LongParameterList") // One for each thing it shows.
class LibraryParts(
    val shelf: Shelf,
    val shown: ShownBooks,
    val lists: OwnLists,
    val opinions: Opinions,
    val saver: Saver,
    val books: Books,
    val readings: Readings,
    val scores: KeptScores,
    val ratings: Ratings,
    val sites: PhoneSites,
    val settings: Settings,
    val advice: Advice
)

/** The library's four parts, and the books that are ticked. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@Suppress("TooManyFunctions") // One for each thing done on the screen.
class LibraryViewModel(private val parts: LibraryParts) : ViewModel() {
    private val shelf = parts.shelf
    private val typed = parts.shown.text

    /** What is in the search field. It searches the part that is open. */
    val text: StateFlow<String> = typed
    private val searched = typed.debounce { if (it.isEmpty()) 0.milliseconds else 150.milliseconds }
        .distinctUntilChanged()
    private val asked = combine(parts.shown.shown, searched) { shown, text -> shown.copy(text = text) }
        .distinctUntilChanged()

    /** Null for the moment until the database has answered. */
    val shown: StateFlow<Shown?> = parts.shown.shown.stateIn(viewModelScope, whileShown, null)
    val books: Flow<PagingData<ShelfBook>> = asked.flatMapLatest(shelf::books).cachedIn(viewModelScope)
    val series: Flow<PagingData<SeriesOnShelf>> = searched.flatMapLatest(shelf::series).cachedIn(viewModelScope)
    val authors: Flow<PagingData<AuthorOnShelf>> = searched.flatMapLatest(shelf::authors).cachedIn(viewModelScope)
    val authorsRead: StateFlow<List<AuthorOnShelf>> = searched.flatMapLatest(shelf::authorsRead)
        .stateIn(viewModelScope, whileShown, emptyList())
    val lists: StateFlow<ListsState> = combine(parts.lists.all, parts.readings.notMyTaste(), ::ListsState)
        .stateIn(viewModelScope, whileShown, ListsState())

    private val chosen = MutableStateFlow(emptySet<Long>())

    /** The numbers of the ticked books. */
    val ticked: StateFlow<Set<Long>> = chosen
    val toSave: StateFlow<ToSave> = chosen.mapLatest { copiesToSave(it) }.map { copies ->
        ToSave(copies.sumOf { it.bytes ?: 0 }, copies.any { !it.isAudio }, copies.any { it.isAudio })
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, whileShown, ToSave())

    private val sizes = ConcurrentHashMap<Pair<String, String>, Int>()

    fun search(text: String) {
        typed.value = text
    }

    suspend fun change(how: (Shown) -> Shown) = parts.shown.change(how)

    fun tick(work: Long) = chosen.update { if (work in it) it - work else it + work }

    fun untick() {
        chosen.value = emptySet()
    }

    /** Ticks everything the list has now, also what wasn't scrolled to. */
    suspend fun tickAll() {
        chosen.value = shelf.ids(asked.first()).toSet()
    }

    suspend fun save() = parts.saver.save(copiesToSave(takeTicked()))

    suspend fun finish(): Undo = parts.opinions.finish(takeTicked().toList())

    suspend fun refuse(): Undo = parts.opinions.notMyTaste(takeTicked().toList())

    private fun takeTicked() = chosen.value.also { untick() }

    /** A whole library can be ticked, which takes a while to go through. */
    private suspend fun copiesToSave(works: Set<Long>) = withContext(Dispatchers.Default) {
        parts.books.copiesOfAll(works.toList()).groupBy { it.work }.values.flatMap { it.toSave }
    }

    /** The sites the phone could ask for ratings, as long as the reader hasn't said whether it may. */
    val sitesToAsk: StateFlow<List<RatingSite>> = combine(parts.ratings.by, parts.sites.sites) { by, sites ->
        sites.filter { by == AskedBy.Undecided && it.works }.map { it.site }
    }.stateIn(viewModelScope, whileShown, emptyList())

    fun showRatings(show: Boolean) {
        viewModelScope.launch {
            parts.settings.set(RatingChoices.Shown, if (show) RatingChoices.Show.Yes else RatingChoices.Show.No)
        }
    }

    fun seen(work: Work) = parts.scores.wanted(listOf(work))

    /** How many books a series has in all, as far as our server knows. Asked when it comes into view. */
    suspend fun sizeOf(series: SeriesOnShelf): Int? = sizes[series.name to series.author]
        ?: parts.advice.series(series.name, series.author).firstOrNull()?.what?.books?.size
            ?.also { sizes[series.name to series.author] = it }

    override fun onCleared() = search("")

    private companion object {
        val whileShown = SharingStarted.WhileSubscribed(5.seconds)
    }
}
