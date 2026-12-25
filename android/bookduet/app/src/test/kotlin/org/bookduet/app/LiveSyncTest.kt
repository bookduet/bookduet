@file:Suppress("FunctionNaming", "MagicNumber") // They are sentences, about a recording of a minute.

package org.bookduet.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.bookduet.library.Here
import org.bookduet.library.Progress
import org.bookduet.library.Settings
import org.bookduet.library.sync.Checked
import org.bookduet.library.sync.SyncParts
import org.bookduet.library.sync.Syncing
import org.bookduet.library.sync.ThisPhone
import org.bookduet.source.bookorbit.BookorbitKind
import org.bookduet.sources.ByName
import org.bookduet.sources.ServerClocks
import org.bookduet.sources.Signing
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind.Answers
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.DuetDatabase
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.PlaceKind.Audio
import org.bookduet.store.PlaceKind.Text
import org.bookduet.testing.KindTest.MemorySecrets
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val Id = "live"
private const val Title = "Alice along"
private const val Second = "epubcfi(/6/4!/4/8[c2p3]/1:0)"

/**
 * Two phones on a real BookOrbit, at LIVE_BOOKORBIT with LIVE_USER and LIVE_PASSWORD, as in `KindTest`. It has a book
 * «Alice along»: a text of three chapters with four paragraphs each, that names five seconds of a recording of a
 * minute for each of them, and that recording.
 */
@RunWith(RobolectricTestRunner::class)
class LiveSyncTest {
    private class Phone(override val name: String) :
        ThisPhone,
        Sources {
        override val id = "id of $name"
        val database =
            Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DuetDatabase::class.java).build()
        private val clocks = ServerClocks()

        /** What was written on the server. */
        val told = CopyOnWriteArrayList<String>()
        private val http = OkHttpClient.Builder().addInterceptor(clocks).addInterceptor(Signing()).addInterceptor {
            val request = it.request()
            if (request.method != "GET" && "/auth/" !in "${request.url}") told += "${request.method} ${request.url}"
            it.proceed(request)
        }.build()
        private val secrets = MemorySecrets()
        private val kind = BookorbitKind(
            http,
            database.connections(),
            secrets,
            ApplicationProvider.getApplicationContext<Context>()
        )
        private lateinit var server: Source
        val progress =
            Progress(database.books(), database.readings(), database.places(), database.sittings(), Clock.systemUTC())
        val syncing = Syncing(
            SyncParts(
                this,
                object : ByName {
                    override suspend fun find(work: org.bookduet.store.Work): ByName.Found? = null
                },
                clocks,
                this,
                database.books(),
                database.nexts(),
                database.answers(),
                database.exchanges()
            ),
            progress,
            Settings(database.settings()),
            {},
            Clock.systemUTC(),
            CoroutineScope(Dispatchers.Default)
        )

        override val kinds = setOf(kind)
        override val connected = database.connections().all()
        override suspend fun source(id: String) = server
        override suspend fun connect(kind: String, answers: Answers, change: String?) = error("not asked")
        override suspend fun check(id: String?) = Unit
        override suspend fun remove(id: String) = Unit

        suspend fun signIn(address: String): Long {
            val answers =
                Answers(
                    Way.Password,
                    address,
                    user = System.getenv("LIVE_USER"),
                    password = System.getenv("LIVE_PASSWORD")
                )
            val connection = kind.connect(answers)
            secrets.keep(Id, connection.secrets)
            val connected = with(connection) { Connected(Id, kind.id, name, this.address, user, options, addedAt = 1) }
            database.connections().put(connected)
            server = kind.open(connected, connection.secrets)
            server.books().collect { database.books().add(Id, it, now = 1) }
            return database.books().search(Title).first().id
        }

        suspend fun copy(work: Long, format: String) = database.books().copies(work).first { it.format == format }.id

        suspend fun place(work: Long, kind: PlaceKind, mine: Boolean) = database.places().of(work).first()
            .find { it.kind == kind && (it.device == Place.ThisDevice) == mine }

