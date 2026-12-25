package org.bookduet.screen.settings.country

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import org.bookduet.library.Country
import org.bookduet.library.ShopSite
import org.bookduet.server.Advice
import org.bookduet.server.InfoSource

/** A shop whose country says something: it isn't the reader's, or it decides which of its sites is used. */
data class ShopCountry(val shop: String, val name: String, val country: String, val same: Boolean, val site: String?)

@Inject
class ShopCountries(private val country: Country, private val advice: Advice) {

    /** Empty without a server: it knows the shops. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val all: Flow<List<ShopCountry>> = advice.sources().map { it.what.sources }
        .map { all -> all.filter { it.kind == InfoSource.Kind.Shop && it.on } }
        .flatMapLatest { shops ->
            if (shops.isEmpty()) flowOf(emptyList()) else combine(shops.map(::rowsOf)) { it.toList().flatten() }
        }
        .map { all -> all.sortedBy { it.site != null } }
        .onStart { emit(emptyList()) }

    private fun rowsOf(shop: InfoSource): Flow<List<ShopCountry>> {
        val sites = ShopSite.entries.filter { it.shop == shop.id }
        if (sites.isEmpty()) {
            return combine(country.of(shop.id, shop.countries), country.now) { own, mine ->
                if (own == mine) emptyList() else listOf(ShopCountry(shop.id, shop.name, own, false, null))
            }
        }
        val rows = sites.map { site ->
            combine(country.of(site.id), country.now) { own, mine ->
                ShopCountry(shop.id, site.title, own, own == mine, site.siteIn(own))
            }
        }
        return combine(rows) { it.toList() }
    }
}
