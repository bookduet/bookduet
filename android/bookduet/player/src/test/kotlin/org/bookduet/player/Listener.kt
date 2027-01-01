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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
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
import org.bookduet.sources.Ahead
import org.bookduet.sources.Corrections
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

internal class TestNetwork : SavingJobs {
    @Volatile var isThere = true

    override fun ask(wifiOnly: Boolean, bytes: Long) = Unit
    override fun forget() = Unit
    override fun fits(wifiOnly: Boolean) = isThere
}

/** A player with everything around it, and time that goes on only when a test says so. */
internal class Listener {
    val context: Context = ApplicationProvider.getApplicationContext()
    val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    val clock = TestClock()
    val scope = CoroutineScope(Dispatchers.Default + Job())
    private val http = OkHttpClient()
    val server = TestServer()
    var isConnected = true
    private val sources = object : Sources {
        override val kinds = emptySet<SourceKind>()
        override val connected = flowOf(listOf(Connected("home", "test", "Home", addedAt = 1)))
        override suspend fun source(id: String) = server.takeIf { id == "home" && isConnected }
        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("")
        override suspend fun check(id: String?) = Unit
        override suspend fun remove(id: String) = Unit
    }
    val network = TestNetwork()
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
        network,
        scope
    )
    val planned = CopyOnWriteArrayList<Pair<Narrating, Boolean>>()
    val sentences = SavedSentences(context, sources, shelf, scope)
    private val samples = Samples(context, http, clock)
    val voices = MachineVoices(sources, allowed, settings, database.books(), database.answers(), samples, clock)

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
    private val texts = Texts(Opener(context), saver)
    private val bookTexts = BookTexts(texts, database.places())
    private val bringing = Bringing(shelf, database.books(), database.savings(), sentences, ready, scope)
    private val looked = LookedAt(shelf, bookTexts, voices, settings)
    private val ahead = BooksAhead(sentences)
    val made = MadeBooks(
        shelf, looked, sentences, bringing, ahead, settings, network
    ) { source, work, voice, wifiOnly ->
        planned += Narrating(source, work, voice) to wifiOnly
    }
    val narrations =
        ServerNarrations(shelf, voices, looked, sentences, bringing, made, saver, settings, ready)
    private val anew = SaidAnew(looked, sentences, bringing, narrations)
    val words = ServerWords(context, sentences, looked, anew, samples, scope)
    val aloud = HeardBooks(shelf, texts, voices, sentences)
    private val reels = Reels(
        context, Recordings(context, http, sources, database.answers(), clock), bookTexts, allowed, voices, sentences
    )
    val lastBook = LastBook(context)
    val progress = Progress(database.books(), database.readings(), database.places(), database.sittings(), clock)
    val readers = Readers(voices, sentences, settings)
    val player = Player(
        context, http, shelf, database.places(), readers, reels, settings, progress,
        RoomOpinions(database.readings(), database.places(), clock) {}, lastBook, Online(context), clock, scope
    )

    val now: Playing? get() = player.now.value

    fun book(vararg files: FoundFile, title: String = "Book", language: String = "en", source: String = "home"): Long =
        waitFor {
            database.books().add(source, listOf(foundBook(title, *files, language = language)), 1)
            database.books().search(title).single().id
        }

    suspend fun sentenceOf(work: Long, text: String) =
        checkNotNull(looked.readOf(work)).text.chapters.flatMap { it.sentences }.first { it.text == text }

    suspend fun onShelf(work: Long) = shelf.book(work).filterNotNull().first()

    /** A file on the phone with three chapters of five sentences, their titles among them. */
    fun chapters(word: String = "Sentence"): FoundFile {
        val file = File(context.cacheDir, "$word.fb2")
        val sections = (1..3).joinToString("") { chapter ->
            val said = (2..5).joinToString("") { "<p>$word $chapter-$it.</p>" }
            "<section><title><p>Chapter $chapter</p></title>$said</section>"
        }
        val whole = "<FictionBook><body>$sections</body></FictionBook>"
        // Somebody may be reading it already.
        if (!file.exists() || file.readText() != whole) file.writeText(whole)
        return FoundFile("fb2", saved = file.path)
    }

    /** A file on the phone with one paragraph. */
    fun paragraph(text: String): FoundFile {
        val file = File(context.cacheDir, "paragraph.fb2")
        file.writeText("<FictionBook><body><section><p>$text</p></section></body></FictionBook>")
        return FoundFile("fb2", saved = file.path)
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

/** A server that has books and two [voices], which say everything as silence. */
internal class TestServer : Source {
    var opened: suspend (Copy) -> Opened = { throw SourceProblem.Unreachable("home", null) }
    var offline = false

    var voices = mapOf("anna" to "Анна", "dmitry" to "Дмитрий")

    /** What each voice was asked to say. */
    val said = CopyOnWriteArrayList<Pair<String, String>>()

    /** What it was told of the book each time. */
    val named = CopyOnWriteArrayList<String>()

    /** And where the sentence stands. */
    val placed = CopyOnWriteArrayList<Narration.Placed>()

    var onSay: (String) -> Unit = {}

    /** Whether it takes questions and never answers. */
    var silent = false

    /** Whether the reader has to sign in again. */
    var isLocked = false

    /** What it doesn't manage. */
    var unsayable: String? = null

    /** What it never finishes. */
    var slow: String? = null

    /** Whether it was asked for that. */
    @Volatile var isStuck = false

    override fun books(): Flow<List<FoundBook>> = flowOf(emptyList())

    override suspend fun open(copy: Copy) = opened(copy)

    override val narration = object : Narration {
        override suspend fun voices(language: String): List<Narration.Voice> {
            if (offline) throw SourceProblem.Unreachable("home", null)
            if (silent) awaitCancellation()
            return voices.map { (id, name) -> Narration.Voice(id, name, language, null) }
        }

        override suspend fun say(sentence: Narration.Placed, voice: String, book: String): ByteArray {
            val text = sentence.text
            if (offline) throw SourceProblem.Unreachable("home", null)
            if (text == slow) isStuck = true
            if (silent || text == slow) awaitCancellation()
            if (isLocked) throw SourceProblem.WrongLogin()
            if (voice !in voices) throw SourceProblem.NotFound()
            if (text == unsayable) throw SourceProblem.Broken("500")
            said += voice to text
            named += book
            placed += sentence
            onSay(text)
            return silence(millis = 1_000)
        }

        override fun ahead(voice: String) = reader

        override suspend fun corrections(voice: String) = teacher.takeIf { ':' !in voice }
    }

    /** Learns words. Null when it is a server whose voices can't. */
    var teacher: TestTeacher? = null

    /** Reads whole books ahead. Null when it is a server that can't. */
    var reader: TestReader? = null
}

/** Knows every word in two ways. */
internal class TestTeacher : Corrections {
    /** What was tried, and what was kept: the words, how they are said, and the book. */
    val tried = CopyOnWriteArrayList<List<String?>>()
    val kept = CopyOnWriteArrayList<List<String?>>()
    var onCorrect: suspend () -> Unit = {}

    override suspend fun readings(word: String, book: String) = Corrections.Readings(word, listOf(word.uppercase()))

    override suspend fun hear(text: String, word: String, said: String, book: String): ByteArray {
        tried += listOf(text, word, said, book)
        return silence(millis = 1_000)
    }

    override suspend fun correct(word: String, said: String, book: Corrections.Book?) {
        kept += listOf(word, said, book?.name)
        onCorrect()
    }
}

/** Has [books], by the key they were asked for with, and makes nothing by itself. */
internal class TestReader : Ahead {
    val books = ConcurrentHashMap<String, Ahead.Progress>()
    val asked = CopyOnWriteArrayList<Ahead.Book>()
    var problem: SourceProblem? = null

    /** Whether it does what it is asked, and the connection breaks before it says so. */
    var losesAnswers = false
    val questions = AtomicInteger()

    /** How far the only book is. */
    var now: Ahead.Progress
        get() = books.values.single()
        set(value) = books.replaceAll { _, _ -> value }

    override suspend fun of(key: String): Ahead.Progress? {
        questions.incrementAndGet()
        delay(20)
        problem?.let { throw it }
        return books[key]
    }

    override suspend fun make(key: String, book: Ahead.Book, atNight: Boolean) {
        problem?.let { throw it }
        asked += book
        books[key] = Ahead.Progress(Ahead.State.Waiting, book.chapters.map { 0.0 }, atNight)
        if (losesAnswers) throw SourceProblem.Unreachable("home", null)
    }

    override suspend fun stop(key: String) {
        books.computeIfPresent(key) { _, now -> now.copy(state = Ahead.State.Stopped) }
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
