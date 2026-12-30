package org.bookduet.screen.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.nav.listen

@ContributesIntoSet(AppScope::class)
@Inject
class HomeScreens(private val parts: HomeParts) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.Home> { Home(go) }
        entry<To.ArrangeHome> {
            val model = viewModel { ArrangeHomeModel(parts.settings) }
            val chosen by model.chosen.collectAsStateWithLifecycle()
            ArrangeHomeScreen(chosen ?: return@entry, model::arrange, model::reset, go::back)
        }
    }

    @Composable
    private fun Home(go: Go) {
        val outside = LocalOutside.current
        val scope = rememberCoroutineScope()
        val model = viewModel { HomeViewModel(parts, outside.online) }
        val state by model.state.collectAsStateWithLifecycle()
        val checking by model.checking.collectAsStateWithLifecycle()
        val shown = state ?: return
        if (shown.noBooks) return NoBooksYet(go::to)
        HomeScreen(
            shown,
            checking,
            HomeTaps(
                onCheck = model::check,
                // A book that isn't the reader's first gets a number.
                onOpen = { one -> scope.launch { go.to(To.Book(parts.hand.open(one))) } },
                onWhy = { row, one, yours ->
                    scope.launch { go.to(To.WhyThis(row?.id, parts.hand.open(one), yours)) }
                },
                onListen = { go.listen(it.work.id, it.hasText) },
                onSeen = model::seen,
                go = go::to
            )
        )
    }
}
