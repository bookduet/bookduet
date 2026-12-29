package org.bookduet.app

import android.app.Application
import androidx.activity.ComponentActivity
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dev.zacsweers.metro.createGraphFactory
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import okhttp3.OkHttpClient
import org.bookduet.library.sync.HasSyncing
import org.bookduet.nav.Outside
import org.bookduet.nav.To
import org.bookduet.player.HasMadeBooks
import org.bookduet.player.HasPlayer
import org.bookduet.screen.reader.page.Pages
import org.bookduet.screen.reader.page.WebPages
import org.bookduet.screen.settings.AboutApp
import org.bookduet.screen.settings.notices.HasRounds
import org.bookduet.sources.HasChores
import org.bookduet.sources.KeystoreSecrets
import org.bookduet.sources.Secrets
import org.bookduet.store.DuetDatabase

open class DuetApplication :
    Application(),
    SingletonImageLoader.Factory,
    HasRounds,
    HasChores,
    HasSyncing,
    HasPlayer,
    HasMadeBooks {
    private val http by lazy { OkHttpClient() }

    open val graph: DuetGraph by lazy {
        createGraphFactory<AppGraph.Factory>()
            .with(DuetDatabase.open(this), http, PhoneClock, KeystoreSecrets(this))
    }

    override val rounds get() = graph.rounds
    override val chores get() = graph.chores
    override val syncing get() = graph.syncing
    override val playing get() = graph.playing
    override val madeBooks get() = graph.madeBooks

    /** Places asked for from outside the app's own screens, as by a tap on a notification. */
    internal val asked = Channel<To>(Channel.CONFLATED)

    /** Whether nothing is drawn until the look is known. It never would be on a test's clock, which drawing moves. */
    internal open val holdsFirstFrame: Boolean get() = true

    override fun newImageLoader(context: PlatformContext) = coverLoader(context, {
        graph.http.newCall(it)
    }) { graph.sources }

    override fun onCreate() {
        super.onCreate()
        begin()
    }

    /** The end-to-end tests have no app yet when Android starts this. */
    protected open fun begin() = chores.begin()

    /** Whether the phone has a network. */
    internal open val online: Flow<Boolean> by lazy { networkOf(this) }

    /** Tests answer for the browser, the file picker and the rest of the phone. */
    internal open fun outside(activity: ComponentActivity): Outside = AndroidOutside(activity)

    @Suppress("LongParameterList") // Everything a test puts something else in place of.
    protected fun <G : DuetGraph> DuetGraph.Factory<G>.with(
        database: DuetDatabase,
        http: OkHttpClient,
        clock: Clock,
        secrets: Secrets,
        version: String = BuildConfig.VERSION_NAME,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        pages: Pages = WebPages
    ): G = create(
        this@DuetApplication,
        database,
        http,
        clock,
        secrets,
        AboutApp(version) {
            resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() }
        },
        scope,
        pages
    ).also { graph -> graph.atStart.forEach { it.start() } }
}
