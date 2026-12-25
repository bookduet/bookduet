package org.bookduet.screen.stats

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import dev.zacsweers.metro.Inject
import org.bookduet.ui.R as UiR

/** The two things this area may say while the app is closed: time to read, and an award. */
@Inject
class Notices(private val context: Context) {

    fun remind() =
        show(RemindId, context.getString(R.string.notice_remind), context.getString(R.string.notice_remind_text))

    fun earned(award: Award) = show(AwardId, context.getString(R.string.notice_award), context.resources.nameOf(award))

    @SuppressLint("MissingPermission")
    private fun show(id: Int, title: String, text: String) {
        // The reader may have taken the permission back since.
        val allowed = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
        if (allowed != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(Channel, context.getString(R.string.notice_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        manager.notify(
            id,
            Notification.Builder(context, Channel).setSmallIcon(UiR.drawable.ic_book).setContentTitle(title)
                .setContentText(text).setContentIntent(open).setAutoCancel(true).build()
        )
    }

    private companion object {
        const val Channel = "reading"
        const val RemindId = 101
        const val AwardId = 102
    }
}
