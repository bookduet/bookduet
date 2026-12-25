package org.bookduet.sources

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.os.PersistableBundle
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Downloads, run by Android: it keeps the app alive for them, and shows the reader that it does. */
class SavingJob : JobService() {
    private val scope = CoroutineScope(Dispatchers.Default)
    private val chores get() = (application as HasChores).chores

    override fun onStartJob(params: JobParameters): Boolean {
        if (params.isUserInitiatedJob) {
            setNotification(params, Id, notification(), JOB_END_NOTIFICATION_POLICY_REMOVE)
        }
        scope.launch {
            val done = chores.files.run()
            jobFinished(params, !done)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        chores.pause()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val channel = NotificationChannel(Channel, getString(R.string.downloads), NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        return Notification.Builder(this, Channel).setContentTitle(getString(R.string.downloading))
            .setSmallIcon(android.R.drawable.stat_sys_download).setOngoing(true).build()
    }

    internal companion object {
        const val Id = 1
        const val Channel = "downloads"
    }
}

@ContributesBinding(AppScope::class)
@Inject
class AndroidSavingJobs(private val context: Context) : SavingJobs {
    private val scheduler = context.getSystemService(JobScheduler::class.java)
    private val network = context.getSystemService(ConnectivityManager::class.java)

    override fun ask(wifiOnly: Boolean, bytes: Long) {
        val type = if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
        // Asking again would stop the one that runs, and with it the downloads.
        if (scheduler.getPendingJob(SavingJob.Id)?.extras?.getInt(Network) == type) return
        try {
            scheduler.schedule(job(type, bytes).setUserInitiated(true).build())
        } catch (_: SecurityException) {
            // Only while the app is open may it be the reader's wish. Later it is an ordinary job.
            scheduler.schedule(job(type, bytes).build())
        }
    }

    private fun job(type: Int, bytes: Long) =
        JobInfo.Builder(SavingJob.Id, ComponentName(context, SavingJob::class.java)).setRequiredNetworkType(type)
            .setEstimatedNetworkBytes(bytes, 0).setPersisted(true)
            .setExtras(PersistableBundle().apply { putInt(Network, type) })

    override fun forget() = scheduler.cancel(SavingJob.Id)

    override fun fits(wifiOnly: Boolean) =
        network.activeNetwork != null && !(wifiOnly && network.isActiveNetworkMetered)

    private companion object {
        const val Network = "network"
    }
}
