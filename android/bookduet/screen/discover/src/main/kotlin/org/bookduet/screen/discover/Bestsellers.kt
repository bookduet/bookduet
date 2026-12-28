package org.bookduet.screen.discover

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import org.bookduet.nav.To
import org.bookduet.server.Advice
import org.bookduet.server.asked
import org.bookduet.ui.Chips
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.dayText

/** What one shop sells most, with the places it gave them: a book that is left out leaves a gap. */
data class ShopsBest(
    val id: String,
    val name: String,
    val at: Long?,
    val books: List<IndexedValue<Suggestion>>,
    /** Those that nobody has rated yet, where the others are sorted by what readers think. */
    val unrated: List<Suggestion> = emptyList()
) {
    val isEmpty: Boolean get() = books.isEmpty() && unrated.isEmpty()

    /** Those that many people love first. */
    fun lovedFirst(): ShopsBest {
        val (rated, unrated) = books.map { it.value }.partition { it.worth != null }
        return copy(books = rated.sortedByDescending { it.worth }.withIndex().toList(), unrated = unrated)
    }
}

/** What comes first in a list of bestsellers. */
enum class BestsellerOrder { Loved, Sold }

data class BestsellersState(
    val lists: List<ShopsBest> = emptyList(),
    val open: String? = null,
    val order: BestsellerOrder = BestsellerOrder.Loved,
    val there: Boolean = true,
    val busy: Boolean = true,
    val failed: Boolean = false,
    /** When the server said it, if that wasn't now. */
    val since: Long? = null
) {
    val shown: ShopsBest? get() = (lists.find { it.id == open } ?: lists.firstOrNull())
        ?.let { if (order == BestsellerOrder.Loved) it.lovedFirst() else it }
}

@OptIn(ExperimentalCoroutinesApi::class)
class BestsellersModel(
    private val advice: Advice,
    ways: ReadersWays,
    private val hand: BooksAtHand,
    filter: KeptFilter,
    private val clock: Clock
) : ViewModel() {
    private val open = MutableStateFlow<String?>(null)
    private val order = MutableStateFlow(BestsellerOrder.Loved)
    private val tries = MutableStateFlow(0)
    val today: LocalDate get() = LocalDate.now(clock)

    private val answer = combine(ways.country, advice.there, tries) { country, there, _ -> country to there }
        .flatMapLatest { (country, there) ->
            if (!there) return@flatMapLatest flowOf(BestsellersState(there = false, busy = false))
            advice.bestsellers(country).asked().map { asked ->
                BestsellersState(
                    asked.what?.lists.orEmpty().map {
                        ShopsBest(it.id, it.name, it.updatedAt, hand.suggestions(it.books).withIndex().toList())
                    },
                    busy = asked.busy,
                    failed = asked.failed,
                    since = asked.told?.at?.takeIf { asked.told?.old == true }
                )
            }
        }

    val state: StateFlow<BestsellersState> =
        combine(answer, filter.now, hand.known, open, order) { state, now, known, open, order ->
            state.copy(
                lists = state.lists.map { list -> list.copy(books = list.books.filter { now.keeps(it.value, known) }) },
                open = open,
                order = order
            )
        }.stateIn(viewModelScope, whileShown, BestsellersState())

    fun open(list: String) {
        open.value = list
    }

    fun sort(by: BestsellerOrder) {
        order.value = by
    }

    fun again() = tries.update { it + 1 }
}

/** C10 */
@Composable
@Suppress("LongParameterList") // One for each thing one can do there.
internal fun BestsellersScreen(
    state: BestsellersState,
    today: LocalDate,
    onList: (String) -> Unit,
    onOrder: (BestsellerOrder) -> Unit,
    onOpen: (Suggestion) -> Unit,
    go: (To) -> Unit,
    onAgain: () -> Unit,
    onBack: () -> Unit
) = Page("C10", stringResource(R.string.bestsellers), onBack, actions = { FilterAction(null, go) }) {
    val shown = state.shown
    if (state.lists.isNotEmpty()) {
        item(key = "shops") {
            Chips(
                state.lists.map { it.id },
                setOfNotNull(shown?.id),
                { id -> state.lists.first { it.id == id }.name },
                onList
            )
        }
    }
    if (shown != null) {
        item(key = "order") { Chips(BestsellerOrder.entries, setOf(state.order), { nameOf(it) }, onOrder) }
    }
    item(key = "country") { HowSorted(shown, state.order, today) { go(To.Country) } }
    itemsIndexed(shown?.books.orEmpty(), key = { index, _ -> "${shown?.id} $index" }) { _, (place, one) ->
        BestRow(place + 1, one, onOpen)
    }
    if (shown != null && shown.unrated.isNotEmpty()) {
        item(key = "unrated") { Heading(stringResource(R.string.nobody_rated)) }
        itemsIndexed(shown.unrated, key = { index, _ -> "${shown.id} unrated $index" }) { _, one ->
            BestRow(null, one, onOpen)
        }
    }
    when {
        state.busy && state.lists.isEmpty() -> item(key = "waiting") { Waiting() }
        state.there && !state.failed && state.lists.isEmpty() ->
            item(key = "none") { Note(stringResource(R.string.bestsellers_none)) }
        shown != null && shown.isEmpty -> item(key = "nothing") { NoneFits() }
    }
    item(key = "server") { ServerNote(state.there, state.failed, state.since, today, go, onAgain) }
}

@Composable
private fun nameOf(order: BestsellerOrder) = stringResource(
    when (order) {
        BestsellerOrder.Loved -> R.string.best_loved
        BestsellerOrder.Sold -> R.string.most_sold
    }
)

/** Whose count it is, as a book that sells well may have no rating yet. */
@Composable
private fun HowSorted(list: ShopsBest?, order: BestsellerOrder, today: LocalDate, onCountry: () -> Unit) {
    Column(Modifier.padding(horizontal = 8.dp)) {
        val sorted = list?.let {
            when (order) {
                BestsellerOrder.Sold -> stringResource(R.string.sold_as_counted, it.name)
                BestsellerOrder.Loved -> stringResource(R.string.sold_best_loved, it.name)
            }
        }
        val updated = list?.at?.let {
            if (Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() == today)
                stringResource(R.string.updated_today)
            else stringResource(R.string.updated_on, dayText(it, today))
        }
        SoftText(listOfNotNull(sorted, updated).joinToString(" "), Modifier.padding(horizontal = Side - 8.dp))
        LinkText(stringResource(R.string.change_country), onCountry)
    }
}
