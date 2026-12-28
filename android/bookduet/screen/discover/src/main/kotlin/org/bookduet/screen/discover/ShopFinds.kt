package org.bookduet.screen.discover

import dev.zacsweers.metro.Inject
import java.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import org.bookduet.library.OwnLists
import org.bookduet.server.Advice
import org.bookduet.server.BookName
import org.bookduet.server.Offers
import org.bookduet.server.OffersAsked
import org.bookduet.server.Told
import org.bookduet.server.settled
import org.bookduet.store.Other
import org.bookduet.suggestions.ReadersWays

/** Looks in the shops for what the reader wants to read and doesn't have. */
@Inject
class ShopFinds(
    private val lists: OwnLists,
    private val advice: Advice,
    private val ways: ReadersWays,
    private val clock: Clock
) {
    /** One by one, as the shops answer, the last wished for first. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val listed: Flow<List<InShop>> = flow {
        emitAll(
            combine(lists.othersOn(lists.wanted()), ways.country, ::Pair).flatMapLatest { (wanted, country) ->
                flow {
                    val found = mutableListOf<InShop>()
                    emit(found.toList())
                    wanted.takeLast(MostAsked).asReversed().forEach { book ->
                        inShop(book, country)?.let {
                            found += it
                            emit(found.toList())
                        }
                    }
                }.settled { it.isEmpty() && wanted.isNotEmpty() }
            }
        )
    }

    private suspend fun inShop(book: Other, country: String): InShop? {
        val name = BookName(book.title, book.author, language = book.language)
        val offers = advice.offers(OffersAsked(name, country)).recent()?.let { it.books + it.audiobooks }.orEmpty()
        val best = offers.firstOrNull { it.price != null } ?: offers.firstOrNull() ?: return null
        return InShop(book, best.name, best.price)
    }

    /** Prices of today are good enough for a list, and each shop is asked over the network. */
    private suspend fun Flow<Told<Offers>>.recent(): Offers? {
        var last: Offers? = null
        firstOrNull {
            last = it.what
            !it.old || clock.millis() - it.at < 1.days.inWholeMilliseconds
        }
        return last
    }

    private companion object {
        const val MostAsked = 20
    }
}
