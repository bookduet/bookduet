package org.bookduet.screen.taste

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.zacsweers.metro.Inject
import java.time.Duration
import org.bookduet.ui.R as UiR

/** Reminds the reader, once, that Amazon's file may have come. Android keeps the day, also over a restart. */
@Inject
class AmazonReminder(private val context: Context) {

    fun inThreeDays() {
        val work = OneTimeWorkRequestBuilder<RemindOfAmazon>().setInitialDelay(Duration.ofDays(Days)).build()
        WorkManager.getInstance(context).enqueueUniqueWork(Name, ExistingWorkPolicy.REPLACE, work)
    }

    fun stop() {
        WorkManager.getInstance(context).cancelUniqueWork(Name)
    }

    internal companion object {
        const val Name = "amazon-reminder"
        private const val Days = 3L
    }
}

class RemindOfAmazon(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val allowed = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
        if (allowed != PackageManager.PERMISSION_GRANTED) return Result.success()
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                Channel,
                context.getString(R.string.amazon_reminders),
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        val text = context.getString(R.string.amazon_reminder_text)
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        val shown = NotificationCompat.Builder(context, Channel)
            .setSmallIcon(UiR.drawable.ic_book)
            .setContentTitle(context.getString(R.string.amazon_reminder))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(AmazonReminder.Name, 0, shown)
        return Result.success()
    }

    private companion object {
        const val Channel = "reminders"
    }
}
