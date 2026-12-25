package org.bookduet.screen.settings.privacy

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.net.URLDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.bookduet.library.Settings
import org.bookduet.screen.settings.AboutApp
import org.bookduet.screen.settings.newDatabase
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CrashesTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = newDatabase()
    private val settings = Settings(database.settings())
    private val crashes = Crashes(context, settings, AboutApp("1.0") { "" })
    private val before = Thread.getDefaultUncaughtExceptionHandler()
    private val scope = CoroutineScope(Dispatchers.Default)
    private var toAndroid = 0

    @After
    fun close() {
        scope.cancel()
        Thread.setDefaultUncaughtExceptionHandler(before)
        database.close()
    }

    private suspend fun crash() {
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> toAndroid++ }
        scope.launch { crashes.keep() }
        delay(300)
        val problem = IllegalStateException("Emma by Jane Austen", RuntimeException("https://home.example"))
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), problem)
    }

    @Test
    fun `a crash is written down without titles or addresses, and offered once`() = runBlocking {
        settings.set(Crashes.Wanted, true)
        crash()
        assertThat(toAndroid).isEqualTo(1)
        val report = URLDecoder.decode(crashes.take()!!, "UTF-8")
        assertThat(report).startsWith("https://github.com/bookduet/bookduet/issues/new?")
        assertThat(report).contains("java.lang.IllegalStateException\n  org.bookduet")
        assertThat(report).doesNotContain("Emma")
        assertThat(report).doesNotContain("home.example")
        assertThat(crashes.take()).isNull()
    }

    @Test
    fun `nothing is written while reports are off, and Android still hears of it`() = runBlocking {
        crash()
        assertThat(toAndroid).isEqualTo(1)
        settings.set(Crashes.Wanted, true)
        assertThat(crashes.take()).isNull()
    }
}
