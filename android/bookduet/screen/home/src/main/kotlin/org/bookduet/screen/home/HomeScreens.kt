package org.bookduet.screen.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import org.bookduet.library.Shelf
import org.bookduet.library.Shown
import org.bookduet.nav.Go
import org.bookduet.nav.Screens
import org.bookduet.nav.To

/** Only A3 so far. */
@ContributesIntoSet(AppScope::class)
@Inject
class HomeScreens(private val shelf: Shelf) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.Home> {
            val books by remember { shelf.count(Shown()) }.collectAsStateWithLifecycle(null)
            if (books == 0) NoBooksYet(go::to)
        }
    }
}
