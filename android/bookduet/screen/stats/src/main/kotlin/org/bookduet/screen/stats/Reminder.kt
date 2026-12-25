package org.bookduet.screen.stats

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import java.time.Clock
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.library.AtStart
import org.bookduet.library.Goals
import org.bookduet.library.ReadingTime
import org.bookduet.library.Settings

/**
 * Reminds once a day, at the time the reader chose, unless today already counts. It follows the settings, wherever
 * they are changed.
 */
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@SingleIn(AppScope::class)
@Inject
class Reminder(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settings: Settings,
    private val time: ReadingTime,
    private val notices: Notices,
    private val clock: Clock
) : AtStart {

    override fun start() {
        scope.launch {
            var before: Int? = null
            var first = true
            combine(settings.of(Goals.Remind), settings.of(Goals.RemindAt)) { on, at -> at.takeIf { on } }
                .collect { at ->
                    // What was planned before the app was last closed still stands.
                    if (at != null) plan(at, if (first) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE)
                    if (at == null && before != null) WorkManager.getInstance(context).cancelUniqueWork(Name)
                    before = at
                    first = false
                }
        }
    }

    internal suspend fun now() {
        val today = time.lastDays(1).first()
        val habit = time.habit.first()
        if (today.none(habit::counts)) notices.remind()
        if (settings.of(Goals.Remind).first()) {
            plan(settings.of(Goals.RemindAt).first(), ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
    }

    private fun plan(at: Int, policy: ExistingWorkPolicy) {
        val work = OneTimeWorkRequestBuilder<ReminderWork>().setInitialDelay(untilNext(at, ZonedDateTime.now(clock)))
        WorkManager.getInstance(context).enqueueUniqueWork(Name, policy, work.build())
    }

    private companion object {
        const val Name = "reading reminder"
    }
}

/** How long from [now] until it is [at] minutes after midnight again. */
internal fun untilNext(at: Int, now: ZonedDateTime): Duration {
    val time = LocalTime.MIDNIGHT.plusMinutes(at.toLong())
    val today = now.with(time)
    return Duration.between(now, if (today.isAfter(now)) today else now.plusDays(1).with(time))
}

/** Android starts a [ReminderWork] by itself, and the app then says where the [Reminder] is. */
interface HasReminder {
    val reminder: Reminder
}

class ReminderWork(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        (applicationContext as HasReminder).reminder.now()
        return Result.success()
    }
}