        suspend fun notes(work: Long) = database.marks().of(work).first().associate { it.text to it.note }
    }

    @Test
    fun `two phones are one reader`() = runBlocking<Unit> {
        val address = System.getenv("LIVE_BOOKORBIT")
        assumeNotNull(address)
        val phone = Phone("Phone")
        val tablet = Phone("Tablet")
        val here = phone.signIn(address!!)
        val there = tablet.signIn(address)

        // The phone reads the third paragraph of the second chapter, which is read aloud from 30 to 35 seconds.
        phone.progress.at(Here(here, Text, 0.5, Second, copy = phone.copy(here, "epub")))
        assertThat(phone.syncing.check(here)).isEqualTo(Checked.Answered)
        assertThat(phone.place(here, Audio, mine = true)?.at?.toLong()).isIn(30_000L..35_000L)
        val once = phone.told.size
        repeat(2) { phone.syncing.check(here) }
        assertThat(phone.told).hasSize(once)
        assertThat(phone.place(here, Text, mine = false)?.at).isNotEqualTo(Second)

        tablet.syncing.check(there)
        assertThat(tablet.place(there, Text, mine = false)?.at).isEqualTo(Second)
        assertThat(tablet.place(there, Audio, mine = false)?.at?.toLong()).isIn(30_000L..35_000L)

        // The tablet listens on, into the second paragraph of the third chapter.
        delay(6_000)
        tablet.progress.heard(Here(there, Audio, 47.0 / 60, "47000", copy = tablet.copy(there, "m4b")))
        tablet.syncing.check(there)
        phone.syncing.check(here)
        assertThat(phone.place(here, Text, mine = false)?.at).contains("c3p2")
        assertThat(phone.place(here, Audio, mine = false)?.at).isEqualTo("47000")
        assertThat(phone.place(here, Text, mine = true)?.at).isEqualTo(Second)
        assertThat(tablet.place(there, Text, mine = false)?.at).isEqualTo(Second)

        notes(phone to here, tablet to there)
        listOf(phone, tablet).forEach { it.progress.stopped() }
        assertThat(phone.syncing.all() && tablet.syncing.all()).isTrue()
        assertThat(phone.database.exchanges().waiting() + tablet.database.exchanges().waiting()).isEmpty()
        val done = phone.told.size to tablet.told.size
        assertThat(phone.syncing.all() && tablet.syncing.all()).isTrue()
        assertThat(phone.told.size to tablet.told.size).isEqualTo(done)
        listOf(phone, tablet).forEach { it.database.close() }
    }

    /** One is made on the phone, changed on the tablet, and thrown away on the phone. */
    private suspend fun notes(onPhone: Pair<Phone, Long>, onTablet: Pair<Phone, Long>) {
        val (phone, here) = onPhone
        val (tablet, there) = onTablet
        val words = "Alice was beginning"
        val note = Mark(
            "0b8f3f4e-0000-4000-8000-000000000001",
            here,
            MarkKind.Highlight,
            at = "epubcfi(/6/4!/4/8[c2p3],/1:28,/1:47)",
            fraction = 0.5,
            text = words,
            note = "Which sister?",
            madeAt = System.currentTimeMillis(),
            copy = phone.copy(here, "epub")
        )
        phone.database.marks().put(note)
        repeat(2) { phone.syncing.check(here) }
        repeat(2) { tablet.syncing.check(there) }
        assertThat(tablet.notes(there)).containsExactly(words, "Which sister?")
        val taken = tablet.database.exchanges().marks(there).single()
        val changed = taken.copy(note = "The elder one", changedAt = System.currentTimeMillis() + 1, sent = false)
        tablet.database.marks().put(changed)
        tablet.syncing.check(there)
        phone.syncing.check(here)
        assertThat(phone.notes(here)).containsExactly(words, "The elder one")
        val mine = phone.database.exchanges().marks(here).single()
        phone.database.marks().put(mine.copy(deleted = true, changedAt = System.currentTimeMillis() + 2, sent = false))
        phone.syncing.check(here)
        tablet.syncing.check(there)
        assertThat(tablet.notes(there)).isEmpty()
    }
}
