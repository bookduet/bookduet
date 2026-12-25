package org.bookduet.screen.taste

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AmazonReminderTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val shown get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications

    private fun waiting() = WorkManager.getInstance(app).getWorkInfosForUniqueWork(AmazonReminder.Name).get()
        .filterNot { it.state.isFinished }

    @Test
    fun `it waits three days, once, until it isn't wanted`() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        val reminder = AmazonReminder(app)
        reminder.inThreeDays()
        reminder.inThreeDays()
        assertThat(waiting().map { it.initialDelayMillis }).containsExactly(Duration.ofDays(3).toMillis())
        reminder.stop()
        assertThat(waiting()).isEmpty()
    }

    @Test
    fun `it says so only when Android lets it`() = runTest {
        val worker = TestListenableWorkerBuilder<RemindOfAmazon>(app).build()
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertThat(worker.doWork()).isEqualTo(Result.success())
        assertThat(shown).isEmpty()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertThat(worker.doWork()).isEqualTo(Result.success())
        assertThat(shown).hasSize(1)
    }
}
