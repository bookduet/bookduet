package org.bookduet.screen.settings.notices

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.bookduet.library.Following
import org.bookduet.library.Goals
import org.bookduet.library.ReadingTime
import org.bookduet.library.RoomShelf
import org.bookduet.library.Settings
import org.bookduet.screen.settings.MovedClock
import org.bookduet.screen.settings.OnlyKinds
import org.bookduet.screen.settings.ToldAdvice
import org.bookduet.screen.settings.backup.Backups
import org.bookduet.screen.settings.backup.CopyReader
import org.bookduet.screen.settings.backup.CopyWriter
import org.bookduet.screen.settings.backup.Restore
import org.bookduet.screen.settings.launchable
import org.bookduet.screen.settings.newDatabase
import org.bookduet.server.Kept
import org.bookduet.server.ServerCopy
import org.bookduet.store.Setting
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** What the reader wants and what Android is asked to do. */
@RunWith(RobolectricTestRunner::class)
class RoundsTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val database = newDatabase()
    private val clock = MovedClock(Instant.now())
    private val advice = ToldAdvice().apply { there.value = false }
    private val settings = Settings(database.settings())
    private val evening = Evening(
        app,
        NewsFinder(
            database.news(),
            database.nexts(),
            advice,
            Following(database.tastes()),
            database.answers(),
            settings,
            clock
        ),
        Notices(launchable(app)),
        settings,
        ReadingTime(database.stats(), settings, clock),
        RoomShelf(database.books(), database.readings())
    )
    private var onServer: Kept? = null
    private val server = object : ServerCopy {
        override suspend fun keep(at: Long, replacing: Boolean, open: () -> java.io.InputStream) = false

        override suspend fun kept() = onServer
    }
    private val backups = Backups(
        app,
        CopyWriter(database, clock),
        CopyReader(),
        Restore(database, CopyReader(), OnlyKinds(), clock),
        server,
        settings,
        clock
    )
    private val scope = CoroutineScope(Dispatchers.Default)
    private val rounds = Rounds(app, settings, advice, evening, backups, Notices(launchable(app)), scope, clock)

    @Before
    fun start() = WorkManagerTestInitHelper.initializeTestWorkManager(app)

    @After
    fun close() {
        scope.cancel()
        database.close()
    }

    private fun planned(round: String): WorkInfo? =
        WorkManager.getInstance(app).getWorkInfosForUniqueWork(round).get(5, TimeUnit.SECONDS)
            .singleOrNull { !it.state.isFinished }

    private suspend fun until(what: () -> Boolean) = withTimeout(10_000) { while (!what()) delay(20) }

    @Test
    fun `the evening is planned while something of it is wanted, at the chosen time`() = runBlocking {
        rounds.start()
        settings.set(Goals.RemindAt, 8 * 60)
        settings.set(Goals.Remind, true)
        until { planned(Rounds.EveningRound) != null }
        val first = planned(Rounds.EveningRound)!!
        assertThat(Instant.ofEpochMilli(first.nextScheduleTimeMillis).atZone(clock.zone).hour).isEqualTo(8)
        settings.set(Goals.RemindAt, 22 * 60)
        until {
            Instant.ofEpochMilli(planned(Rounds.EveningRound)!!.nextScheduleTimeMillis).atZone(clock.zone).hour == 22
        }
        settings.set(Goals.Remind, false)
        until { planned(Rounds.EveningRound) == null }
    }

    @Test
    fun `the night's copy waits for a server and for the network`() = runBlocking {
        rounds.start()
        settings.set(Goals.Remind, true)
        until { planned(Rounds.EveningRound) != null }
        assertThat(planned(Rounds.NightRound)).isNull()
        advice.there.value = true
        until { planned(Rounds.NightRound) != null }
        assertThat(planned(Rounds.NightRound)!!.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        settings.set(Backups.OnServer, false)
        until { planned(Rounds.NightRound) == null }
    }

    @Test
    fun `opening the app doesn't put off a round that still waits`() = runBlocking {
        settings.set(Goals.Remind, true)
        rounds.start()
        until { planned(Rounds.EveningRound) != null }
        val first = planned(Rounds.EveningRound)!!.nextScheduleTimeMillis
        // The next day an hour late, as when there was no network.
        clock.at = Instant.ofEpochMilli(first).plusSeconds(3_600)
        Rounds(app, settings, advice, evening, backups, Notices(app), scope, clock).start()
        settings.set(NoticeChoices.NextInSeries, true)
        delay(500)
        assertThat(planned(Rounds.EveningRound)!!.nextScheduleTimeMillis).isEqualTo(first)
        assertThat(rounds.run(Rounds.EveningRound)).isTrue()
        until { planned(Rounds.EveningRound)!!.nextScheduleTimeMillis > first }
    }

    @Test
    fun `an evening that comes only the next morning says nothing, and waits for that day's evening`() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = app.getSystemService(NotificationManager::class.java)
        settings.set(Goals.Remind, true)
        settings.set(Goals.RemindAt, 21 * 60)
        clock.at = Instant.parse("2027-01-12T08:00:00Z")
        assertThat(rounds.run(Rounds.EveningRound)).isTrue()
        assertThat(shadowOf(manager).allNotifications).isEmpty()
        assertThat(Instant.ofEpochMilli(planned(Rounds.EveningRound)!!.nextScheduleTimeMillis))
            .isEqualTo(Instant.parse("2027-01-12T21:00:00Z"))
        clock.at = Instant.parse("2027-01-12T21:20:00Z")
        assertThat(rounds.run(Rounds.EveningRound)).isTrue()
        assertThat(shadowOf(manager).allNotifications).hasSize(1)
    }

    @Test
    fun `after a journey the evening is planned for the time there`() = runBlocking {
        settings.set(Goals.Remind, true)
        settings.set(Goals.RemindAt, 21 * 60)
        clock.at = Instant.parse("2027-01-12T08:00:00Z")
        rounds.start()
        until { planned(Rounds.EveningRound) != null }
        clock.place = ZoneId.of("Asia/Tokyo")
        Rounds(app, settings, advice, evening, backups, Notices(app), scope, clock).start()
        until {
            Instant.ofEpochMilli(planned(Rounds.EveningRound)!!.nextScheduleTimeMillis) ==
                Instant.parse("2027-01-12T12:00:00Z")
        }
    }

    @Test
    fun `a time that isn't one doesn't stop the app`() = runBlocking {
        database.settings().put(Setting(Goals.RemindAt.name, "999999"))
        settings.set(Goals.Remind, true)
        rounds.start()
        until { planned(Rounds.EveningRound) != null }
    }

    @Test
    fun `the reader is asked once about another phone's copy`() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = app.getSystemService(NotificationManager::class.java)
        onServer = Kept.Copy(5, ByteArray(0))
        assertThat(rounds.run(Rounds.NightRound)).isTrue()
        assertThat(shadowOf(manager).allNotifications.single().channelId).isEqualTo("copy")
        manager.cancelAll()
        assertThat(rounds.run(Rounds.NightRound)).isTrue()
        assertThat(shadowOf(manager).allNotifications).isEmpty()
    }

    @Test
    fun `a copy the server didn't take is tried again`() = runBlocking {
        assertThat(rounds.run(Rounds.NightRound)).isFalse()
        assertThat(rounds.run(Rounds.EveningRound)).isTrue()
    }
}
