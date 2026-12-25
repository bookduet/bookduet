package org.bookduet.library.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import java.util.concurrent.TimeUnit

/** Sees to it that what a server missed is tried again, also when the app isn't open any more. */
fun interface Later {
    fun plan()
}

/** Android starts it when there is a connection, and again after a longer and longer time while a server is silent. */
@ContributesBinding(AppScope::class)
@Inject
class WhenConnected(private val context: Context) : Later {
    override fun plan() {
        val work = OneTimeWorkRequestBuilder<SyncJob>()
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniqueWork("sync", ExistingWorkPolicy.KEEP, work)
    }
}

/** The application: what Android starts by itself finds the rest of the app through it. */
interface HasSyncing {
    val syncing: Syncing
}

class SyncJob(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val syncing = (applicationContext as? HasSyncing)?.syncing ?: return Result.failure()
        return if (syncing.all()) Result.success() else Result.retry()
    }
}
