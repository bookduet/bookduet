package org.bookduet.app

import android.app.Application
import androidx.activity.ComponentActivity
import dev.zacsweers.metro.createGraphFactory
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.bookduet.nav.Outside
import org.bookduet.screen.settings.AboutApp
import org.bookduet.screen.settings.notices.HasRounds
import org.bookduet.screen.settings.notices.Rounds
import org.bookduet.sources.KeystoreSecrets
import org.bookduet.sources.Secrets
import org.bookduet.store.DuetDatabase

open class DuetApplication :
    Application(),
    HasRounds {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    open val graph: DuetGraph by lazy {
        graphWith(DuetDatabase.open(this), OkHttpClient(), Clock.systemDefaultZone(), KeystoreSecrets(this))
    }

    /** Whether nothing is drawn until the look is known. It never would be on a test's clock, which drawing moves. */
    internal open val holdsFirstFrame: Boolean get() = true

    override val rounds: Rounds get() = graph.rounds

    override fun onCreate() {
        super.onCreate()
        begin()
    }

    /** What goes on without a screen. The end-to-end tests go without it. */
    protected open fun begin() {
        scope.launch { graph.crashes.keep() }
        scope.launch { graph.rounds.keep() }
        scope.launch { graph.whenReady.watch() }
    }

    /** Tests answer for the browser, the file picker and the rest of the phone. */
    internal open fun outside(activity: ComponentActivity): Outside = AndroidOutside(activity)

    protected fun graphWith(
        database: DuetDatabase,
        http: OkHttpClient,
        clock: Clock,
        secrets: Secrets,
        version: String = BuildConfig.VERSION_NAME
    ): DuetGraph = createGraphFactory<DuetGraph.Factory>().create(
        this,
        database,
        http,
        clock,
        secrets,
        AboutApp(version) {
            resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() }
        },
        scope
    )
}
