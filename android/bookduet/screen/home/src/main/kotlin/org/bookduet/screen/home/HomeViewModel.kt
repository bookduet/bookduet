package org.bookduet.screen.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.library.Shown
import org.bookduet.library.sync.Syncing
import org.bookduet.ratings.KeptScores
import org.bookduet.sources.Sources
import org.bookduet.store.Work
import org.bookduet.suggestions.BooksAtHand

/** What Home shows. A part without anything to say isn't there. */
data class HomeState(
    val pieces: List<Piece> = emptyList(),
    val online: Boolean = true,
    /** Whether a server waits for the reader's place. */
    val syncs: Boolean = false,
    val noBooks: Boolean = false
)

/** Where Home gets it from. */
@Inject
class HomeParts(
    val own: OwnPieces,
    val suggested: SuggestedPieces,
    val shelf: Shelf,
    val settings: Settings,
    val sources: Sources,
    val devices: Syncing,
    val scores: KeptScores,
    val hand: BooksAtHand
) {
    @Suppress("CyclomaticComplexMethod") // One for each part, and none can be forgotten.
    fun of(part: HomePart, online: Boolean): Flow<List<Piece>> = when (part) {
        HomePart.Continue -> own.goOn(saved = !online)
        HomePart.Week -> own.week()
        HomePart.Pick -> suggested.pick()
        HomePart.Series -> own.series()
        HomePart.BecauseOf -> suggested.becauseOf()
        HomePart.Loved -> suggested.loved()
        HomePart.Bestsellers -> suggested.bestsellers()
        HomePart.Added -> own.added()
        HomePart.Wanted -> own.wanted()
        HomePart.Authors -> own.authors()
        HomePart.Short -> suggested.short()
        HomePart.Audio -> suggested.audio()
        HomePart.Passage -> own.passage()
        HomePart.Saved -> own.saved()
        HomePart.Free -> suggested.free()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(private val parts: HomeParts, online: Flow<Boolean>) : ViewModel() {

    /** What each part said last, for who comes back to Home. */
    private val last = ConcurrentHashMap<Pair<HomePart, Boolean>, List<Piece>>()

    internal val now: Flow<HomeState> =
        combine(online.distinctUntilChanged(), parts.settings.of(HomePart.Chosen), ::Pair)
            .flatMapLatest { (online, chosen) ->
                val shown = if (online) chosen else (chosen.filter { it.offline } + HomePart.Saved).distinct()
                combine(piecesOf(shown, online), parts.sources.connected, parts.shelf.count(Shown())) {
                        pieces, connected, count ->
                    HomeState(pieces, online, !online && connected.any { it.address != null }, noBooks = count == 0)
                }
            }

    /** Null for the moment until the database has answered. */
    val state: StateFlow<HomeState?> = now.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    private val busy = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = busy

    /** Home doesn't wait for what takes longer: in a large library that can be seconds. */
    private fun piecesOf(shown: List<HomePart>, online: Boolean): Flow<List<Piece>> {
        val each = shown.map { part ->
            val said = part to online
            val now = parts.of(part, online).onEach { last[said] = it }
            if (part.quick) now else now.onStart { emit(last[said].orEmpty()) }
        }
        return if (each.isEmpty()) flowOf(emptyList()) else combine(each) { it.toList().flatten() }
            .map { it.eachOnce() }.distinctUntilChanged()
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

    /** Looks up the ratings of the books in [pieces], those that come first. */
    fun seen(pieces: List<Piece>) = parts.scores.wanted(pieces.flatMap { it.inSight() }.distinctBy { it.id })

    private fun Piece.inSight(): List<Work> = when (this) {
        is Piece.GoOn -> listOf(book.work)
        is Piece.Series -> parts.map { it.book.work }
        is Piece.Pick -> books.take(1).mapNotNull { it.yours?.work }
        is Piece.Row -> books.take(AtFirst).mapNotNull { it.yours?.work }
        is Piece.Week, is Piece.Passage -> emptyList()
    }

    private companion object {
        const val AtFirst = 8
    }
}
