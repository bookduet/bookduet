package org.bookduet.screen.settings.look

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.bookduet.library.Settings
import org.bookduet.library.choice
import org.bookduet.ui.Accent
import org.bookduet.ui.Look

/** How the app looks. The app's theme follows [now], so a change here is seen everywhere at once. */
@SingleIn(AppScope::class)
@Inject
class Appearance(settings: Settings) {

    val now: Flow<Shown> = combine(settings.of(Looks), settings.of(Accents), settings.of(TrueBlack), ::Shown)

    data class Shown(val look: Look = Look.Dark, val accent: Accent = Accent.Pine, val trueBlack: Boolean = false)

    companion object {
        val Looks = choice("look", Look.Dark)
        val Accents = choice("accent", Accent.Pine)
        val TrueBlack = choice("look.black", false)
    }
}
