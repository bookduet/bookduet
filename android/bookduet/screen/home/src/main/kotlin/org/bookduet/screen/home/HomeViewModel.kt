package org.bookduet.screen.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import dev.zacsweers.metro.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Aloud
import org.bookduet.library.CloseBooks
import org.bookduet.library.Hearing
import org.bookduet.library.NextPart
import org.bookduet.library.NextReads
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.library.Shown
import org.bookduet.library.sync.Syncing
import org.bookduet.ratings.KeptScores
import org.bookduet.sources.Sources
import org.bookduet.store.Work

/** What Home shows. A part that is null or empty isn't shown. */
data class HomeState(
    val online: Boolean = true,
    val last: ShelfBook? = null,
    /** Whether that can be listened to. Null until it is known. */
    val hearing: Hearing? = null,
    val nextParts: List<NextPart> = emptyList(),
    val close: CloseBooks? = null,
    /** What to begin with, while nothing the reader has read says more. */
    val unread: List<ShelfBook> = emptyList(),
    /** Whether a server waits for the reader's place. */
    val syncs: Boolean = false,
    val noBooks: Boolean = false
)

/** Where Home gets it from. */
@Inject
class HomeParts(
    val shelf: Shelf,
    val next: NextReads,
    val sources: Sources,
    val devices: Syncing,
    val scores: KeptScores,
    val aloud: Aloud
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(private val parts: HomeParts, online: Flow<Boolean>) : ViewModel() {
    private val shelf = parts.shelf

    private class Close(val books: CloseBooks?)

    /** Null until it is worked out. In a large library that takes seconds, and the rest of Home doesn't wait for it. */
    private val close = parts.next.closeToLast(MostClose).map(::Close)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    /** Null for the moment until the database has answered. */
    val state: StateFlow<HomeState?> = online.distinctUntilChanged()
        .flatMapLatest { if (it) connected() else offline() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    /** The books on the phone, for when there is no connection. The one to go on with is above them already. */
    val saved: Flow<PagingData<ShelfBook>> = combine(
        shelf.books(Shown(saved = true)).cachedIn(viewModelScope),
        shelf.lastOpened(saved = true).map { it?.work?.id }.distinctUntilChanged()
    ) { page, last -> page.filter { it.work.id != last } }

    private val busy = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = busy

    private class Last(val book: ShelfBook?, val hearing: Hearing?)

    /** The book to go on with. Whether it can be heard is said when that is known. */
    private fun last(saved: Boolean): Flow<Last> {
        val book = shelf.lastOpened(saved)
        val heard = book.map { it?.work?.id }.distinctUntilChanged().flatMapLatest { work ->
            val hearing = work?.let(parts.aloud::of) ?: emptyFlow()
            hearing.map<_, Hearing?> { it }.onStart { emit(null) }.map { work to it }
        }
        return combine(book, heard) { last, (work, hearing) ->
            Last(last, hearing.takeIf { last?.work?.id == work })
        }
    }

    private fun connected(): Flow<HomeState> = combine(
        last(saved = false),
        parts.next.nextParts(MostParts),
        close,
        shelf.count(Shown())
    ) { last, next, close, count ->
        val above = next.map { it.book.work.id } + listOfNotNull(last.book?.work?.id)
        val others = close?.books?.run { copy(books = books.filter { it.book.work.id !in above }) }
            ?.takeIf { it.books.isNotEmpty() }
        val nothing = close != null && others == null && above.isEmpty()
        val state = HomeState(
            last = last.book,
            hearing = last.hearing,
            nextParts = next,
            close = others,
            noBooks = count == 0
        )
        state to nothing
    }.flatMapLatest { (state, nothing) ->
        if (nothing) parts.next.bestUnreadNow(MostClose).map { state.copy(unread = it) } else flowOf(state)
    }

    private fun offline(): Flow<HomeState> = combine(
        last(saved = true),
        parts.sources.connected,
        shelf.count(Shown())
    ) { last, connected, count ->
        HomeState(
            online = false,
            last = last.book,
            hearing = last.hearing,
            syncs = connected.any { it.address != null },
            noBooks = count == 0
        )
    }

    /** Asks every source what is new, and the servers where the other devices are. */
    fun check() {
        if (busy.value) return
        viewModelScope.launch {
            busy.value = true
            try {
                parts.sources.check()
                parts.devices.checkLastRead()
            } finally {
                busy.value = false
            }
        }
    }

    fun seen(works: List<Work>) = parts.scores.wanted(works)

    private companion object {
        const val MostParts = 3
        const val MostClose = 12
    }
}
