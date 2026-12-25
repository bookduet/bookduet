package org.bookduet.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Screens
import org.bookduet.nav.To

@ContributesIntoSet(AppScope::class)
@Inject
class SettingsScreens(private val app: AboutApp, private val counts: MoreCounts) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.More> {
            val now by counts.now.collectAsStateWithLifecycle(MoreNow())
            MoreScreen(now, go::to)
        }
        entry<To.Help> {
            val outside = LocalOutside.current
            AboutScreen(app.version, open = { outside.open(it) }, go = go::to, onBack = go::back)
        }
        entry<To.Licences> {
            val components by shippedComponents()
            LicencesScreen(components, onOpen = { go.to(To.Licence(it.id)) }, onBack = go::back)
        }
        entry<To.Licence> { place ->
            val components by shippedComponents()
            components.find { it.id == place.component }?.let { LicenceScreen(it, go::back) }
        }
    }

    @Composable
    private fun shippedComponents() = produceState(emptyList<Component>()) {
        value = withContext(Dispatchers.IO) { componentsOf(app.components()) }
    }
}

/** What only the app itself knows. [components] reads the list the build writes of what it contains. */
class AboutApp(val version: String, val components: () -> String)
