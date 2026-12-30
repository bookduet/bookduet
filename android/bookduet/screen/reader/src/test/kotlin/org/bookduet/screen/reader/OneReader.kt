package org.bookduet.screen.reader

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.compose.ui.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.bookduet.library.Aloud
import org.bookduet.library.Hearing
import org.bookduet.library.Listening
import org.bookduet.library.Playing
import org.bookduet.library.Progress
import org.bookduet.library.RoomOpinions
import org.bookduet.library.RoomShelf
import org.bookduet.library.SaidWord
import org.bookduet.library.SaidWords
import org.bookduet.library.Settings
import org.bookduet.library.Sleep
import org.bookduet.library.Voice
import org.bookduet.library.sync.SyncParts
import org.bookduet.library.sync.Syncing
import org.bookduet.library.sync.ThisPhone
import org.bookduet.screen.reader.book.Desk
import org.bookduet.screen.reader.book.Frame
import org.bookduet.screen.reader.book.OpenBook
import org.bookduet.screen.reader.book.Parts
import org.bookduet.file.Opener
import org.bookduet.screen.reader.look.Fonts
import org.bookduet.file.BookFiles
import org.bookduet.screen.reader.page.FromPage
import org.bookduet.screen.reader.page.Page
import org.bookduet.screen.reader.page.PageGone
import org.bookduet.screen.reader.page.PageStyle
import org.bookduet.screen.reader.page.ToPage
import org.bookduet.screen.reader.words.Dictionaries
import org.bookduet.screen.reader.words.Wiktionary
import org.bookduet.screen.reader.words.Words
import org.bookduet.sources.ByName
import org.bookduet.sources.Opened
import org.bookduet.sources.Saver
import org.bookduet.sources.ServerClocks
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Mark
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading
import org.bookduet.store.Work
import org.robolectric.Shadows.shadowOf

/** Books that are read on a page of the test's, with the real database under them. */
internal class OneReader {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val scope = CoroutineScope(Dispatchers.Default + Job())
    val clock = TestClock()
    val settings = Settings(database.settings())
    private val shelf = RoomShelf(database.books(), database.readings())
    val saver = TestSaver()
    val voice = TestVoice()
    val aloud = TestAloud()
    val saidWords = TestSaidWords()

    /** Every page that was made, the last one last. */
    val pages = CopyOnWriteArrayList<TestPage>()
    var newPage: () -> TestPage = { TestPage(context) }
    val page: TestPage get() = pages.last()

    private val progress =
        Progress(database.books(), database.readings(), database.places(), database.sittings(), clock)
    private val syncing = Syncing(
        SyncParts(
            NoSources,
            NoNames,
            ServerClocks(),
            APhone,
            database.books(),
            database.nexts(),
            database.answers(),
            database.exchanges()
        ),
        progress,
        settings,
        {},
        emptySet(),
        clock,
        scope
    )

    val desk = Desk(
        Parts(
            context,
            { _, _ -> newPage().also(pages::add) },
            Opener(context),
            Fonts(context),
            shelf,
            saver,
            progress,
            settings,
            syncing,
            database.places(),
            database.readings(),
            database.marks(),
            voice,
            aloud,
            clock,
            scope
        )
    )

    /** A new book with a copy for each of [samples]. */
    fun book(vararg samples: String, title: String = "Город"): Long = waitFor {
        val files = samples.map { FoundFile(it.substringAfter('.'), saved = sample(it).path, edition = it) }
        database.books().add("phone", listOf(FoundBook(title, title, "Автор", files, pages = 100)), 1)
        database.books().search(title).single().id
    }

    fun copies(work: Long): List<Copy> = waitFor { database.books().copies(work) }

    /** The page of [work] on a screen [wide] enough for two, or not. */
    fun read(work: Long, wide: Boolean = false, copy: Long? = null, at: String? = null): OpenBook {
        val book = desk.take(work, copy, at)
        show(book, wide)
        return book
    }

    fun show(book: OpenBook, wide: Boolean) {
        book.fit(Frame(Color.White, Color.Blue, wide, PageStyle.NoteLabels("", "")))
        book.enter(context)
    }

    fun place(work: Long): Place? = waitFor {
        database.places().of(work).first().find { it.device == Place.ThisDevice && it.kind == PlaceKind.Text }
    }

    fun leaveOff(work: Long, fraction: Double, at: String = "", copy: Long? = null) = waitFor {
        database.places().put(Place(work, Place.ThisDevice, PlaceKind.Text, fraction, at, seenAt = 1, copy = copy))
    }

    fun finishedOnce(work: Long, at: Long) = waitFor { database.readings().put(Reading(work, 1.0, finishedAt = at)) }

    fun reading(work: Long): Reading? = waitFor { database.readings().of(work).first() }

    /** What a server has said of another device. */
    fun tablet(work: Long, fraction: Double, seenAt: Long) = waitFor {
        val before = database.places().of(work).first().find { it.device == "tablet" }
        val place = Place(work, "tablet", PlaceKind.Text, fraction, "", seenAt = seenAt)
        database.places().put(place.copy(answered = before?.fraction == fraction && before.answered))
    }

