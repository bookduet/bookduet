package org.bookduet.library.sync

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What Android finds the rest of the app through. */
class AppWithSyncing :
    Application(),
    HasSyncing {
    override lateinit var syncing: Syncing
}

@RunWith(RobolectricTestRunner::class)
@Config(application = AppWithSyncing::class)
class LaterTest {
    private val app = ApplicationProvider.getApplicationContext<AppWithSyncing>()
    private val home = FakeServer()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val phone = TestPhone("Phone", mapOf("home" to home), TestTime(), scope = scope)

    @Before
    fun start() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        app.syncing = phone.syncing
    }

    @After
    fun close() {
        scope.cancel()
        phone.database.close()
    }

    private fun jobs(): List<WorkInfo> = WorkManager.getInstance(app).getWorkInfosForUniqueWork("sync").get()

    private suspend fun until(what: () -> Boolean) = withTimeout(10_000) { while (!what()) delay(20) }

    private fun connected() = WorkManagerTestInitHelper.getTestDriver(app)!!.setAllConstraintsMet(jobs().single().id)

    @Test
    fun `when there is a connection, what waited is sent, and tried again until it is taken`() = runBlocking {
        phone.reads(phone.has(), 0.1)
        phone.progress.stopped()
        repeat(2) { WhenConnected(app).plan() }
        assertThat(jobs().single().constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        assertThat(home.sent).isEmpty()

        home.offline = true
        connected()
        until { jobs().single().runAttemptCount == 1 && jobs().single().state == WorkInfo.State.ENQUEUED }
        home.offline = false
        WorkManagerTestInitHelper.getTestDriver(app)!!.setInitialDelayMet(jobs().single().id)
        connected()
        until { jobs().single().state == WorkInfo.State.SUCCEEDED }
        assertThat(home.places.single().fraction).isEqualTo(0.1)
    }
}
