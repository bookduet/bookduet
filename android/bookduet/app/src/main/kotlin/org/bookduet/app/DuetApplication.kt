package org.bookduet.app

import android.app.Application
import androidx.activity.ComponentActivity
import dev.zacsweers.metro.createGraphFactory
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import okhttp3.OkHttpClient
import org.bookduet.nav.Outside
import org.bookduet.nav.To
import org.bookduet.player.HasPlayer
import org.bookduet.screen.settings.AboutApp
import org.bookduet.sources.KeystoreSecrets
import org.bookduet.sources.Secrets
import org.bookduet.store.DuetDatabase

open class DuetApplication : Application(), HasPlayer {

    open val graph: DuetGraph by lazy {
        createGraphFactory<AppGraph.Factory>()
            .with(DuetDatabase.open(this), OkHttpClient(), Clock.systemDefaultZone(), KeystoreSecrets(this))
    }

    override val playing get() = graph.playing

    /** Places asked for from outside the app's own screens, as by a tap on the notification of the player. */
    internal val asked = Channel<To>(Channel.CONFLATED)

    /** Tests answer for the browser, the file picker and the rest of the phone. */
    internal open fun outside(activity: ComponentActivity): Outside = AndroidOutside(activity)

    protected fun <G : DuetGraph> DuetGraph.Factory<G>.with(
        database: DuetDatabase,
        http: OkHttpClient,
        clock: Clock,
        secrets: Secrets,
        version: String = BuildConfig.VERSION_NAME
    ): G = create(
        this@DuetApplication,
        database,
        http,
        clock,
        secrets,
        AboutApp(version) {
            resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() }
        },
        CoroutineScope(SupervisorJob() + Dispatchers.Default)
    )
}
