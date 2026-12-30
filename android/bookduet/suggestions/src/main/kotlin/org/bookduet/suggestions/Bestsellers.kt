package org.bookduet.suggestions

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.bookduet.server.Advice
import org.bookduet.server.asked

/** What the shops of the reader's country sell most, and how it stands with the server that says so. */
data class ShopsNow(
    val lists: List<ShopsBest> = emptyList(),
    val there: Boolean = true,
    val busy: Boolean = true,
    val failed: Boolean = false,
    /** When the server said it, if that wasn't now. */
    val since: Long? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class Bestsellers(private val advice: Advice, private val ways: ReadersWays, private val hand: BooksAtHand) {

    val now: Flow<ShopsNow> = combine(ways.country, advice.there, ::Pair).flatMapLatest { (country, there) ->
        if (!there) return@flatMapLatest flowOf(ShopsNow(there = false, busy = false))
        // An own book may go by another name in a shop: whether it was read is looked up anew when that changes.
        combine(advice.bestsellers(country).asked(), hand.known) { asked, _ -> asked }.map { asked ->
            ShopsNow(
                asked.what?.lists.orEmpty().map {
                    ShopsBest(it.id, it.name, it.updatedAt, hand.suggestions(it.books).withIndex().toList())
                },
                busy = asked.busy,
                failed = asked.failed,
                since = asked.told?.at?.takeIf { asked.told?.old == true }
            )
        }
    }
}
