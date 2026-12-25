package org.bookduet.screen.settings.notices

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.bookduet.library.Settings
import org.bookduet.screen.settings.launchable
import org.bookduet.screen.settings.newDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Saving
import org.bookduet.store.SavingState
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class WhenReadyTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val database = newDatabase()
    private val settings = Settings(database.settings())
    private val scope = CoroutineScope(Dispatchers.Default)
    private val ready = WhenReady(
        app,
        database.savings(),
        database.books(),
        database.news(),
        Notices(launchable(app)),
        settings
    )

    @Before
    fun behind() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        importance(RunningAppProcessInfo.IMPORTANCE_CACHED)
    }

    private fun importance(value: Int) {
        val me = RunningAppProcessInfo(app.packageName, android.os.Process.myPid(), arrayOf(app.packageName))
        me.importance = value
        shadowOf(app.getSystemService(ActivityManager::class.java)).setProcesses(listOf(me))
    }

    @After
    fun close() {
        scope.cancel()
        database.close()
    }

    private fun titles() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        .map { it.extras.getCharSequence(Notification.EXTRA_TITLE).toString() }

    private suspend fun two(): List<Long> {
        database.books().add(
            "s",
            listOf("One", "Two").map { FoundBook(it, it, "Ann", listOf(FoundFile("epub"))) },
            1
        )
        return listOf("One", "Two").map { database.books().copies(database.books().search(it).single().id).single().id }
    }

    private suspend fun arrives(copy: Long) {
        database.books().setSaved(copy, "/books/$copy.epub")
        database.savings().delete(copy)
    }

    private suspend fun settle() = delay(300)

    @Test
    fun `downloads are told of together, when the last is done`() = runBlocking {
        val (one, two) = two()
        listOf(one, two).forEach { database.savings().put(Saving(it, SavingState.Running, askedAt = 1)) }
        scope.launch { ready.watch() }
        settle()
        arrives(one)
        settle()
        assertThat(titles()).isEmpty()
        arrives(two)
        withTimeout(5_000) { while (titles().isEmpty()) delay(20) }
        assertThat(titles()).isEqualTo(listOf("2 books are saved on this phone"))
    }

    @Test
    fun `a download that was stopped, or that the reader sees arrive, isn't told of`() = runBlocking {
        val (one, two) = two()
        scope.launch { ready.watch() }
        database.savings().put(Saving(one, SavingState.Running, askedAt = 1))
        settle()
        database.savings().delete(one)
        settle()
        importance(RunningAppProcessInfo.IMPORTANCE_FOREGROUND)
        database.savings().put(Saving(two, SavingState.Running, askedAt = 1))
        settle()
        arrives(two)
        settle()
        assertThat(titles()).isEmpty()
    }

    @Test
    fun `a voice that is ready is told of unless that is off`() = runBlocking {
        two()
        ready.voice(1)
        assertThat(titles()).containsExactly("One can be read aloud now")
        app.getSystemService(NotificationManager::class.java).cancelAll()
        settings.set(NoticeChoices.Ready, false)
        ready.voice(1)
        assertThat(titles()).isEmpty()
    }
}
