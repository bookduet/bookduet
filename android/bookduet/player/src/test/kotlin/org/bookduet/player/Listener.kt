package org.bookduet.player

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import okhttp3.OkHttpClient
import org.bookduet.file.Opener
import org.bookduet.library.Playing
import org.bookduet.library.Progress
import org.bookduet.library.Ready
import org.bookduet.library.RoomOpinions
import org.bookduet.library.RoomShelf
import org.bookduet.library.Settings
import org.bookduet.player.text.Texts
import org.bookduet.sources.Narration
import org.bookduet.sources.Opened
import org.bookduet.sources.SavedFiles
import org.bookduet.sources.SavingJobs
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.robolectric.Shadows.shadowOf

private object NoJobs : SavingJobs {
    override fun ask(wifiOnly: Boolean, bytes: Long) = Unit
    override fun forget() = Unit
    override fun fits(wifiOnly: Boolean) = true
}

/** A player with everything around it, and time that goes on only when a test says so. */
internal class Listener {
    val context: Context = ApplicationProvider.getApplicationContext()
    val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    val clock = TestClock()
    val scope = CoroutineScope(Dispatchers.Default + Job())
    private val http = OkHttpClient()
    val server = TestServer()
    private val sources = object : Sources {
        override val kinds = emptySet<SourceKind>()
        override val connected = flowOf(listOf(Connected("home", "test", "Home", addedAt = 1)))
        override suspend fun source(id: String) = server.takeIf { id == "home" }
        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("")
        override suspend fun check(id: String?) = Unit
        override suspend fun remove(id: String) = Unit
    }
    val settings = Settings(database.settings())
    val speech = TestSpeech()
    private val allowed = AllowedSpeech(speech, settings)
    private val shelf = RoomShelf(database.books(), database.readings())
    private val saver = SavedFiles(
        context,
        sources,
        database.books(),
        database.savings(),
        database.settings(),
        http,
        clock,
        NoJobs,
        scope
    )
    private val files = NarrationFiles(context, sources, http)
    val voices = MachineVoices(
        sources,
        allowed,
        settings,
        database.books(),
        database.answers(),
        Samples(context, http, clock),
        clock
    )

    /** The books that were asked for, and those that are there. */
    val awaited = AtomicInteger()
    val told = CopyOnWriteArrayList<Long>()
    private val ready = object : Ready {
        override suspend fun awaited() {
            awaited.incrementAndGet()
        }

        override suspend fun voice(work: Long) {
            told += work
        }
    }
    val narrations = ServerNarrations(shelf, voices, files, settings, database.answers(), ready, clock, scope)
    private val texts = Texts(Opener(context), saver)
    val aloud = HeardBooks(shelf, texts, narrations, voices)
    private val reels = Reels(
        context, Recordings(context, http, sources, database.answers(), clock), texts, allowed, voices,
        narrations, files, scope
    )
    val lastBook = LastBook(context)
    val progress = Progress(database.books(), database.readings(), database.places(), database.sittings(), clock)
    val player = Player(
        context, http, shelf, database.places(), Readers(voices, narrations, settings), reels, settings, progress,
        RoomOpinions(database.readings(), database.places(), clock) {}, lastBook, Online(context), clock, scope
    )

    val now: Playing? get() = player.now.value

    fun book(vararg files: FoundFile, title: String = "Book", language: String = "en", source: String = "home"): Long =
        waitFor {
            database.books().add(source, listOf(foundBook(title, *files, language = language)), 1)
            database.books().search(title).single().id
        }

    fun recording(name: String = "short.m4a") = book(FoundFile("m4b", saved = audio(name).path, narrator = "Someone"))

    fun place(work: Long, kind: PlaceKind) = waitFor {
        database.places().of(work).first().find { it.device == Place.ThisDevice && it.kind == kind }
    }

    /** Lets [millis] go by, for the player and for the clock. */
    fun hear(millis: Long) = repeat((millis / Step).toInt()) {
        clock.now += Step
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(Step))
        Thread.sleep(1)
    }

    fun close() {
        player.stop()
        scope.cancel()
        database.close()
    }

    private companion object {
        const val Step = 20L
    }
}

internal fun foundBook(title: String, vararg files: FoundFile, language: String = "en") =
    FoundBook(title, title, "Author", files.toList(), language = language)

internal class TestClock : Clock() {
    var now = 1_000_000_000_000L

    override fun getZone() = ZoneOffset.UTC

    override fun withZone(zone: ZoneId) = this

    override fun instant(): Instant = Instant.ofEpochMilli(now)
}

/** Says everything as silence, half a second for each letter less than twenty. */
internal class TestSpeech : Speech {
    val said = CopyOnWriteArrayList<String>()

    /** The last voice that said a text. */
    val by = ConcurrentHashMap<String, String>()
    var all = listOf(
        PhoneVoice("en-1", Locale.UK, offline = true, quality = 300),
        PhoneVoice("ru-1", Locale.forLanguageTag("ru-RU"), offline = true, quality = 300)
    )
    var fails = false

    override suspend fun voices() = all

    override suspend fun say(text: String, voice: PhoneVoice, to: File) {
        if (fails) throw CantSay()
        said += text
        by[text] = voice.name
        to.writeBytes(silence(millis = 1_000))
    }
}

/** A server that has books and two voices. */
internal class TestServer : Source {
    var opened: suspend (Copy) -> Opened = { throw SourceProblem.Unreachable("home", null) }
    var offline = false
    val made = CopyOnWriteArrayList<Int>()

    /** Of each chapter. Null as long as the server hasn't counted them. */
    var minutes: Int? = 1

    /** Whether it takes questions and never answers. */
    var silent = false

    /** Whether it can read the books it has. */
    var reads = true

    /** Chapters it never finishes. */
    var slow = emptySet<Int>()

    override fun books(): Flow<List<FoundBook>> = flowOf(emptyList())

    override suspend fun open(copy: Copy) = opened(copy)

    override val narration = object : Narration {
        override suspend fun voices(language: String): List<Narration.Voice> {
            if (offline) throw SourceProblem.Unreachable("home", null)
            if (silent) awaitCancellation()
            return listOf("anna" to "Анна", "dmitry" to "Дмитрий")
                .map { (id, name) -> Narration.Voice(id, name, language, null) }
        }

        override suspend fun chapters(key: String, voice: String): List<Narration.Chapter> {
            if (offline) throw SourceProblem.Unreachable("home", null)
            if (silent) awaitCancellation()
            if (!reads) throw SourceProblem.NotFound()
            return (1..3).map { Narration.Chapter(it, "Chapter $it", minutes, if (it in made) 1.0 else 0.0) }
        }

        override fun make(key: String, voice: String, chapter: Int): Flow<Double> = flow {
            emit(0.4)
            if (chapter in slow) awaitCancellation()
            made += chapter
            emit(1.0)
        }

        override suspend fun open(key: String, voice: String, chapter: Int): Opened {
            check(chapter in made) { "Not made yet" }
            return Opened.Here(audio("short.mp3").path)
        }
    }
}

/** A WAV file with nothing to hear. */
internal fun silence(millis: Int): ByteArray {
    val rate = 8_000
    val data = rate * 2 * millis / 1_000
    return java.nio.ByteBuffer.allocate(44 + data).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        .put("RIFF".toByteArray()).putInt(36 + data).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        .putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(data).array()
}
