package org.bookduet.sources

import android.content.Context
import android.net.ConnectivityManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.store.Connected

/** What the app does by itself: it goes on with downloads, and asks the sources what is new. */
@SingleIn(AppScope::class)
@Inject
class Chores(
    private val context: Context,
    private val sources: Sources,
    internal val files: SavedFiles,
    private val reach: Reach,
    private val clock: Clock,
    private val scope: CoroutineScope
) {
    /** When Android starts the app, also when nothing of it is seen. */
    fun begin() {
        reach.follow(context.getSystemService(ConnectivityManager::class.java))
        scope.launch { files.start() }
        scope.launch { files.follow() }
        val daily = PeriodicWorkRequestBuilder<DailyCheck>(1, TimeUnit.DAYS)
            .setConstraints(Constraints(requiredNetworkType = NetworkType.UNMETERED)).build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork("check", ExistingPeriodicWorkPolicy.KEEP, daily)
    }

    /** When the reader opens the app or comes back to it. What was asked a moment ago isn't asked again. */
    fun opened() {
        scope.launch {
            sources.connected.first().filter { isDue(it) }.forEach { launch { sources.check(it.id) } }
        }
    }

    /** Folders are close by, and what the reader just put there should show. */
    private suspend fun isDue(connected: Connected): Boolean {
        val isPhone = sources.kinds.find { it.id == connected.kind }?.shown?.group == SourceKind.Group.Phone
        val since = clock.millis() - (connected.checkedAt ?: 0)
        if (!isPhone) return since > Recent
        return since > RecentFolders && sources.source(connected.id)?.folders?.all()?.first().orEmpty().isNotEmpty()
    }

    internal fun pause() {
        scope.launch { files.pause() }
    }

    internal suspend fun check() = sources.check()

    private companion object {
        val Recent = TimeUnit.HOURS.toMillis(2)

        /** Android's own folder picker, too, sends the app away and back. */
        val RecentFolders = TimeUnit.MINUTES.toMillis(1)
    }
}

/** The application: what Android starts by itself finds the rest of the app through it. */
interface HasChores {
    val chores: Chores
}

class DailyCheck(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        (applicationContext as HasChores).chores.check()
        return Result.success()
    }
}
