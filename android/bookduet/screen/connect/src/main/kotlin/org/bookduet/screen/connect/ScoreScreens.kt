package org.bookduet.screen.connect

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.ui.LocalMessages

/** Where ratings, shops and free books come from. */
@ContributesIntoSet(AppScope::class)
@Inject
class ScoreScreens(
    private val account: () -> AccountModel,
    private val ratings: () -> RatingsModel,
    private val shops: () -> ShopsModel,
    private val shop: ShopModel.Factory
) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.Hardcover> { Account(viewModel { account() }, go) }
        entry<To.RatingSources> {
            val model = viewModel { ratings() }
            val view by model.view.collectAsStateWithLifecycle()
            Refusals(model.refused)
            RatingsScreen(view ?: return@entry, model.accounts, model, go::to, go::back)
        }
        entry<To.WhatServerAdds> {
            val outside = LocalOutside.current
            val messages = LocalMessages.current
            val none = stringResource(R.string.no_browser_here)
            ServerAddsScreen({ if (!outside.open(it)) messages.say(none) }, go::to, go::back)
        }
        entry<To.Shops> {
            val model = viewModel { shops() }
            val view by model.view.collectAsStateWithLifecycle()
            ShopsScreen(view ?: return@entry, model::turn, model::again, go::to, go::back)
        }
        entry<To.Shop> { place ->
            val model = viewModel { shop.create(place.id) }
            val view by model.view.collectAsStateWithLifecycle()
            Refusals(model.refused)
            ShopScreen(view, model, go::to, go::back)
        }
    }

    @Composable
    private fun Account(model: AccountModel, go: Go) {
        val view by model.view.collectAsStateWithLifecycle()
        val outside = LocalOutside.current
        val messages = LocalMessages.current
        val none = stringResource(R.string.no_browser_here)
        val texts = LocalResources.current
        LaunchedEffect(model) { model.brought.collect { go.to(To.WhatCounts(it)) } }
        LaunchedEffect(model) { model.refused.collect { messages.say(texts.getString(it)) } }
        AccountScreen(view, model, { if (!outside.open(it)) messages.say(none) }, go::to, go::back)
    }

    @Composable
    private fun Refusals(refused: Flow<Unit>) {
        val messages = LocalMessages.current
        val text = stringResource(R.string.server_refused)
        LaunchedEffect(refused) { refused.collect { messages.say(text) } }
    }
}
