package org.bookduet.screen.connect

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import org.bookduet.library.Country
import org.bookduet.nav.To
import org.bookduet.ui.ChoiceSheet
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.SwitchRow
import org.bookduet.ui.ValueRow

@Composable
internal fun ShopScreen(view: ShopView, actions: ShopActions, go: (To) -> Unit, onBack: () -> Unit) {
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    val shop = view.shop
    Page("I12", shop?.name ?: stringResource(R.string.shop), onBack) {
        if (shop == null) {
            item { ServerNeeded(view.server, R.string.shops_no_server, actions::again, go) }
            return@Page
        }
        item { SwitchRow(stringResource(R.string.show_shop), shop.on, actions::turn) }
        places(view, actions) { asked = it }
        if (view.hasSites || view.hasRatings) item { Heading(stringResource(R.string.more)) }
        if (view.hasSites) {
            item {
                GoRow(
                    stringResource(R.string.bring_bought),
                    { go(To.KindleHistory) },
                    text = stringResource(R.string.bring_bought_text)
                )
            }
        }
        if (view.hasRatings) {
            item { GoRow(stringResource(R.string.use_ratings), { go(To.RatingSources) }) }
        }
    }
    view.places.find { it.id == asked }?.let { place ->
        ChoiceSheet(
            place.site?.title ?: stringResource(R.string.country_of_shop),
            place.choices(view),
            place.country,
            { Country.nameOf(it) },
            { actions.choose(place.id, it) },
            onClose = { asked = null }
        )
    }
}

private fun LazyListScope.places(view: ShopView, actions: ShopActions, ask: (String) -> Unit) {
    items(view.places.size, key = { view.places[it].id }) { index ->
        val place = view.places[index]
        val change = { ask(place.id) }.takeIf { view.canChoose }
        ValueRow(
            place.site?.title ?: stringResource(R.string.country_of_shop),
            place.site?.siteIn(place.country) ?: Country.nameOf(place.country),
            change
        )
    }
    if (view.canChoose && view.canFollow) {
        item {
            SwitchRow(stringResource(R.string.same_country), view.follows, { same ->
                // There is no other country to go to without asking which.
                if (same) actions.follow() else ask(view.places.first().id)
            })
        }
    }
    if (view.hasSites) item { Note(stringResource(R.string.their_apps_only)) }
}

/** The reader's own country is among them also when it has no site: it uses the American one. */
private fun ShopView.Place.choices(view: ShopView): List<String> {
    val all = site?.countries ?: view.countries.ifEmpty { return Country.all() }
    val mine = listOf(view.mine).filter { site != null && it !in all }
    return (all + mine).sortedBy(Country::nameOf)
}
