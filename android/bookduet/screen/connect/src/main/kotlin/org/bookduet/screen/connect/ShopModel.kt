package org.bookduet.screen.connect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Country
import org.bookduet.library.ShopSite
import org.bookduet.server.InfoSource
import org.bookduet.server.SourceChange

internal data class ShopView(
    /** Null while it isn't known, and [server] says why. */
    val shop: InfoSource? = null,
    val server: ServerSources.View = ServerSources.View.Asking,
    val mine: String = "",
    val places: List<Place> = emptyList(),
    val hasRatings: Boolean = false
) {
    /** Where the shop is used: one of its sites, or the whole shop when it has none for each country. */
    data class Place(val id: String, val country: String, val site: ShopSite? = null)

    val hasSites get() = places.any { it.site != null }

    /** Empty for every country there is. */
    val countries: Collection<String> get() = shop?.countries.orEmpty()

    /** Whether the reader has a say in the country. */
    val canChoose get() = countries.size != 1

    /** Whether the reader's own country can be the shop's. */
    val canFollow get() = countries.isEmpty() || mine in countries

    val follows get() = places.all { it.country == mine }
}

/** What can be changed about a shop. */
internal interface ShopActions {
    fun turn(on: Boolean)
    /** [place] is the id of one of the places. */
    fun choose(place: String, country: String)

    /** Every site is that of the reader's own country again. */
    fun follow()
    fun again()
}

@AssistedInject
class ShopModel(
    @Assisted private val id: String,
    private val sources: ServerSources,
    private val country: Country
) : ViewModel(), ShopActions {

    @AssistedFactory
    fun interface Factory {
        fun create(id: String): ShopModel
    }

    private val sites = ShopSite.entries.filter { it.shop == id }

    @OptIn(ExperimentalCoroutinesApi::class)
    internal val view = sources.now.flatMapLatest { server ->
        val all = (server as? ServerSources.View.Known)?.all.orEmpty()
        val shop = all.find { it.id == id } ?: return@flatMapLatest flowOf(ShopView(server = server))
        // A shop and a site with ratings can have one name: then the shop's id has an ending.
        val theirs = sites.map { it.id } + id.removeSuffix("-shop")
        val rates = all.any { it.kind == InfoSource.Kind.Ratings && it.id in theirs }
        combine(places(shop), country.now) { places, mine -> ShopView(shop, server, mine, places, rates) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StopAfter), ShopView())

    private val refusals = Channel<Unit>(Channel.CONFLATED)
    internal val refused: Flow<Unit> = refusals.receiveAsFlow()

    private fun places(shop: InfoSource): Flow<List<ShopView.Place>> =
        if (sites.isEmpty()) country.of(id, shop.countries).map { listOf(ShopView.Place(id, it)) }
        else combine(sites.map { country.of(it.id) }) { its ->
            sites.zip(its) { site, country -> ShopView.Place(site.id, country, site) }
        }

    override fun turn(on: Boolean) = tell(id, SourceChange(on = on))

    override fun choose(place: String, country: String) {
        viewModelScope.launch { set(place, country.takeIf { it != view.value.mine }) }
    }

    override fun follow() {
        viewModelScope.launch {
            view.value.places.filter { it.country != view.value.mine }.forEach {
                set(
                    it.id,
                    null
                )
            }
        }
    }

    override fun again() = sources.again()

    private suspend fun set(place: String, chosen: String?) {
        country.choose(place, chosen)
        val all = (view.value.server as? ServerSources.View.Known)?.all.orEmpty()
        // The server has the whole shop in one country: that of its first site.
        val ids = listOfNotNull(place, id.takeIf { place == sites.firstOrNull()?.id })
        ids.filter { id -> all.any { it.id == id } }.forEach { tell(it, SourceChange(country = chosen.orEmpty())) }
    }

    private fun tell(source: String, change: SourceChange) {
        viewModelScope.launch { if (!sources.change(source, change)) refusals.send(Unit) }
    }
}
