package org.bookduet.screen.home

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.paging.compose.collectAsLazyPagingItems
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import org.bookduet.library.Hearing
import org.bookduet.nav.BookRef
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.nav.listen

@ContributesIntoSet(AppScope::class)
@Inject
class HomeScreens(private val parts: HomeParts) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.Home> {
            val outside = LocalOutside.current
            val model = viewModel { HomeViewModel(parts, outside.online) }
            val state by model.state.collectAsStateWithLifecycle()
            val checking by model.checking.collectAsStateWithLifecycle()
            val shown = state ?: return@entry
            if (shown.noBooks) return@entry NoBooksYet(go::to)
            HomeScreen(
                shown,
                model.saved.collectAsLazyPagingItems(),
                checking,
                HomeTaps(
                    onSearch = { go.to(To.Search()) },
                    onCheck = model::check,
                    onOpen = { go.to(To.Book(BookRef.Yours(it))) },
                    onListen = {
                        val book = it.work.id
                        if (shown.hearing == Hearing.OnServer) go.to(To.AiVoice(book)) else go.listen(book, it.hasText)
                    },
                    onRead = { go.to(To.Read(it)) },
                    onSeen = model::seen
                )
            )
        }
    }
}
