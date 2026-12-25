package org.bookduet.app

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import org.bookduet.nav.Bar
import org.bookduet.nav.LocalBar
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Outside
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.ui.EmptyScreen
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.MessageHost
import org.bookduet.ui.Messages
import org.bookduet.ui.R as UiR

/** Until every step of the plan is done. The end-to-end tests list what is missing. */
private fun notBuiltYet(place: To) =
    NavEntry(place) { EmptyScreen(UiR.drawable.ic_clock, place.toString(), "", Modifier.testTag("not built")) }

/** The four places the bar leads to. Every other screen covers it. */
private enum class Tab(val place: To.Tab, @param:StringRes val title: Int, @param:DrawableRes val icon: Int) {
    Home(To.Home, R.string.tab_home, UiR.drawable.ic_home),
    Library(To.Library(), R.string.tab_library, UiR.drawable.ic_library),
    Discover(To.Discover(), R.string.tab_discover, UiR.drawable.ic_discover),
    More(To.More, R.string.tab_more, UiR.drawable.ic_more)
}

/** Every screen, joined. Which one leads where is each area's own: they name each other only as [To]. */
@Composable
fun DuetApp(areas: Set<Screens>, outside: Outside, isFirstStart: Boolean = false) {
    val trail = rememberTrail(if (isFirstStart) listOf(To.Home, To.Start) else listOf(To.Home))
    val scope = rememberCoroutineScope()
    val bar = remember { Bar() }
    trail.wide = isWide()
    val messages = remember { Messages(scope) }
    val entries = entryProvider<To>(fallback = ::notBuiltYet) { areas.forEach { with(it) { screens(trail) } } }
    CompositionLocalProvider(LocalOutside provides outside, LocalMessages provides messages, LocalBar provides bar) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            WithBar(trail, bar) {
                Box(Modifier.fillMaxSize()) {
                    NavDisplay(
                        trail.stack,
                        onBack = trail::back,
                        entryDecorators = listOf(
                            rememberSaveableStateHolderNavEntryDecorator(),
                            rememberViewModelStoreNavEntryDecorator()
                        ),
                        sceneStrategies = remember {
                            listOf(
                                Sheets { trail.isSheet(it) },
                                Beside { if (trail.wide) trail.listBeside(it) else null }
                            )
                        },
                        entryProvider = entries
                    )
                    MessageHost(messages, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
    }
}

@Composable
private fun WithBar(trail: Trail, bar: Bar, content: @Composable () -> Unit) {
    val below = trail.stack.indexOfLast { it !is To.Sheet }
    val place = trail.stack[below]
    val beside = trail.wide && trail.listBeside(below + 1) != null
    val covered = bar.covered || (place !is To.Tab && place !is To.InTab && !beside)
    val type = NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfo())
    NavigationSuiteScaffold(
        layoutType = if (covered) NavigationSuiteType.None else type,
        navigationSuiteItems = {
            Tab.entries.forEach { tab ->
                item(
                    selected = tab.place::class == trail.tab::class,
                    onClick = { trail.to(tab.place) },
                    icon = { Icon(painterResource(tab.icon), null) },
                    label = { Text(stringResource(tab.title)) }
                )
            }
        },
        content = content
    )
}
