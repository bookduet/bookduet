package org.bookduet.screen.connect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Country
import org.bookduet.library.ShopSite
import org.bookduet.server.InfoSource
import org.bookduet.sources.FreeLibraries

internal data class ShopsView(
    val country: String,
    val free: List<FreeLibraries.Library>,
    val shops: List<Shop>,
    /** Says why there are no [shops]. */
    val server: ServerSources.View
) {
    /** [elsewhere] are the countries it is used in, when these aren't the reader's. */
    data class Shop(val id: String, val name: String, val on: Boolean, val elsewhere: List<String>)
}

@Inject
class ShopsModel(
    private val libraries: FreeLibraries,
    private val sources: ServerSources,
    private val country: Country
) : ViewModel() {

    /** Null until the phone has been asked, so that nothing flashes by. */
    @OptIn(ExperimentalCoroutinesApi::class)
    internal val view = sources.now.flatMapLatest { server ->
        val shops = (server as? ServerSources.View.Known)?.all.orEmpty().filter { it.kind == InfoSource.Kind.Shop }
        combine(country.now, libraries.all, shops.shown()) { mine, free, shown -> ShopsView(mine, free, shown, server) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StopAfter), null)

    private fun List<InfoSource>.shown(): Flow<List<ShopsView.Shop>> =
        if (isEmpty()) flowOf(emptyList()) else combine(map(::shown)) { it.toList() }

    private fun shown(shop: InfoSource): Flow<ShopsView.Shop> {
        val sites = ShopSite.entries.filter { it.shop == shop.id }
        val used = if (sites.isEmpty()) country.of(shop.id, shop.countries).map { listOf(it) }
        else combine(sites.map { country.of(it.id) }) { it.toList() }
        return combine(used, country.now) { its, mine ->
            ShopsView.Shop(shop.id, shop.name, shop.on, (its - mine).distinct())
        }
    }

    internal fun turn(library: String, on: Boolean) {
        viewModelScope.launch { libraries.turn(library, on) }
    }

    internal fun again() = sources.again()
}
