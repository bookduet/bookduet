package org.bookduet.screen.settings.notices

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import org.bookduet.library.Choices
import org.bookduet.library.choice
import org.bookduet.nav.To
import org.bookduet.nav.arrivingAt
import org.bookduet.screen.settings.R
import org.bookduet.ui.R as UiR

/** What the reader wants to hear of. The reminder is one of the `Goals`: the goals show it too. */
object NoticeChoices {
    val NextInSeries = choice("notify.series", false)
    val NewByAuthors = choice("notify.authors", false)
    val GetsAudio = choice("notify.audio", false)
    val Ready = choice("notify.ready", true)

    /** Whether the reader was asked, of the app's own accord, if it may notify. */
    val Asked = choice(Choices.OnThisPhone + "notify.asked", false)
}

/** One notification, of the one a day or of what is ready. [lines] below [title], and [opens] when tapped. */
data class Notice(val about: About, val title: String, val lines: List<String>, val opens: To) {
    /** Android shows these by name in the phone's settings. A newer notice takes the place of the older one. */
    enum class About(val channel: String, val title: Int) {
        News("news", R.string.notice_news),
        Reminder("reminder", R.string.notice_reminder),
        Ready("ready", R.string.notice_ready),
        Copy("copy", R.string.backup)
    }
}

@SingleIn(AppScope::class)
@Inject
class Notices(private val context: Context) {
    private val manager get() = context.getSystemService(NotificationManager::class.java)

    /** Whether Android lets the app notify at all. */
    fun allowed(): Boolean = manager.areNotificationsEnabled() &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission", "NotificationPermission") // The first line asks.
    fun show(notice: Notice) {
        if (!allowed()) return
        val channel = notice.about.channel
        manager.createNotificationChannel(
            NotificationChannel(channel, context.getString(notice.about.title), NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            context,
            notice.about.ordinal,
            context.arrivingAt(notice.opens),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val built = Notification.Builder(context, channel).setSmallIcon(UiR.drawable.ic_book)
            .setContentTitle(notice.title).setContentText(notice.lines.joinToString(" · "))
            .setStyle(Notification.BigTextStyle().bigText(notice.lines.joinToString("\n")))
            .setContentIntent(open).setAutoCancel(true).build()
        val id = when (notice.about) {
            Notice.About.News, Notice.About.Reminder -> DailyId
            Notice.About.Ready -> ReadyId
            Notice.About.Copy -> CopyId
        }
        manager.notify(id, built)
    }

    private companion object {
        const val DailyId = 1
        const val ReadyId = 2
        const val CopyId = 3
    }
}
