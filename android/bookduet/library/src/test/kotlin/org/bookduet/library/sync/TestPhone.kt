package org.bookduet.library.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.library.Here
import org.bookduet.library.Progress
import org.bookduet.library.RoomOpinions
import org.bookduet.library.Settings
import org.bookduet.sources.ByName
import org.bookduet.sources.ServerClocks
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Work

/** The time in a test. The phones share it, unless one of them is [wrong] about it. */
class TestTime(private var now: Long = 1_000_000) {
    /** So many milliseconds go by each time somebody looks at the clock. */
    var ticks = 0

    fun pass(minutes: Int) = passSeconds(minutes * 60)

    fun passSeconds(seconds: Int) {
        now += seconds * 1_000L
    }

    fun clock(wrong: Long = 0) = PhoneClock(wrong)

    /** The reader may set it right. */
    inner class PhoneClock(var wrong: Long) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?) = this
        override fun instant(): Instant = Instant.ofEpochMilli(now + wrong).also { now += ticks }
    }
}

/** One of the reader's phones, with everything of the app below its screens. */
class TestPhone(
    override val name: String,
    private val servers: Map<String, FakeServer>,
    val time: TestTime,
    private val ours: FakeServer? = null,
    private val scope: CoroutineScope,
    wrong: Long = 0,
    private val clocks: ServerClocks = ServerClocks()
) : ThisPhone {
    override val id = "id of $name"
    val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    val clock = time.clock(wrong)
    val settings = Settings(database.settings())
    val progress =
        Progress(database.books(), database.readings(), database.places(), database.sittings(), clock)
    val opinions = RoomOpinions(database.readings(), database.places(), clock) {}
    var plans = 0

    /** What else there is to keep the same, and whether that worked. */
    var others: () -> Boolean = { true }

    /** Runs when a source is asked for: a test changes it there. */
    var opening: suspend () -> Unit = {}

    private val sources = object : Sources {
        override val kinds = emptySet<SourceKind>()
        override val connected: Flow<List<Connected>> = database.connections().all()
        override suspend fun source(id: String): Source? = servers[id].also { opening() }
        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("not asked")
        override suspend fun check(id: String?) = Unit
        override suspend fun remove(id: String) = Unit
    }

    private val byName = object : ByName {
        override suspend fun find(work: Work) = ours?.let { ByName.Found("home", work.title, it) }
    }

    init {
        runBlocking {
            servers.keys.forEach { database.connections().put(Connected(it, "fake", it, addedAt = 1)) }
        }
    }

    /** As the app starts it: again after a crash. */
    fun start() = Syncing(
        SyncParts(
            sources,
            byName,
            clocks,
            this,
            database.books(),
            database.nexts(),
            database.answers(),
            database.exchanges()
        ),
        progress,
        settings,
        { plans++ },
        setOf(AlsoSynced { others() }),
        clock,
        scope
    )

    val syncing = start()

    /** A book with a text and a recording of 100 minutes in the source [from]. */
    suspend fun has(title: String = "War", from: String = "home", vararg files: FoundFile = arrayOf(Epub, M4b)): Long {
        database.books().add(from, listOf(FoundBook(title, title, "Leo", files.toList())), now = 1)
        return database.books().search(title).first { it.title == title }.id
    }

    private suspend fun copy(work: Long, audio: Boolean) =
        database.books().copies(work).firstOrNull { (it.format == "m4b") == audio }?.id

    suspend fun reads(work: Long, fraction: Double, at: String = FakeServer.wordAt((fraction * 6_000_000).toLong())) =
        progress.at(Here(work, PlaceKind.Text, fraction, at, copy = copy(work, audio = false)))

    suspend fun hears(work: Long, fraction: Double) = progress.heard(
        Here(work, PlaceKind.Audio, fraction, "${(fraction * 6_000_000).toLong()}", copy = copy(work, audio = true))
    )

    suspend fun marks(work: Long, text: String, note: String? = null) = Mark(
        "$name $text",
        work,
        MarkKind.Highlight,
        at = "epubcfi($text)",
        fraction = 0.1,
        text = text,
        note = note,
        madeAt = clock.millis(),
        copy = copy(work, audio = false)
    ).also { database.marks().put(it) }

    /** A bookmark made while listening, at the millisecond. */
    suspend fun bookmarks(work: Long, atMillis: Long) = Mark(
        "$name $atMillis",
        work,
        MarkKind.Bookmark,
        inAudio = true,
        at = "$atMillis",
        fraction = atMillis / 6_000_000.0,
        madeAt = clock.millis(),
        copy = copy(work, audio = true)
    ).also { database.marks().put(it) }

    suspend fun writes(work: Long, text: String, note: String?, gone: Boolean = false) {
        val mark = database.exchanges().marks(work).first { it.text == text }
        database.marks().put(mark.copy(note = note, deleted = gone, changedAt = clock.millis(), sent = false))
    }

    suspend fun notes(work: Long) = database.marks().of(work).first().associate { it.text to it.note }

    suspend fun marksOf(work: Long) = database.marks().of(work).first()

    suspend fun places(work: Long) = database.places().of(work).first()

    suspend fun reading(work: Long) = database.readings().of(work).first()

    suspend fun isFinished(work: Long) = reading(work)?.finishedAt != null

    suspend fun mine(work: Long, kind: PlaceKind) =
        places(work).find { it.device == Place.ThisDevice && it.kind == kind }

    suspend fun others(work: Long) = places(work).filter { it.device != Place.ThisDevice }

    companion object {
        val Epub = FoundFile("epub", bytes = 1)
        val M4b = FoundFile("m4b", bytes = 2, minutes = 100)
    }
}