    fun marks(work: Long): List<Mark> = waitFor { database.marks().of(work).first() }

    fun put(mark: Mark) = waitFor { database.marks().put(mark) }

    fun pagesTurned(work: Long): Int = waitFor { database.sittings().of(work).first().sumOf { it.pages } }

    fun kindsOfSittings(work: Long): List<PlaceKind> = waitFor { database.sittings().of(work).first().map { it.kind } }

    /** What the reader does with a book beside turning its pages. */
    fun tools() = ReaderTools(
        desk,
        settings,
        voice,
        saver,
        RoomOpinions(database.readings(), database.places(), clock) {},
        OkHttpClient().let { Words(Dictionaries(context, it), Wiktionary(it), settings) },
        saidWords,
        syncing,
        shelf,
        database.places(),
        clock
    )

    fun close() {
        scope.cancel()
        database.close()
    }
}

/**
 * Says what a test wants it to say, and writes down what it is told. As with the real page, going somewhere takes it a
 * moment, and what it is asked meanwhile it answers for where it still is.
 */
internal open class TestPage(
    context: Context,
    private val sections: Int = 1,
    private val fixed: Boolean = false,
    /** Off the screen Android lays nothing out, and the page never says where it is. */
    private val isLaidOut: Boolean = true
) : Page {
    private val said = Channel<FromPage>(Channel.UNLIMITED)
    val told = CopyOnWriteArrayList<ToPage>()

    /** Whether it answers where something is. */
    var knowsWhere = true
    var at = 0.0
        private set

    override val view = View(context)
    override val says: Flow<FromPage> = said.receiveAsFlow()

    init {
        say(FromPage.Ready)
    }

    fun say(what: FromPage) {
        said.trySend(what)
    }

    /** Ends as when Android has taken it away. */
    fun die() {
        said.close(PageGone())
    }

    /** The reader turns to [to], unless the app does. A page is a hundredth of the book. */
    fun turn(to: Double, byHost: Boolean = false, userMove: Boolean = true) {
        if (!isLaidOut) return
        at = to
        val page = (to * Pages).toInt() + 1
        val moved = FromPage.Moved(cfi(to), to + 1.0 / Pages, 0, userMove = userMove, byHost = byHost)
        say(if (fixed) moved else moved.copy(page = page, pages = Pages))
    }

    private fun goTo(place: Double) {
        Handler(Looper.getMainLooper()).post { turn(place, byHost = true) }
    }

    override fun tell(message: ToPage) {
        told += message
        when (message) {
            is ToPage.Open -> {
                say(FromPage.Opened(fixedLayout = fixed))
                turn(placeOf(message.cfi, message.fraction), userMove = false)
            }
            ToPage.Measure -> say(
                FromPage.Measured(List(sections + 1) { it / sections.toDouble() }, emptyList(), 180_000)
            )
            is ToPage.GoTo -> goTo(placeOf(message.cfi, message.fraction))
            is ToPage.ShowFound -> goTo(fractionOf(message.cfi))
            is ToPage.Where ->
                if (knowsWhere) say(FromPage.Where(message.asked, message.cfis.associateWith(::fractionOf)))
            is ToPage.Voice -> message.cfi?.let { voice(it, message.follow) }
            is ToPage.At -> tellWhatIs(message)
            else -> Unit
        }
    }

    private fun placeOf(cfi: String?, fraction: Double?) = cfi?.let(::fractionOf) ?: fraction ?: 0.0

    /** The page has text only on its upper part, and there a place is what its height says. */
    private fun tellWhatIs(message: ToPage.At) {
        val place = message.y.takeIf { it < 1 }?.let(::cfi)
        val spoken = place != null && place == all<ToPage.Voice>().lastOrNull()?.cfi
        say(FromPage.At(message.asked, place, spoken))
    }

    private fun voice(cfi: String, follow: Boolean) {
        val isShown = fractionOf(cfi) in at..<at + 1.0 / Pages
        if (follow && !isShown) goTo(fractionOf(cfi)) else say(FromPage.VoiceShown(isShown))
    }

    inline fun <reified T : ToPage> all(): List<T> = told.filterIsInstance<T>()

    override fun serve(book: BookFiles) = "/book/"

    override fun close() {
        said.close()
    }

    companion object {
        /** A place that says itself where it is: 0.25 is `epubcfi(/6/2500)`. */
        fun cfi(fraction: Double) = "epubcfi(/6/${(fraction * Whole).toInt()})"

        fun fractionOf(cfi: String) = cfi.filter(Char::isDigit).drop(1).toInt() / Whole

        private const val Whole = 10_000.0
        private const val Pages = 100
    }
}

/** Every copy is where it says it is, unless the server is [away]. */
internal class TestSaver : Saver {
    var away = false
    val asked = CopyOnWriteArrayList<Long>()

