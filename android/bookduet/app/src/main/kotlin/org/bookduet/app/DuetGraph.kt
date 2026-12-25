package org.bookduet.app

import android.app.Application
import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Multibinds
import dev.zacsweers.metro.Provides
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import okhttp3.OkHttpClient
import org.bookduet.library.Listening
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.nav.Screens
import org.bookduet.player.PlayerParts
import org.bookduet.screen.settings.AboutApp
import org.bookduet.sources.Secrets
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.DuetDatabase

/** The whole app, joined. A module adds to it by itself: see `@ContributesBinding` and `@ContributesIntoSet` there. */
@DependencyGraph(AppScope::class)
interface AppGraph : DuetGraph {
    @DependencyGraph.Factory
    interface Factory : DuetGraph.Factory<AppGraph>
}

/** What a joined app offers. The end-to-end tests join their own. */
interface DuetGraph {
    val listening: Listening
    val sources: Sources
    val screens: Set<Screens>
    val settings: Settings
    val shelf: Shelf
    val playing: PlayerParts

    /** Empty until the first kind of source joins by itself. */
    @Multibinds(allowEmpty = true) fun kinds(): Set<SourceKind>

    @Provides fun context(app: Application): Context = app

    /** What the app meets outside itself. */
    interface Factory<G : DuetGraph> {
        @Suppress("LongParameterList")
        fun create(
            @Provides app: Application,
            @Provides database: DuetDatabase,
            @Provides http: OkHttpClient,
            @Provides clock: Clock,
            @Provides secrets: Secrets,
            @Provides about: AboutApp,
            /** For work that goes on when the screen that asked for it is gone. */
            @Provides scope: CoroutineScope
        ): G
    }
}
