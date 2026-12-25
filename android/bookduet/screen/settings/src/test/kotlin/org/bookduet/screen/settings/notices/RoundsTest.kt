package org.bookduet.screen.settings.notices

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.bookduet.library.Choices
import org.bookduet.library.Following
import org.bookduet.library.RoomShelf
import org.bookduet.library.Settings
import org.bookduet.screen.settings.MovedClock
import org.bookduet.screen.settings.OnlyKinds
import org.bookduet.screen.settings.ToldAdvice
import org.bookduet.screen.settings.backup.Backups
import org.bookduet.screen.settings.backup.CopyReader
import org.bookduet.screen.settings.backup.CopyWriter
import org.bookduet.screen.settings.backup.Restore
import org.bookduet.screen.settings.newDatabase
import org.bookduet.server.ServerCopy
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
        NewsFinder(database.news(), advice, Following(database.tastes()), database.answers(), settings, clock),
        Notices(app),
        settings,
        database.sittings(),
        RoomShelf(database.books(), database.readings()),
        clock
    )
    private val noServer = object : ServerCopy {
        override suspend fun keep(at: Long, open: () -> java.io.InputStream) = false

        override suspend fun kept() = null
    }
    private val backups = Backups(
        app,
        CopyWriter(database, clock),
        CopyReader(),
        Restore(database, CopyReader(), OnlyKinds(), clock),
        noServer,
        settings,
        clock
    )
    private val rounds = Rounds(app, settings, advice, evening, backups, clock)
    private val scope = CoroutineScope(Dispatchers.Default)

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
        scope.launch { rounds.keep() }
        settings.set(Choices.RemindAt, 8 * 60)
        settings.set(Choices.Remind, true)
        until { planned(Rounds.EveningRound) != null }
        val first = planned(Rounds.EveningRound)!!
        assertThat(Instant.ofEpochMilli(first.nextScheduleTimeMillis).atZone(clock.zone).hour).isEqualTo(8)
        settings.set(Choices.RemindAt, 22 * 60)
        until {
            Instant.ofEpochMilli(planned(Rounds.EveningRound)!!.nextScheduleTimeMillis).atZone(clock.zone).hour == 22
        }
        settings.set(Choices.Remind, false)
        until { planned(Rounds.EveningRound) == null }
    }

    @Test
    fun `the night's copy waits for a server and for the network`() = runBlocking {
        scope.launch { rounds.keep() }
        settings.set(Choices.Remind, true)
        until { planned(Rounds.EveningRound) != null }
        assertThat(planned(Rounds.NightRound)).isNull()
        advice.there.value = true
        until { planned(Rounds.NightRound) != null }
        assertThat(planned(Rounds.NightRound)!!.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        settings.set(Backups.OnServer, false)
        until { planned(Rounds.NightRound) == null }
    }

    @Test
    fun `a copy the server didn't take is tried again`() = runBlocking {
        assertThat(rounds.run(Rounds.NightRound)).isFalse()
        assertThat(rounds.run(Rounds.EveningRound)).isTrue()
    }
}
