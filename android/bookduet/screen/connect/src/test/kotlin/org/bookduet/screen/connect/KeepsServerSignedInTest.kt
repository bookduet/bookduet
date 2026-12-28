package org.bookduet.screen.connect

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.lang.reflect.Proxy
import java.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.bookduet.library.Settings
import org.bookduet.library.history.Account
import org.bookduet.library.history.AccountLogin
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.Tokens
import org.bookduet.ratings.PhoneSites
import org.bookduet.server.Advice
import org.bookduet.server.InfoSource
import org.bookduet.server.InfoSources
import org.bookduet.server.SourceChange
import org.bookduet.server.Told
import org.bookduet.sources.Secrets
import org.bookduet.store.DuetDatabase
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class KeepsServerSignedInTest {
    private val clock = Clock.systemUTC()
    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()

    @After
    fun close() = database.close()

    private inline fun <reified T> nothing(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> error("unused") } as T

    private val account = object : Account by nothing() {
        override val secrets = "a"
    }
    private val format = object : HistoryFormat {
        override val id = "a"
        override val name = 0
        override val account = this@KeepsServerSignedInTest.account
    }
    private val secrets = object : Secrets {
        val kept = mutableMapOf<String, Map<String, String>>()
        override suspend fun of(source: String) = kept[source].orEmpty()
        override suspend fun keep(source: String, secrets: Map<String, String>) = kept.set(source, secrets)
        override suspend fun forget(source: String) = error("unused")
    }
    private val login = AccountLogin(secrets, clock)

    /** What a server that has the site [on] is told when the app starts. */
    private fun told(on: Boolean, signedIn: Boolean, wanted: Boolean = true): List<Pair<String, SourceChange>> {
        val told = mutableListOf<Pair<String, SourceChange>>()
        val advice = object : Advice by nothing() {
            override val there = flowOf(true)
            override fun sources(): Flow<Told<InfoSources>> =
                flowOf(Told(InfoSources(listOf(InfoSource("a", "A", InfoSource.Kind.Ratings, on))), 0))

            override suspend fun change(source: String, change: SourceChange) = told.add(source to change)
        }
        runTest {
            if (signedIn) login.keep(account, Tokens("key", "renew", seconds = 1), toRate = false)
            val settings = Settings(database.settings())
            val phone =
                PhoneSites(emptySet(), database.answers(), settings, clock, advice, AlwaysOnline, backgroundScope)
            phone.turn("a", wanted)
            val sources = ServerSources(advice, backgroundScope)
            KeepsServerSignedIn(setOf(format), login, sources, phone, backgroundScope).start()
            // The phone's database answers in its own time.
            repeat(20) {
                withContext(Dispatchers.Default) { delay(5) }
                runCurrent()
            }
        }
        return told
    }

    @Test
    fun `the server gets the key, unless the reader wants no scores from there or isn't signed in`() {
        assertThat(told(on = true, signedIn = false)).isEmpty()
        assertThat(told(on = true, signedIn = true)).containsExactly("a" to SourceChange(token = "key"))
        assertThat(told(on = false, signedIn = true)).isEmpty()
        // Said to the phone, before there was a server.
        assertThat(told(on = true, signedIn = true, wanted = false)).isEmpty()
    }
}
