package org.bookduet.app

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.bookduet.screen.settings.AboutScreen
import org.bookduet.screen.settings.Component
import org.bookduet.screen.settings.LicenceScreen
import org.bookduet.screen.settings.LicencesScreen
import org.bookduet.screen.settings.MoreScreen
import org.bookduet.screen.settings.componentsOf
import org.bookduet.ui.EmptyScreen
import org.bookduet.ui.R as UiR

/** The screens reached from the bar. Every other screen covers the bar. */
private enum class Tab(@param:StringRes val title: Int, @param:DrawableRes val icon: Int) {
    Home(R.string.tab_home, UiR.drawable.ic_home),
    Library(R.string.tab_library, UiR.drawable.ic_library),
    More(R.string.tab_more, UiR.drawable.ic_more),
}

// Not private: the serialization library reaches them by reflection.
@Serializable
internal data object Tabs

@Serializable
internal data object About

@Serializable
internal data object Licences

@Serializable
internal data class LicenceOf(val component: String)

/** Which screen leads to which. Screens don't know each other: each gets what it can lead to from here. */
@Composable
fun DuetApp(version: String) {
    val screens = rememberNavController()
    val components by shippedComponents()
    val back: () -> Unit = { screens.navigateUp() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        NavHost(screens, startDestination = Tabs) {
            composable<Tabs> { TabScreens(onAbout = { screens.navigate(About) }) }
            composable<About> { AboutScreen(version, onLicences = { screens.navigate(Licences) }, onBack = back) }
            composable<Licences> {
                LicencesScreen(components, onOpen = { screens.navigate(LicenceOf(it.id)) }, onBack = back)
            }
            composable<LicenceOf> { entry ->
                val id = entry.toRoute<LicenceOf>().component
                components.find { it.id == id }?.let { LicenceScreen(it, back) }
            }
        }
    }
}

@Composable
private fun TabScreens(onAbout: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(Tab.Home) }
    val states = rememberSaveableStateHolder()
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            Tab.entries.forEach { tab ->
                item(
                    selected = tab == open,
                    onClick = { open = tab },
                    icon = { Icon(painterResource(tab.icon), null) },
                    label = { Text(stringResource(tab.title)) },
                )
            }
        },
    ) {
        states.SaveableStateProvider(open) {
            when (open) {
                Tab.Home, Tab.Library -> EmptyScreen(
                    UiR.drawable.ic_book,
                    stringResource(R.string.no_books),
                    stringResource(R.string.no_books_text),
                )
                Tab.More -> MoreScreen(onAbout)
            }
        }
    }
}

@Composable
private fun shippedComponents() = LocalResources.current.let { resources ->
    produceState(emptyList<Component>(), resources) {
        value = withContext(Dispatchers.IO) {
            componentsOf(resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() })
        }
    }
}
