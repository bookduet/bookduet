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
import org.bookduet.screen.stats.HasReminder
import org.bookduet.screen.stats.Reminder
import org.bookduet.sources.KeystoreSecrets
import org.bookduet.sources.Secrets
import org.bookduet.store.DuetDatabase

open class DuetApplication : Application(), HasReminder {

    open val graph: DuetGraph by lazy {
        graphWith(DuetDatabase.open(this), OkHttpClient(), PhoneClock, KeystoreSecrets(this))
    }

    override val reminder: Reminder get() = graph.reminder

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
        CoroutineScope(SupervisorJob() + Dispatchers.Default)
    ).also { graph -> graph.atStart.forEach { it.start() } }
}
