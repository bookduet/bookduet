package org.bookduet.shops

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.bookduet.library.Country
import org.bookduet.library.ShopSite
import org.bookduet.server.Advice
import org.bookduet.server.BookName
import org.bookduet.server.Offer
import org.bookduet.server.Offers
import org.bookduet.server.OffersAsked
import org.bookduet.server.Rights
import org.bookduet.server.asked
import org.bookduet.server.settled

/** Where one can buy a book. */
data class ShopsWith(
    val books: List<Offer> = emptyList(),
    val audiobooks: List<Offer> = emptyList(),
    /** Whether there is a server to ask. Without one these are only the ways into the shops. */
    val there: Boolean = true,
    val busy: Boolean = true,
    val failed: Boolean = false,
    /** When the prices were these, if that wasn't now. */
    val since: Long? = null
) {
    /** [since], once it is sure that there are no newer prices. */
    val asOf: Long? get() = since.takeUnless { busy }
}

/** The shops of the reader's country, asked through our server. */
@Inject
class Shops(private val advice: Advice, private val country: Country) {

    @OptIn(ExperimentalCoroutinesApi::class)
    fun with(book: BookName): Flow<ShopsWith> = combine(country.now, advice.there, ::Pair)
        .flatMapLatest { (country, there) ->
            if (!there) return@flatMapLatest flowOf(waysInto(book, country))
            advice.offers(OffersAsked(book, country)).asked().map { asked ->
                val known = asked.what ?: Offers(emptyList(), emptyList())
                val since = asked.told?.at?.takeIf { asked.told?.old == true }
                ShopsWith(known.books, known.audiobooks, there = true, asked.busy, asked.failed, since)
            }
        }.settled { it.busy && it.books.isEmpty() && it.audiobooks.isEmpty() }
}

/** The shops whose address the phone knows by itself. What they ask for the book is to be seen there. */
fun waysInto(book: BookName, country: String): ShopsWith {
    val (audio, text) = ShopSite.entries.filter { country in it.countries }.map { site ->
        val address = site.searchIn(country, "${book.title} ${book.author}")
        site to Offer(site.shop, site.title, address, rights = Rights.TheirAppOnly)
    }.partition { it.first == ShopSite.Audible }
    return ShopsWith(text.map { it.second }, audio.map { it.second }, there = false, busy = false)
}

/** The lowest price, as its shop writes it. Null when none of them says one. */
fun List<Offer>.cheapest(): String? = mapNotNull { it.price }
    .mapNotNull { price -> amountIn(price)?.let { it to price } }.minByOrNull { it.first }?.second

/** 1299.5 in "$1,299.50" and in "1 299,50 ₽": one or two digits after the last sign are less than one. */
private fun amountIn(price: String): Double? {
    val number = price.filter { it.isDigit() || it == '.' || it == ',' }.trim('.', ',')
    val sign = number.lastIndexOfAny(charArrayOf('.', ','))
    val after = if (sign < 0) 0 else number.length - 1 - sign
    val digits = number.filter(Char::isDigit)
    return if (after in 1..2) {
        "${digits.dropLast(after)}.${digits.takeLast(after)}".toDoubleOrNull()
    } else {
        digits.toDoubleOrNull()
    }
}
