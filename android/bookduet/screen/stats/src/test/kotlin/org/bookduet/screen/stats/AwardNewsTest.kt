package org.bookduet.screen.stats

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.bookduet.library.Goals
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AwardNewsTest {

    private val worked = AtomicInteger()

    /** Only the awards ask for the series. */
    private val world = WithDatabase { if ("AS yours" in it) worked.incrementAndGet() }
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(Dispatchers.Default)

    @After
    fun close() {
        scope.cancel()
        world.database.close()
    }

    private suspend fun start(pause: Long) {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        scope.launch { AwardNews(scope, world.settings, world.stats, Notices(app)).tell(pause) }
        withTimeout(5_000) { while (worked.get() == 0) delay(5) }
        delay(100)
    }

    private val said get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.size

    @Test
    fun `awards aren't worked out for every page`() = runBlocking<Unit> {
        world.add("Emma")
        start(pause = 60_000)
        repeat(20) {
            world.sat("2026-12-24T10:${10 + it}", 1)
            delay(10)
        }
        assertThat(worked.get()).isEqualTo(1)
    }

    @Test
    fun `an award is said once, also when it was gone for a while`() = runBlocking<Unit> {
        world.add("Emma")
        (18..23).forEach { world.sat("2026-12-${it}T10:00", 30) }
        start(pause = 10)
        world.sat("2026-12-24T10:00", 30)
        withTimeout(5_000) { while (said == 0) delay(5) }
        delay(100)
        assertThat(said).isEqualTo(1)
        app.getSystemService(NotificationManager::class.java).cancelAll()
        world.settings.set(Goals.Streak, false)
        world.sat("2026-12-24T11:00", 1)
        delay(200)
        world.settings.set(Goals.Streak, true)
        world.sat("2026-12-24T12:00", 1)
        delay(200)
        assertThat(said).isEqualTo(0)
    }
}
