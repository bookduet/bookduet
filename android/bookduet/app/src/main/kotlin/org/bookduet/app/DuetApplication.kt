package org.bookduet.app

import android.app.Application
import androidx.activity.ComponentActivity
import dev.zacsweers.metro.createGraphFactory
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import org.bookduet.nav.Outside
import org.bookduet.screen.settings.AboutApp
import org.bookduet.sources.HasChores
import org.bookduet.sources.KeystoreSecrets
import org.bookduet.sources.Secrets
import org.bookduet.store.DuetDatabase

open class DuetApplication :
    Application(),
    HasChores {

    open val graph: DuetGraph by lazy {
        graphWith(DuetDatabase.open(this), OkHttpClient(), Clock.systemDefaultZone(), KeystoreSecrets(this))
    }

    override val chores get() = graph.chores

    override fun onCreate() {
        super.onCreate()
        begin()
    }

    /** The end-to-end tests have no app yet when Android starts this. */
    protected open fun begin() = chores.begin()

    /** Tests answer for the browser, the file picker and the rest of the phone. */
    internal open fun outside(activity: ComponentActivity): Outside = AndroidOutside(activity)

    @Suppress("LongParameterList")
    protected fun graphWith(
        database: DuetDatabase,
        http: OkHttpClient,
        clock: Clock,
        secrets: Secrets,
        version: String = BuildConfig.VERSION_NAME,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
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
