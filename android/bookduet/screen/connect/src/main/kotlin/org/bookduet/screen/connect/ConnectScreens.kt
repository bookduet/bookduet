package org.bookduet.screen.connect

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bookduet.library.Choice
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.sources.Sources
import org.bookduet.store.CopyOfWork

@ContributesIntoSet(AppScope::class)
@Inject
class ConnectScreens(
    private val sources: Sources,
    private val all: () -> SourcesModel,
    private val signIn: SignInModel.Factory,
    private val details: DetailsModel.Factory,
    private val one: SourceModel.Factory,
    private val libraries: LibrariesModel.Factory,
    private val downloads: () -> DownloadsModel
) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.Sources> {
            val view by viewModel { all() }.view.collectAsStateWithLifecycle()
            SourcesScreen(view, go::to, go::back)
        }
        entry<To.AddSource> { AddSourceScreen(sources.kinds, go::to, go::back) }
        entry<To.SignIn> { place ->
            SignInScreen(viewModel { signIn.create(place.kind, place.source) }, place.source, go)
        }
        entry<To.ConnectionDetails> { place ->
            val note = sources.kinds.find { it.id == place.kind }?.signIn?.noteAtHome
            DetailsScreen(viewModel { details.create(place.source) }, note, go::back)
        }
        entry<To.Source> { place -> Source(viewModel { one.create(place.id) }, go) }
        entry<To.LibrariesToShow> { place ->
            LibrariesScreen(viewModel { libraries.create(place.source) }, go::back)
        }
        entry<To.Downloads> { Downloads(viewModel { downloads() }, go) }
    }

    @Composable
    private fun Source(model: SourceModel, go: Go) {
        val view by model.view.collectAsStateWithLifecycle()
        SourceScreen(
            view,
            object : SourceActions {
                override fun check() = model.check()

                override fun use(use: SourceView.Use, on: Boolean) {
                    model.use(use, on)
                }

                override fun remove() {
                    model.remove()
                    go.back()
                }

                override fun go(place: To) = go.to(place)

                override fun back() = go.back()
            }
        )
    }

    @Composable
    private fun Downloads(model: DownloadsModel, go: Go) {
        val view by model.view.collectAsStateWithLifecycle()
        val outside = LocalOutside.current
        var free by remember { mutableLongStateOf(0) }
        LaunchedEffect(view.saved) { free = withContext(Dispatchers.IO) { outside.free() } }
        DownloadsScreen(
            view,
            free,
            object : DownloadsActions {
                override fun stop(copy: CopyOfWork) {
                    model.stop(copy)
                }

                override fun again(copy: CopyOfWork) {
                    model.again(copy)
                }

                override fun set(rule: Choice<Boolean>, on: Boolean) {
                    model.set(rule, on)
                }

                override fun go(place: To) = go.to(place)

                override fun back() = go.back()
            }
        )
    }
}