    override suspend fun save(copies: List<Copy>) = Unit
    override suspend fun stop(copy: Long) = Unit
    override suspend fun remove(copies: List<Copy>) = Unit
    override suspend fun here(copy: Copy): Opened {
        asked += copy.id
        if (away) throw java.io.IOException("away")
        return Opened.Here(checkNotNull(copy.saved))
    }
}

/** The player, as the reader sees it. */
internal class TestVoice : Listening {
    override val now = MutableStateFlow<Playing?>(null)
    val asked = CopyOnWriteArrayList<String>()

    /** Who reads aloud. */
    var by: Voice? = null

    fun says(work: Long, sentence: String?, atMillis: Long = 0, paused: Boolean = false, copy: Long? = null) {
        now.value = Playing(
            work, "", "", null, paused, null, 0, emptyList(), atMillis, WholeBook, 1f, null, sentence, textOf = copy,
            voice = by
        )
    }

    override fun play(work: Long, voice: Voice?, atMillis: Long?) {
        asked += "play $work ${voice ?: ""} ${atMillis ?: ""}".trim().replace("  ", " ")
    }

    override fun playFrom(work: Long, place: String, fraction: Double, copy: Long?) {
        asked += "from $place $fraction"
    }

    override fun pause() {
        asked += "pause"
        now.value = now.value?.copy(paused = true)
    }

    override fun resume() {
        asked += "resume"
        now.value = now.value?.copy(paused = false)
    }

    override fun skip(seconds: Int) = Unit
    override fun seek(atMillis: Long) = Unit
    override fun speed(speed: Float) = Unit
    override fun sleep(sleep: Sleep?) = Unit
    override fun stop() = Unit

    companion object {
        const val WholeBook = 1_000_000L
    }
}

/** A server that knows two ways to say a word. */
internal class TestSaidWords : SaidWords {
    val asked = CopyOnWriteArrayList<String>()
    var learns = true
    var problem: Exception? = null

    /** Until when it takes to answer. */
    var answers = CompletableDeferred(Unit)

    override suspend fun canLearn(voice: Voice) = learns

    override suspend fun of(work: Long, voice: Voice.Server, word: String): SaidWord {
        ask("$word?")
        return SaidWord(word, listOf("one", "other"))
    }

    override suspend fun hear(work: Long, voice: Voice.Server, word: String, said: String, place: String) =
        ask("$word as $said at $place")

    override suspend fun change(work: Long, voice: Voice.Server, word: String, said: String, inAll: Boolean) =
        ask("$word is $said" + if (inAll) " everywhere" else "")

    private suspend fun ask(what: String) {
        asked += what
        // As the real one: what was begun is ended.
        withContext(NonCancellable) { answers.await() }
        problem?.let { throw it }
    }
}

private object NoNames : ByName {
    override suspend fun find(work: Work): ByName.Found? = null
}

private object APhone : ThisPhone {
    override val name = "A phone"
    override val id = "1"
}

private object NoSources : Sources {
    override val kinds = emptySet<SourceKind>()
    override val connected = flowOf(emptyList<Connected>())
    override suspend fun source(id: String): Source? = null
    override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("")
    override suspend fun check(id: String?) = Unit
    override suspend fun remove(id: String) = Unit
}

internal class TestClock : Clock() {
    var now = 1_000_000_000_000L

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId) = this

    override fun instant(): Instant = Instant.ofEpochMilli(now)
}

/** Everything can be heard but for what a test [says]. */
internal class TestAloud : Aloud {
    val asked = CopyOnWriteArrayList<Long?>()
    val says = MutableStateFlow<Hearing>(Hearing.Yes)

    override fun silence(work: Long) = says.map { (it as? Hearing.No)?.why }

    override fun of(work: Long, open: Long?) = says.also { asked += open }
}

/** One of the small books of `test-resources/samples`, as a file of the phone. */
internal fun sample(name: String): File {
    val file = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, name)
    checkNotNull(OneReader::class.java.getResourceAsStream("/samples/$name"))
        .use { from -> file.outputStream().use(from::copyTo) }
    return file
}

/** Runs [what] while the main thread goes on, as the page needs it to. */
internal fun <T> waitFor(what: suspend CoroutineScope.() -> T): T {
    val scope = CoroutineScope(Dispatchers.IO)
    val asked = scope.async(block = what)
    soon("an answer") { asked.isCompleted }
    @Suppress("OPT_IN_USAGE")
    return asked.getCompleted().also { scope.cancel() }
}

internal fun soon(what: String, isSo: () -> Boolean) {
    val end = System.nanoTime() + 5_000_000_000
    while (!isSo()) {
        check(System.nanoTime() < end) { "Waited in vain for $what" }
        settle(millis = 2)
    }
}

/** Gives the app time for what it shouldn't do. */
internal fun settle(millis: Long = 200) {
    val end = System.nanoTime() + millis * 1_000_000
    do {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(1)
    } while (System.nanoTime() < end)
}
