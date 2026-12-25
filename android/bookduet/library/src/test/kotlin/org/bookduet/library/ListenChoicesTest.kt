package org.bookduet.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.store.DuetDatabase
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ListenChoicesTest {
    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val settings = Settings(database.settings())

    @After
    fun close() = database.close()

    @Test
    fun `a book has its own speed until all have one`() = runTest {
        settings.setSpeed(1, 1.5)
        assertThat(settings.speedOf(1).first()).isEqualTo(1.5)
        assertThat(settings.speedOf(2).first()).isEqualTo(1.0)

        settings.setSpeed(null, 1.2)
        assertThat(settings.speedOf(2).first()).isEqualTo(1.2)

        settings.set(ListenChoices.OneSpeed, true)
        assertThat(settings.speedOf(1).first()).isEqualTo(1.2)
        settings.setSpeed(1, 2.0)
        assertThat(settings.speedOf(2).first()).isEqualTo(2.0)
    }

    @Test
    fun `the voice of a book is remembered`() = runTest {
        listOf(Voice.Narrator(7), Voice.Server("home", "anna calm"), Voice.Phone, null).forEach { voice ->
            settings.set(ListenChoices.voiceOf(1), voice)
            assertThat(settings.of(ListenChoices.voiceOf(1)).first()).isEqualTo(voice)
        }
    }

    @Test
    fun `languages are the same however they are written`() {
        assertThat(listOf("ru", "ru-RU", "rus", "RU").map(::shortLanguage).toSet()).containsExactly("ru")
    }
}
