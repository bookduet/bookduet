package org.bookduet.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.bookduet.store.DuetDatabase
import org.bookduet.store.Setting
import org.bookduet.store.SettingRows
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ShownBooksTest {
    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()

    /** As a database that is busy: what is written comes a moment later. */
    private val rows = object : SettingRows {
        val kept = MutableStateFlow(emptyMap<String, Setting>())

        override fun all() = kept.map { it.values.toList() }

        override suspend fun put(setting: Setting) {
            withContext(Dispatchers.Default) { delay(200) }
            kept.update { it + (setting.name to setting) }
        }

        override suspend fun delete(name: String) = kept.update { it - name }
    }

    @After
    fun close() = database.close()

    @Test
    fun `two filters tapped at once are both on`() = runTest {
        val shown = ShownBooks(Settings(rows), database.connections())
        listOf(
            launch { shown.change { it.copy(unread = true) } },
            launch { shown.change { it.copy(audio = true) } }
        ).joinAll()
        assertThat(shown.shown.first()).isEqualTo(Shown(unread = true, audio = true))
    }

    @Test
    fun `what is chosen just before a screen closes counts`() = runTest {
        val shown = ShownBooks(Settings(rows), database.connections())
        listOf(
            launch(start = CoroutineStart.UNDISPATCHED) { shown.change { it.copy(unread = true) } },
            launch(start = CoroutineStart.UNDISPATCHED) { Settings(rows).set(Goals.RemindAt, 480) }
        ).forEach { it.cancelAndJoin() }
        assertThat(shown.shown.first()).isEqualTo(Shown(unread = true))
        assertThat(Settings(rows).of(Goals.RemindAt).first()).isEqualTo(480)
    }

    @Test
    fun `a time of day that isn't one counts as never chosen`() = runTest {
        rows.put(Setting(Goals.RemindAt.name, "999999"))
        assertThat(Settings(rows).of(Goals.RemindAt).first()).isEqualTo(21 * 60)
        rows.put(Setting(Goals.RemindAt.name, "480"))
        assertThat(Settings(rows).of(Goals.RemindAt).first()).isEqualTo(480)
    }
}
