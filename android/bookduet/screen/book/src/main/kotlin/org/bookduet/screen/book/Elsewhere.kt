package org.bookduet.screen.book

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import org.bookduet.library.BroughtFiles
import org.bookduet.library.FreeBooks
import org.bookduet.library.FreeEditions
import org.bookduet.library.Listable
import org.bookduet.library.OwnLists
import org.bookduet.library.ShelfBook
import org.bookduet.library.Shown
import org.bookduet.library.Undo
import org.bookduet.library.editionsOf
import org.bookduet.library.history.SaidOfOthers
import org.bookduet.ratings.Rating
import org.bookduet.server.BookName
import org.bookduet.server.Offer
import org.bookduet.server.settled
import org.bookduet.shops.ShopsWith
import org.bookduet.store.Other
import org.bookduet.store.Others

/** What the pages of a book that the reader doesn't have need beyond the others. */
@Inject
class ElsewhereParts(
    val others: Others,
    val lists: OwnLists,
    val said: SaidOfOthers,
    val free: FreeBooks,
    val brought: BroughtFiles
)

internal fun Other.bookName() = BookName(title, author, language = language, key = key)

data class ElsewhereState(
    val other: Other,
    val country: String,
    val rating: Rating? = null,
    /** The same book when the reader has it after all. */
    val yours: ShelfBook? = null,
    val shops: ShopsWith = ShopsWith(),
    val listed: Boolean = false,
    val free: FreeEditions = FreeEditions()
)

data class ElsewhereTaps(
    val rating: RatingWays,
    val onCountry: () -> Unit,
    /** Opens the shop, and waits for the reader to come back from it. */
    val onOffer: (Offer) -> Unit,
    val onFree: () -> Unit,
    val onYours: () -> Unit,
    val onListed: (Boolean) -> Unit,
    val onAbout: () -> Unit,
    val onServer: () -> Unit,
    val onAgain: () -> Unit,
    val onBack: () -> Unit
)

@OptIn(ExperimentalCoroutinesApi::class)
class ElsewhereModel(
    private val parts: BookParts,
    private val more: BookAdvice,
    private val elsewhere: ElsewhereParts,
    private val id: Long
) : ViewModel() {
    private val tries = MutableStateFlow(0)

    val state: StateFlow<ElsewhereState?> = flow {
        val other = elsewhere.others.of(id).first() ?: return@flow
        val rating = more.ratings.of(other.bookName())
        val facts = combine(more.country.now, rating, yours(other), listed(), ::ElsewhereFacts)
        emitAll(
            combine(facts, if (other.free) flowOf(ShopsWith()) else shops(other), free(other)) { facts, shops, free ->
                ElsewhereState(other, facts.country, facts.rating, facts.yours, shops, facts.listed, free)
            }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    private class ElsewhereFacts(val country: String, val rating: Rating, val yours: ShelfBook?, val listed: Boolean)

    /** Asks the shops and the free libraries again. */
    fun again() = tries.update { it + 1 }

    suspend fun addToList(): Undo = change { list, book -> elsewhere.lists.add(list, book) }

    suspend fun takeFromList(): Undo = change { list, book -> elsewhere.lists.take(list, book) }

    private suspend fun change(how: suspend (Long, Listable) -> Unit): Undo {
        val book = Listable(others = listOf(id))
        val list = elsewhere.lists.wanted()
        val was = list in elsewhere.lists.with(book).first()
        how(list, book)
        return Undo { if (was) elsewhere.lists.add(list, book) else elsewhere.lists.take(list, book) }
    }

    private fun listed(): Flow<Boolean> = flow {
        val wanted = elsewhere.lists.wanted()
        emitAll(elsewhere.lists.with(Listable(others = listOf(id))).map { wanted in it })
    }

    /** Looked for again when a book comes or goes. */
    private fun yours(other: Other): Flow<ShelfBook?> = parts.shelf.count(Shown()).flatMapLatest {
        more.next.yours(listOf(other.title to other.author))[0]?.let(parts.shelf::book) ?: flowOf(null)
    }.distinctUntilChanged()

    private fun free(other: Other): Flow<FreeEditions> =
        tries.flatMapLatest { elsewhere.free.editionsOf(other.title, other.author, other.key) }
            .onStart { emit(FreeEditions()) }
            .settled { it.busy && !it.any }

    private fun shops(other: Other): Flow<ShopsWith> = tries.flatMapLatest { more.shops.with(other.bookName()) }
}
