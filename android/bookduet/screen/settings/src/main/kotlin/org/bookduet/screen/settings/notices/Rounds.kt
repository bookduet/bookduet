package org.bookduet.screen.settings.notices

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import java.time.Clock
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.library.AtStart
import org.bookduet.library.Goals
import org.bookduet.library.Settings
import org.bookduet.nav.To
import org.bookduet.screen.settings.R
import org.bookduet.screen.settings.backup.Backups
import org.bookduet.screen.settings.backup.Sent
import org.bookduet.server.Advice

/** What is done once a day without the reader: the [Evening]'s notification, and the copy of the [Night]. */
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@SingleIn(AppScope::class)
@Inject
class Rounds(
    private val context: Context,
    private val settings: Settings,
    private val advice: Advice,
    private val evening: Evening,
    private val backups: Backups,
    private val notices: Notices,
    private val scope: CoroutineScope,
    private val clock: Clock
) : AtStart {
    /** When the evening's round is. Null when nothing it could say is wanted. */
    private val eveningAt: Flow<LocalTime?> = combine(
        settings.of(Goals.Remind),
        settings.of(NoticeChoices.NextInSeries),
        settings.of(NoticeChoices.NewByAuthors),
        settings.of(NoticeChoices.GetsAudio),
        settings.of(Goals.RemindAt)
    ) { remind, series, authors, audio, at ->
        LocalTime.ofSecondOfDay(at * SecondsInMinute).takeIf { remind || series || authors || audio }
    }.distinctUntilChanged()

    private val nightAt: Flow<LocalTime?> =
        combine(settings.of(Backups.OnServer), advice.there) { on, there -> Night.takeIf { on && there } }

    /** Asks Android for the rounds that are wanted, now and whenever the reader changes their mind. */
    override fun start() {
        scope.launch {
            combine(eveningAt, nightAt) { evening, night -> evening to night }.collect { (evening, night) ->
                keep(EveningRound, evening)
                keep(NightRound, night)
            }
        }
    }

    /** Leaves a round alone that is planned for [at] here already: it may be late, and only wait for the network. */
    private suspend fun keep(round: String, at: LocalTime?) {
        val works = WorkManager.getInstance(context)
        val planned = works.getWorkInfosForUniqueWorkFlow(round).first().filterNot { it.state.isFinished }
        when {
            at == null -> works.cancelUniqueWork(round)
            planned.none { tag(at) in it.tags } -> plan(round, at)
        }
    }

    /** With the time zone, so that a round is planned anew after a journey. */
    private fun tag(at: LocalTime) = "$at ${clock.zone}"

    private fun plan(round: String, at: LocalTime) {
        // The next time is said each day anew, so that the clocks going forward or a slow phone don't shift it.
        val request = PeriodicWorkRequestBuilder<Round>(1, TimeUnit.DAYS)
            .setNextScheduleTimeOverride(nextAfter(ZonedDateTime.now(clock), at).toInstant().toEpochMilli())
            .setInputData(workDataOf(Name to round)).addTag(tag(at))
            .setConstraints(
                Constraints(if (round == NightRound) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED)
            ).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(round, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** False when it is worth trying again before the next day. */
    internal suspend fun run(round: String): Boolean {
        val (done, next) = if (round == EveningRound) {
            // Before its hour it is yesterday's, held up by a phone that slept or by a journey. Today's is still to come.
            if (eveningAt.first()?.isAfter(LocalTime.now(clock)) == false) evening.notice()
            true to eveningAt
        } else {
            sendCopy() to nightAt
        }
        if (done) next.first()?.let { plan(round, it) } ?: keep(round, null)
        return done
    }

    /** When another phone's copy is in the way, the reader is asked once. */
    private suspend fun sendCopy(): Boolean {
        val sent = backups.keepOnServer()
        if (sent == Sent.Asks && !settings.of(Backups.Asked).first()) {
            val text = context.getString(R.string.notice_copy_text)
            notices.show(Notice(Notice.About.Copy, context.getString(R.string.notice_copy), listOf(text), To.BackUp))
            settings.set(Backups.Asked, true)
        }
        return sent != Sent.Later
    }

    companion object {
        const val EveningRound = "evening"
        const val NightRound = "night"
        internal const val Name = "round"
        private const val SecondsInMinute = 60L
        private val Night = LocalTime.of(3, 10)

        /** The next [at] that is later than [now], in the reader's own time. */
        internal fun nextAfter(now: ZonedDateTime, at: LocalTime): ZonedDateTime =
            now.with(at).let { if (it.isAfter(now)) it else now.plusDays(1).with(at) }
    }
}

/** The app, for who is started by Android without it. */
interface HasRounds {
    val rounds: Rounds
}

class Round(context: Context, given: WorkerParameters) : CoroutineWorker(context, given) {
    override suspend fun doWork(): Result {
        val rounds = (applicationContext as? HasRounds)?.rounds ?: return Result.failure()
        val done = rounds.run(inputData.getString(Rounds.Name) ?: return Result.failure())
        return if (done || runAttemptCount >= MostTries) Result.success() else Result.retry()
    }

    private companion object {
        const val MostTries = 5
    }
}
