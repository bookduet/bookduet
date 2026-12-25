package org.bookduet.sources

import android.content.Context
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

/** What the app does by itself: it goes on with downloads, and asks the sources what is new. */
@SingleIn(AppScope::class)
@Inject
class Chores(
    private val context: Context,
    private val sources: Sources,
    internal val files: SavedFiles,
    private val clock: Clock,
    private val scope: CoroutineScope
) {
    /** When Android starts the app, also when nothing of it is seen. */
    fun begin() {
        scope.launch { files.start() }
        scope.launch { files.follow() }
        val daily = PeriodicWorkRequestBuilder<DailyCheck>(1, TimeUnit.DAYS)
            .setConstraints(Constraints(requiredNetworkType = NetworkType.UNMETERED)).build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork("check", ExistingPeriodicWorkPolicy.KEEP, daily)
    }

    /** When the reader opens the app. What was asked a moment ago isn't asked again. */
    fun opened() {
        scope.launch {
            sources.connected.first().filter { clock.millis() - (it.checkedAt ?: 0) > Recent }
                .forEach { launch { sources.check(it.id) } }
        }
    }

    internal fun pause() {
        scope.launch { files.pause() }
    }

    internal suspend fun check() = sources.check()

    private companion object {
        val Recent = TimeUnit.HOURS.toMillis(2)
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
